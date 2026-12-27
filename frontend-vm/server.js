'use strict';
/* Zeinth Music frontend VM + failover dua backend (gas Bos 27 Des 2026 22:37 WIB)
   Railway utama, Altare cadangan. Railway macet bot-check/cooldown (429),
   502/503/504, timeout, atau jaringan putus -> otomatis pindah resolve ke
   Altare untuk request yang sama. Dua-duanya kena -> balas jeda terpanjang,
   berhenti, jangan bakar IP berulang.
   - Backend yang berhasil untuk satu lagu diingat (sticky) supaya segmen
     berikutnya langsung ke backend yang sama (cache lokalnya di sana).
   - Backend yang kena 429 di-skip selama Retry-After-nya (circuit breaker
     di proxy), jadi klik berikutnya tidak menembak IP yang sedang ditahan.
   - Cookie Bos tidak pernah lewat sini: proxy hanya meneruskan Range/Accept/UA.
   Env: ZEINTH_API (Railway), ZEINTH_API_ALT (Altare, boleh kosong),
        ZEINTH_TIMEOUT_MS (default 45000). */
const http = require('http');
const fs = require('fs');
const path = require('path');

const root = path.join(__dirname, 'public');
const port = Number(process.env.PORT || 3005);
const BACKENDS = [
  { nama: 'railway', url: (process.env.ZEINTH_API || 'https://zeinth-music-production.up.railway.app').replace(/\/$/, '') },
  { nama: 'altare', url: (process.env.ZEINTH_API_ALT || '').replace(/\/$/, '') },
].filter(b => b.url);
const TIMEOUT_MS = Number(process.env.ZEINTH_TIMEOUT_MS || 45000);
const types = { '.html': 'text/html; charset=utf-8', '.js': 'text/javascript', '.css': 'text/css', '.svg': 'image/svg+xml', '.webmanifest': 'application/manifest+json', '.png': 'image/png', '.ico': 'image/x-icon' };

const cooldownSampai = { railway: 0, altare: 0 };   // epoch ms, circuit breaker proxy
const stickyLagu = new Map();                        // videoId -> {backend, sampai}
const STICKY_MS = 72 * 3600 * 1000;

function videoIdDari(pathname) {
  const m = /^\/api\/stream\/(?:song|prepare|direct)\/([A-Za-z0-9_-]{11})$/.exec(pathname);
  return m ? m[1] : null;
}
function jalurStream(pathname) { return pathname.startsWith('/api/stream/'); }
function layakFailover(status) { return status === 429 || status === 502 || status === 503 || status === 504; }

async function ambilBackend(backend, pathname, search, headers) {
  const ctrl = new AbortController();
  const timer = setTimeout(() => ctrl.abort(), TIMEOUT_MS);
  try {
    return await fetch(backend.url + pathname + search, { headers, redirect: 'manual', signal: ctrl.signal });
  } finally { clearTimeout(timer); }
}

async function teruskan(up, res, backendNama, failover) {
  const headers = {};
  for (const [k, v] of up.headers) {
    if (!['content-encoding', 'transfer-encoding', 'connection'].includes(k)) headers[k] = v;
  }
  headers['x-zeinth-backend'] = backendNama;
  if (failover) headers['x-zeinth-failover'] = '1';
  res.writeHead(up.status, headers);
  if (up.body) { for await (const c of up.body) res.write(c); }
  res.end();
}

async function proxyApi(req, res, u) {
  const headers = {};
  for (const k of ['range', 'accept', 'user-agent']) if (req.headers[k]) headers[k] = req.headers[k];
  const vid = videoIdDari(u.pathname);
  const sekarang = Date.now();

  // Urutan coba: sticky lagu ini dulu, lalu Railway, lalu Altare.
  let urutan = BACKENDS.slice();
  if (vid && stickyLagu.has(vid)) {
    const s = stickyLagu.get(vid);
    if (s.sampai > sekarang) urutan.sort((a, b) => (a.nama === s.backend ? -1 : b.nama === s.backend ? 1 : 0));
    else stickyLagu.delete(vid);
  }
  // Circuit breaker: backend cooldown di-skip selama masih ada backend lain.
  const tersedia = urutan.filter(b => cooldownSampai[b.nama] <= sekarang);
  if (tersedia.length) urutan = tersedia;

  let terakhir = null; // {up, backend} respons gagal terakhir untuk dibalas bila semua kena
  for (let i = 0; i < urutan.length; i++) {
    const backend = urutan[i];
    let up;
    try {
      up = await ambilBackend(backend, u.pathname, u.search, headers);
    } catch (e) {
      // Jaringan putus/timeout: tandai cooldown singkat, coba backend berikut.
      cooldownSampai[backend.nama] = Date.now() + 30000;
      console.warn('backend tidak terjangkau', backend.nama, u.pathname);
      continue;
    }
    if (layakFailover(up.status) && i < urutan.length - 1) {
      // Railway macet -> pindah Altare. Catat cooldown dari Retry-After.
      let retry = Number(up.headers.get('retry-after') || 0);
      if (!retry) {
        try { const j = await up.clone().json(); retry = Number(j.retryAfterSec || 0); } catch (e) {}
      }
      if (up.status === 429 && retry > 0) cooldownSampai[backend.nama] = Date.now() + Math.min(retry, 1800) * 1000;
      else if (up.status !== 429) cooldownSampai[backend.nama] = Date.now() + 30000;
      console.warn('failover', backend.nama, '->', urutan[i + 1].nama, u.pathname, 'status', up.status, 'retryAfter', retry || '-');
      try { await up.body?.cancel(); } catch (e) {}
      terakhir = { status: up.status, retryAfterSec: retry, backend: backend.nama };
      continue;
    }
    if (up.status === 429) {
      let retry = Number(up.headers.get('retry-after') || 0);
      if (retry > 0) cooldownSampai[backend.nama] = Date.now() + Math.min(retry, 1800) * 1000;
      // Dua-duanya kena: balas jeda terpanjang supaya player menunggu sekali.
      if (terakhir && terakhir.retryAfterSec > retry) {
        try { await up.body?.cancel(); } catch (e) {}
        res.writeHead(429, { 'Content-Type': 'application/json', 'Retry-After': String(terakhir.retryAfterSec), 'x-zeinth-backend': backend.nama, 'x-zeinth-failover': '1' });
        return res.end(JSON.stringify({ error: 'YouTube sedang membatasi akses server. Menunggu ' + terakhir.retryAfterSec + ' detik, lagu ini diputar lagi otomatis…', retryAfterSec: terakhir.retryAfterSec }));
      }
    }
    if (vid && (up.status === 200 || up.status === 206)) {
      stickyLagu.set(vid, { backend: backend.nama, sampai: Date.now() + STICKY_MS });
      if (stickyLagu.size > 2000) stickyLagu.delete(stickyLagu.keys().next().value);
    }
    return teruskan(up, res, backend.nama, i > 0 || (terakhir !== null));
  }
  // Semua backend tidak terjangkau jaringan.
  const sisa = Math.max(0, Math.ceil((Math.min(...BACKENDS.map(b => cooldownSampai[b.nama])) - Date.now()) / 1000));
  res.writeHead(502, { 'Content-Type': 'application/json', 'Retry-After': String(Math.max(sisa, 30)) });
  res.end(JSON.stringify({ error: 'Backend musik belum terjangkau', retryAfterSec: Math.max(sisa, 30) }));
}

async function healthGabungan(res) {
  const hasil = {};
  await Promise.all(BACKENDS.map(async b => {
    try {
      const ctrl = new AbortController();
      const t = setTimeout(() => ctrl.abort(), 4000);
      const r = await fetch(b.url + '/health', { signal: ctrl.signal });
      clearTimeout(t);
      hasil[b.nama] = await r.json();
    } catch (e) { hasil[b.nama] = { ok: false, error: 'tidak terjangkau' }; }
  }));
  const utama = hasil.railway || {};
  const ok = BACKENDS.some(b => hasil[b.nama] && hasil[b.nama].ok);
  res.writeHead(ok ? 200 : 502, { 'Content-Type': 'application/json', 'Cache-Control': 'no-store' });
  res.end(JSON.stringify(Object.assign({}, utama, { ok, backend: hasil, failoverSiap: BACKENDS.length > 1 })));
}

const server = http.createServer(async (req, res) => {
  try {
    const u = new URL(req.url, 'http://x');
    if (u.pathname === '/health') return healthGabungan(res);
    if (u.pathname.startsWith('/api/')) return proxyApi(req, res, u);
    let f = path.join(root, u.pathname === '/' ? 'index.html' : decodeURIComponent(u.pathname));
    if (!f.startsWith(root) || !fs.existsSync(f) || fs.statSync(f).isDirectory()) f = path.join(root, 'index.html');
    res.writeHead(200, { 'Content-Type': types[path.extname(f)] || 'application/octet-stream', 'Cache-Control': f.endsWith('index.html') || f.endsWith('sw.js') ? 'no-cache' : 'public,max-age=86400' });
    fs.createReadStream(f).pipe(res);
  } catch (e) {
    if (!res.headersSent) { res.writeHead(502, { 'Content-Type': 'application/json' }); }
    res.end(JSON.stringify({ error: 'Backend musik belum terjangkau' }));
  }
});

if (require.main === module) {
  server.listen(port, '0.0.0.0', () => console.log('zeinth frontend vm', port, 'backend', BACKENDS.map(b => b.nama + '=' + b.url).join(' ')));
}
module.exports = { server, BACKENDS, cooldownSampai, stickyLagu };
