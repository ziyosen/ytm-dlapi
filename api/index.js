/* ============================================================================
   api/index.js  —  Entry point untuk Vercel (serverless function)
   ----------------------------------------------------------------------------
   Ini SATU-SATUNYA function yang dipakai Vercel. Semua request diarahkan ke
   sini lewat `vercel.json`.

   Untuk jalan di komputer sendiri, tetap pakai:  node index.js
   ========================================================================== */
const path = require('path');
const express = require('express');

const app = express();
app.disable('x-powered-by');
// Di belakang Railway/Cloudflare set TRUST_PROXY=1 supaya req.ip asli.
// Default mati: X-Forwarded-For dari publik tidak dipercaya (anti spoof rate-limit).
if (process.env.TRUST_PROXY === '1') app.set('trust proxy', 1);
app.use(function (req, res, next) {
    res.setHeader('X-Content-Type-Options', 'nosniff');
    res.setHeader('Referrer-Policy', 'strict-origin-when-cross-origin');
    res.setHeader('X-Frame-Options', 'SAMEORIGIN');
    res.setHeader('Permissions-Policy', 'camera=(), microphone=(), geolocation=()');
    next();
});

const search = require('./search.js');
const get = require('./get.js');
const stream = require('./stream.js');
const meta = require('./meta.js');

// path.join WAJIB dipakai supaya tidak ada '..' di dalam path.
// res.sendFile menolak path yang mengandung '..' (403 Forbidden).
//
// Folder `public/` dipakai bersama:
//   - Vercel menyajikannya otomatis sebagai file statis (halaman depan = /)
//   - server lokal (node index.js) juga menyajikannya lewat express.static
const FRONTEND = path.join(__dirname, '..', 'public');

/* ------------------------------ CORS ------------------------------ */
// Default: hanya same-origin (UI kita sendiri). Domain lain yang boleh
// memakai API didaftarkan lewat CORS_ORIGINS (pisah koma), mis.
// CORS_ORIGINS=https://musik.example.com
const CORS_ORIGINS = (process.env.CORS_ORIGINS || '').split(',').map(x => x.trim()).filter(Boolean);
app.use(function (req, res, next) {
    const origin = req.headers.origin || '';
    if (origin && CORS_ORIGINS.includes(origin)) {
        res.setHeader('Access-Control-Allow-Origin', origin);
        res.setHeader('Vary', 'Origin');
        res.setHeader('Access-Control-Allow-Methods', 'GET, OPTIONS');
        res.setHeader('Access-Control-Allow-Headers', 'Content-Type, Range');
        res.setHeader('Access-Control-Expose-Headers', 'Content-Range, Accept-Ranges, Content-Length');
    }
    if (req.method === 'OPTIONS') { res.status(204).end(); return; }
    next();
});

/* --------------------- Rate limit ringan (anti-serobot) ------------------ */
// Sederhana tanpa dependensi: maks 120 request/menit per IP utk /api.
// Kalau lewat, balas 429 — melindungi kuota Vercel dari pemakaian ekstrem.
const ipHit = new Map();          // ip|kelas -> { menit, hitung }
// Bertingkat: resolve/search mahal dibatasi ketat, segmen stream longgar.
function batasUntuk(path) {
    if (path.startsWith('/api/stream/prepare/')) return 30;
    if (path.startsWith('/api/stream/')) return 600;
    return 90;
}

function cekRateLimit(req, res, next) {
    const ip = req.ip || req.socket.remoteAddress || 'tak-dikenal';
    const sekarang = Math.floor(Date.now() / 60000); // nomor menit sekarang

    const kunci = ip + '|' + batasUntuk(req.path);
    let data = ipHit.get(kunci);
    if (!data || data.menit !== sekarang) {
        data = { menit: sekarang, hitung: 0 };
        ipHit.set(kunci, data);
    }
    data.hitung++;

    // Bersihkan entri lama biar Map tidak menumpuk
    if (ipHit.size > 5000) {
        for (const [k, v] of ipHit) {
            if (v.menit < sekarang - 2) ipHit.delete(k);
        }
    }

    const batas = batasUntuk(req.path);
    res.setHeader('X-RateLimit-Limit', batas);
    res.setHeader('X-RateLimit-Remaining', Math.max(0, batas - data.hitung));

    if (data.hitung > batas) {
        res.setHeader('Retry-After', '60');
        res.status(429).json({ error: 'Terlalu banyak request. Coba lagi sebentar.' });
        return;
    }
    next();
}

app.use('/api/', cekRateLimit);

/* ------------------------------ Halaman depan ---------------------------- */
app.get('/', (req, res) => {
    res.sendFile(`${FRONTEND}/index.html`);
});

/* Health check ringan (tanpa resolve lagu) untuk cek deploy/rotasi */
app.get('/health', (req, res) => {
    const { sisaCooldown, cookieSiap, sabrSiap, ejsSiap, bgutilSiap, cooldownLevel } = require('./ytdlp.js');
    res.status(200).json({ ok: true, cooldownBotCheckDetik: sisaCooldown(), uptimeDetik: Math.floor(process.uptime()), cacheAudio: require('./audiocache.js').statistik(), cookieOpsionalSiap: cookieSiap(), sabrSiap: sabrSiap(), ejsSiap: ejsSiap(), bgutilSiap: bgutilSiap(), ytmusicapi: true, cooldownLevel: cooldownLevel() });
});

/* --------------------------------- Routes -------------------------------- */
app.use('/api/', meta);
app.use('/api/', search);
app.use('/api/get', get);
app.use('/api/stream', stream);

/* Penghangat cache berkala: cache jangan sampai dingin (20 mnt). */
try { require('./penghangat.js').mulaiPenghangat(); } catch (e) {}

/* ------------------------------- File statis ----------------------------- */
app.use(express.static(FRONTEND, {
    setHeaders: function (res, filePath) {
        if (filePath.endsWith('sw.js')) res.setHeader('Cache-Control', 'no-cache');
        if (filePath.endsWith('.webmanifest')) res.setHeader('Content-Type', 'application/manifest+json');
    }
}));

/* --------------------------------- Export -------------------------------- */
// Vercel membutuhkan app-nya di-export. JANGAN pakai app.listen() di sini.
module.exports = app;
