'use strict';
const { test } = require('node:test');
const assert = require('node:assert');
const http = require('http');
const fs = require('fs');
const os = require('os');
const path = require('path');

process.env.AUDIO_CACHE_DIR = fs.mkdtempSync(path.join(os.tmpdir(), 'zeinth-cache-test-'));
process.env.AUDIO_CACHE_MAX_MB = '1';
process.env.AUDIO_CACHE_FILL_DELAY_MS = '0';
const cache = require('../api/audiocache.js');

test('isi cache dari info terbukti, lalu ambil tanpa resolve', async () => {
  const payload = Buffer.alloc(100000, 7);
  const srv = http.createServer((req, res) => {
    const m = /^bytes=(\d+)-(\d+)$/.exec(req.headers.range || '');
    if (m) {
      const a = +m[1], b = Math.min(+m[2], payload.length - 1);
      res.writeHead(206, { 'Content-Range': 'bytes ' + a + '-' + b + '/' + payload.length });
      res.end(payload.subarray(a, b + 1));
    } else { res.writeHead(200); res.end(payload); }
  });
  await new Promise((r) => srv.listen(0, '127.0.0.1', r));
  const url = 'http://127.0.0.1:' + srv.address().port + '/a.webm';
  cache.jadwalkanIsi({ videoId: 'ABCDEFGHIJK', url, ext: 'webm', size: payload.length, headers: {} });
  let entri = null;
  for (let i = 0; i < 50 && !entri; i++) {
    await new Promise((r) => setTimeout(r, 100));
    entri = cache.ambil('ABCDEFGHIJK');
  }
  srv.close();
  assert.ok(entri, 'entri cache terisi');
  assert.equal(entri.size, payload.length);
  assert.equal(cache.statistik().lagu, 1);
  assert.equal(cache.ambil('ZZZZZZZZZZZ'), null);
});

test('jadwalkanPastikan tidak menunggu unduh utuh dan dedupe per lagu', async () => {
  let panggilan = 0;
  const pengunduh = async (videoId, basisPath) => {
    panggilan++;
    await new Promise((r) => setTimeout(r, 300));
    const file = basisPath + '.webm';
    fs.writeFileSync(file, Buffer.alloc(5000, 3));
    return { file, size: 5000, ext: 'webm' };
  };
  const t0 = Date.now();
  assert.equal(cache.jadwalkanPastikan('12345678901', pengunduh), true);
  assert.ok(Date.now() - t0 < 100, 'jadwal background kembali cepat, tidak menunggu unduh');
  assert.equal(cache.jadwalkanPastikan('12345678901', pengunduh), false, 'dedupe saat sedang jalan');
  assert.equal(cache.ambil('12345678901'), null, 'belum ter-cache sebelum unduh selesai');
  let entri = null;
  for (let i = 0; i < 50 && !entri; i++) {
    await new Promise((r) => setTimeout(r, 100));
    entri = cache.ambil('12345678901');
  }
  assert.ok(entri && entri.size === 5000, 'cache terisi di background');
  assert.equal(panggilan, 1);
});

test('jadwalkanPastikan menahan kegagalan 5 menit per lagu', async () => {
  let panggilan = 0;
  const pengunduh = async () => { panggilan++; throw new Error('upstream 403'); };
  assert.equal(cache.jadwalkanPastikan('ABCDEFGHIJ1', pengunduh), true);
  await new Promise((r) => setTimeout(r, 100));
  assert.equal(cache.jadwalkanPastikan('ABCDEFGHIJ1', pengunduh), false, 'gagal ditahan, tidak burst');
  assert.equal(panggilan, 1);
});
