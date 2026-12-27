/* ============================================================================
   api/stream.js  —  Streaming audio online (tanpa download lagu)
   ----------------------------------------------------------------------------
   Alur bersih (pola bot musik Telegram):
     1. Satu lagu = satu resolve (diatur semaphore di ytdlp.js).
     2. Satu jalur utama (client default) + satu fallback ('tv').
     3. URL audio diproksi per segmen Range supaya bisa seek dan tidak
        kena batas durasi fungsi serverless.
     4. URL kedaluwarsa (403/401) -> resolve ulang SATU kali.
     5. Bot-check -> cooldown di ytdlp.js, di sini dibalas 429 +
        Retry-After supaya frontend berhenti, bukan skip massal.
   Tidak ada gudang/file lagu: audio mengalir langsung, tidak disimpan.
   ========================================================================== */
const express = require('express');
const { Readable } = require('stream');
const { infoLagu, lupakan } = require('./ytdlp.js');
const { parseRange } = require('./range.js');
const fs = require('fs');
const { Transform } = require('stream');
const audioCache = require('./audiocache.js');
const TIPE = { m4a: 'audio/mp4', mp4: 'audio/mp4', webm: 'audio/webm', opus: 'audio/ogg', ogg: 'audio/ogg', mp3: 'audio/mpeg' };

const router = express.Router();

const UA = 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 ' +
    '(KHTML, like Gecko) Chrome/149.0.0.0 Safari/537.36';
/* PENTING: UA ini HARUS sama dengan yang dipakai yt-dlp saat mengambil URL.
   Kalau berbeda, googlevideo menjawab 403. */

/* Ukuran segmen per request: 1 MB. Range besar ke googlevideo kena
   403 (terbukti 27 Des 2026); browser <audio> meminta segmen
   berikutnya otomatis, jadi lagu sepanjang apa pun tetap utuh. */
const UKURAN_SEG = 1024 * 1024;

function balasErrorResolve(res, err) {
    if (err && (err.code === 'BOT_CHECK_COOLDOWN' || err.code === 'QUEUE_FULL')) {
        res.setHeader('Retry-After', String(err.retryAfterSec || 90));
        return res.status(429).json({ error: err.message, retryAfterSec: err.retryAfterSec || 90 });
    }
    // Jangan bocorkan detail upstream/cookie ke publik.
    return res.status(502).json({ error: 'Gagal memutar lagu ini. Coba lagu lain atau tunggu sebentar.' });
}

router.get('/song/:videoId', async function (req, res) {
    const videoId = req.params.videoId;
    if (!/^[A-Za-z0-9_-]{11}$/.test(videoId)) {
        return res.status(400).json({ error: 'videoId tidak valid' });
    }

    const rangeHeader = req.headers.range || '';
    // Cache audio dulu: lagu yang sudah pernah bunyi dilayani dari file
    // lokal tanpa resolve YouTube (kebal cooldown bot-check).
    const dariCache = audioCache.ambil(videoId);
    if (dariCache) {
        const r = parseRange(rangeHeader, dariCache.size, UKURAN_SEG) || { mulai: 0, akhir: Math.min(UKURAN_SEG, dariCache.size) - 1 };
        if (r.tidakPuas) {
            res.setHeader('Content-Range', 'bytes */' + dariCache.size);
            return res.status(416).json({ error: 'Range di luar ukuran audio' });
        }
        res.status(206);
        res.setHeader('Content-Type', TIPE[dariCache.ext] || 'audio/webm');
        res.setHeader('Accept-Ranges', 'bytes');
        res.setHeader('Cache-Control', 'no-store');
        res.setHeader('X-Sumber', 'cache-audio');
        res.setHeader('Content-Range', 'bytes ' + r.mulai + '-' + r.akhir + '/' + dariCache.size);
        res.setHeader('Content-Length', String(r.akhir - r.mulai + 1));
        const body = fs.createReadStream(dariCache.file, { start: r.mulai, end: r.akhir });
        req.on('close', function () { try { body.destroy(); } catch (e) {} });
        body.on('error', function () { try { res.end(); } catch (e) {} });
        return body.pipe(res);
    }
    try {
        let info = await infoLagu(videoId, false, '');
        const totalUkuran = info.size || 0;
        const r = parseRange(rangeHeader, totalUkuran, UKURAN_SEG) || { mulai: 0, akhir: UKURAN_SEG - 1 };
        if (r.tidakPuas) {
            if (totalUkuran) res.setHeader('Content-Range', 'bytes */' + totalUkuran);
            return res.status(416).json({ error: 'Range di luar ukuran audio' });
        }
        let mulai = r.mulai, akhir = r.akhir;

        const ambil = function (inf) {
            const h = Object.assign({}, inf.headers || {});
            if (!h['User-Agent'] && !h['user-agent']) h['User-Agent'] = UA;
            h.Range = 'bytes=' + mulai + '-' + akhir;
            return fetch(inf.url, { headers: h });
        };

        let upstream = await ambil(info);
        if (upstream.status === 403 || upstream.status === 401) {
            /* URL ditolak/kedaluwarsa: coba client fallback android_vr
               satu kali (fingerprint + header berbeda), bukan retry sama. */
            try {
                const infoFb = await infoLagu(videoId, false, process.env.YTDLP_FALLBACK_CLIENT || 'android_vr');
                const upFb = await ambil(infoFb);
                if (upFb.ok || upFb.status === 206) { info = infoFb; upstream = upFb; }
            } catch (e) { /* pertahankan upstream 403 untuk pesan error */ }
        }
        if (!upstream.ok && upstream.status !== 206) {
            return res.status(502).json({ error: 'Server audio YouTube menolak (HTTP ' + upstream.status + ')' });
        }
        // Tee-cache disiapkan di bawah saat byte mengalir ke pendengar.

        let total = totalUkuran;
        const cr = upstream.headers.get('content-range');
        if (cr) {
            const t = /\/(\d+)$/.exec(cr.trim());
            if (t) total = parseInt(t[1], 10);
        }

        res.status(206);
        res.setHeader('Content-Type', TIPE[info.ext] || upstream.headers.get('content-type') || 'audio/mp4');
        res.setHeader('Accept-Ranges', 'bytes');
        res.setHeader('Cache-Control', 'no-store');
        res.setHeader('X-Sumber', 'stream');
        if (total > 0) {
            res.setHeader('Content-Range', 'bytes ' + mulai + '-' + akhir + '/' + total);
            res.setHeader('Content-Length', String(akhir - mulai + 1));
        } else {
            if (cr) res.setHeader('Content-Range', cr);
            const cl = upstream.headers.get('content-length');
            if (cl) res.setHeader('Content-Length', cl);
        }

        const body = Readable.fromWeb(upstream.body);
        // Tee: salin byte yang diputar ke file cache pada offset-nya.
        const tee = total > 0 ? audioCache.catatSegmen(videoId, total, info.ext, mulai, akhir) : null;
        let aliran = body;
        if (tee) {
            const penulis = fs.createWriteStream(tee.file, { flags: 'r+', start: mulai });
            penulis.on('error', function () {});
            aliran = body.pipe(new Transform({
                transform: function (chunk, enc, cb) { penulis.write(chunk); cb(null, chunk); },
                flush: function (cb) { penulis.end(function () { tee.selesai(); cb(); }); }
            }));
        }
        let selesai = false;
        function tutupRapi() {
            if (selesai) return;
            selesai = true;
            try { res.end(); } catch (e) { /* diabaikan */ }
            try { body.destroy(); } catch (e) { /* diabaikan */ }
        }
        req.on('close', tutupRapi);
        body.on('error', tutupRapi);
        res.on('finish', function () { selesai = true; });
        aliran.pipe(res);
    } catch (err) {
        if (!res.headersSent) return balasErrorResolve(res, err);
        try { res.end(); } catch (e) { /* diabaikan */ }
    }
});

/* ---- Siapkan SATU lagu berikutnya (resolve URL saja, tanpa download) ----
   Frontend hanya memanggil ini untuk satu lagu setelah lagu aktif
   benar-benar berbunyi. Semaphore + cooldown yang sama berlaku. */
router.get('/prepare/:videoId', async function (req, res) {
    const videoId = req.params.videoId;
    if (!/^[A-Za-z0-9_-]{11}$/.test(videoId)) {
        return res.status(400).json({ error: 'videoId tidak valid' });
    }
    if (audioCache.ambil(videoId)) {
        return res.status(200).json({ ok: true, videoId: videoId, cached: true });
    }
    try {
        const info = await infoLagu(videoId, false, '');
        res.status(200).json({ ok: true, videoId: videoId, title: info.title });
    } catch (err) {
        if (err && (err.code === 'BOT_CHECK_COOLDOWN' || err.code === 'QUEUE_FULL')) {
            res.setHeader('Retry-After', String(err.retryAfterSec || 90));
            return res.status(429).json({ ok: false, error: err.message, retryAfterSec: err.retryAfterSec || 90 });
        }
        res.status(502).json({ ok: false, error: 'Lagu berikutnya belum bisa disiapkan.' });
    }
});

module.exports = router;
