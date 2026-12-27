'use strict';
/* Tes failover Railway->Altare di frontend-vm/server.js dengan backend mock.
   Jalankan: node --test test/failover.test.js */
const { test, before, after } = require('node:test');
const assert = require('node:assert');
const http = require('http');

function mockBackend(perilaku) {
  const hits = [];
  const srv = http.createServer((req, res) => {
    hits.push(req.url);
    perilaku(req, res);
  });
  return new Promise(resolve => srv.listen(0, '127.0.0.1', () =>
    resolve({ srv, hits, url: 'http://127.0.0.1:' + srv.address().port })));
}

let railway, altare, frontend, base, modeRailway;
before(async () => {
  modeRailway = '429';
  railway = await mockBackend((req, res) => {
    if (req.url === '/health') { res.writeHead(200, { 'Content-Type': 'application/json' }); return res.end('{"ok":true,"cooldownBotCheckDetik":120}'); }
    if (modeRailway === '429') {
      res.writeHead(429, { 'Content-Type': 'application/json', 'Retry-After': '120' });
      return res.end(JSON.stringify({ error: 'bot-check', retryAfterSec: 120 }));
    }
    res.writeHead(206, { 'Content-Type': 'audio/webm', 'Content-Range': 'bytes 0-3/4' });
    res.end(Buffer.from([1, 2, 3, 4]));
  });
  altare = await mockBackend((req, res) => {
    if (req.url === '/health') { res.writeHead(200, { 'Content-Type': 'application/json' }); return res.end('{"ok":true,"cooldownBotCheckDetik":0}'); }
    if (req.url.includes('BBBBBBBBBBB')) {
      res.writeHead(429, { 'Content-Type': 'application/json', 'Retry-After': '30' });
      return res.end(JSON.stringify({ error: 'bot-check', retryAfterSec: 30 }));
    }
    res.writeHead(206, { 'Content-Type': 'audio/webm', 'Content-Range': 'bytes 0-3/4', 'x-sumber': 'stream' });
    res.end(Buffer.from([5, 6, 7, 8]));
  });
  process.env.ZEINTH_API = railway.url;
  process.env.ZEINTH_API_ALT = altare.url;
  delete require.cache[require.resolve('../frontend-vm/server.js')];
  frontend = require('../frontend-vm/server.js');
  await new Promise(r => frontend.server.listen(0, '127.0.0.1', r));
  base = 'http://127.0.0.1:' + frontend.server.address().port;
});
after(() => { frontend.server.close(); railway.srv.close(); altare.srv.close(); });

test('Railway 429 bot-check -> otomatis Altare 206', async () => {
  const r = await fetch(base + '/api/stream/song/AAAAAAAAAAA', { headers: { Range: 'bytes=0-3' } });
  assert.strictEqual(r.status, 206);
  assert.strictEqual(r.headers.get('x-zeinth-backend'), 'altare');
  assert.strictEqual(r.headers.get('x-zeinth-failover'), '1');
  assert.deepStrictEqual([...Buffer.from(await r.arrayBuffer())], [5, 6, 7, 8]);
});

test('sticky + circuit breaker: segmen berikut langsung Altare, Railway tidak ditembak', async () => {
  const sebelum = railway.hits.length;
  const r = await fetch(base + '/api/stream/song/AAAAAAAAAAA', { headers: { Range: 'bytes=0-3' } });
  assert.strictEqual(r.status, 206);
  assert.strictEqual(r.headers.get('x-zeinth-backend'), 'altare');
  assert.strictEqual(railway.hits.length, sebelum);
  await r.arrayBuffer();
});

test('dua-duanya 429 -> jeda terpanjang, berhenti', async () => {
  // Lagu lain, Railway masih cooldown proxy -> langsung Altare; Altare 429 30 dtk.
  const r = await fetch(base + '/api/stream/song/BBBBBBBBBBB');
  assert.strictEqual(r.status, 429);
  const j = await r.json();
  assert.ok(j.retryAfterSec >= 30);
});

test('health gabungan melaporkan dua backend', async () => {
  const r = await fetch(base + '/health');
  assert.strictEqual(r.status, 200);
  const j = await r.json();
  assert.strictEqual(j.failoverSiap, true);
  assert.strictEqual(j.backend.railway.ok, true);
  assert.strictEqual(j.backend.altare.ok, true);
});
