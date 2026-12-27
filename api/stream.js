/* ============================================================================
   api/stream.js  —  Streaming audio dari cache file ephemeral
   ----------------------------------------------------------------------------
   Alur (diperbaiki 27 Des 2026 malam):
     1. Cache hit  -> Range 206 dari file lokal, tanpa YouTube.
     2. Cache miss -> yt-dlp mengunduh UTUH sekali ke cache (cookie akun
        khusus bila terpasang, PO token bgutil, chunk HTTP 1 MB), lalu
        Range dilayani lokal. Proxy segmen ke googlevideo ditinggalkan:
        segmen pertama 206 tetapi segmen kedua 403 dan fallback-nya
        memicu cooldown bot-check (pesan "Menunggu 69 detik" di Bos).
     3. Bot-check  -> 429 + Retry-After; frontend menunggu lalu memutar
        lagu yang sama otomatis, bukan skip massal.
   Cache ephemeral berbatas (lihat audiocache.js), hilang saat redeploy.
   ========================================================================== */
const express = require('express');
const fs = require('fs');
const { unduhAudio } = require('./ytdlp.js');
const { parseRange } = require('./range.js');
const audioCache = require('./audiocache.js');
const TIPE = { m4a: 'audio/mp4', mp4: 'audio/mp4', webm: 'audio/webm', opus: 'audio/ogg', ogg: 'audio/ogg', mp3: 'audio/mpeg' };

const router = express.Router();

/* Segmen per response ke browser: 1 MB, browser <audio> meminta
   berikutnya otomatis; seek tetap jalan lewat Range lokal. */
const UKURAN_SEG = 1024 * 1024;

function balasErrorResolve(res, err) {
    if (err && (err.code === 'BOT_CHECK_COOLDOWN' || err.code === 'QUEUE_FULL')) {
        res.setHeader('Retry-After', String(err.retryAfterSec || 90));
        return res.status(429).json({ error: err.message, retryAfterSec: err.retryAfterSec || 90 });
    }
    // Jangan bocorkan detail upstream/cookie ke publik.
    return res.status(502).json({ error: 'Gagal memutar lagu ini. Coba lagu lain atau tunggu sebentar.' });
}

function layaniFile(req, res, entri, sumber) {
    const rangeHeader = req.headers.range || '';
    const r = parseRange(rangeHeader, entri.size, UKURAN_SEG) ||
        { mulai: 0, akhir: Math.min(UKURAN_SEG, entri.size) - 1 };
    if (r.tidakPuas) {
        res.setHeader('Content-Range', 'bytes */' + entri.size);
        return res.status(416).json({ error: 'Range di luar ukuran audio' });
    }
    res.status(206);
    res.setHeader('Content-Type', TIPE[entri.ext] || 'audio/webm');
    res.setHeader('Accept-Ranges', 'bytes');
    res.setHeader('Cache-Control', 'no-store');
    res.setHeader('X-Sumber', sumber);
    res.setHeader('Content-Range', 'bytes ' + r.mulai + '-' + r.akhir + '/' + entri.size);
    res.setHeader('Content-Length', String(r.akhir - r.mulai + 1));
    const body = fs.createReadStream(entri.file, { start: r.mulai, end: r.akhir });
    req.on('close', function () { try { body.destroy(); } catch (e) {} });
    body.on('error', function () { try { res.end(); } catch (e) {} });
    return body.pipe(res);
}

router.get('/song/:videoId', async function (req, res) {
    const videoId = req.params.videoId;
    if (!/^[A-Za-z0-9_-]{11}$/.test(videoId)) {
        return res.status(400).json({ error: 'videoId tidak valid' });
    }
    const dariCache = audioCache.ambil(videoId);
    if (dariCache) return layaniFile(req, res, dariCache, 'cache-audio');
    try {
        const entri = await audioCache.pastikan(videoId, unduhAudio);
        return layaniFile(req, res, entri, 'unduh-cache');
    } catch (err) {
        if (!res.headersSent) return balasErrorResolve(res, err);
        try { res.end(); } catch (e) { /* diabaikan */ }
    }
});

/* ---- Siapkan SATU lagu berikutnya: unduh utuh ke cache ----
   Frontend memanggil ini setelah lagu aktif berjalan 25 detik, dan
   juga saat error untuk membedakan cooldown (429) vs gagal biasa.
   Menunggu sampai cache siap supaya putar ulang sesudahnya mulus. */
router.get('/prepare/:videoId', async function (req, res) {
    const videoId = req.params.videoId;
    if (!/^[A-Za-z0-9_-]{11}$/.test(videoId)) {
        return res.status(400).json({ error: 'videoId tidak valid' });
    }
    if (audioCache.ambil(videoId)) {
        return res.status(200).json({ ok: true, videoId: videoId, cached: true });
    }
    try {
        await audioCache.pastikan(videoId, unduhAudio);
        res.status(200).json({ ok: true, videoId: videoId, cached: true });
    } catch (err) {
        if (err && (err.code === 'BOT_CHECK_COOLDOWN' || err.code === 'QUEUE_FULL')) {
            res.setHeader('Retry-After', String(err.retryAfterSec || 90));
            return res.status(429).json({ ok: false, error: err.message, retryAfterSec: err.retryAfterSec || 90 });
        }
        res.status(502).json({ ok: false, error: 'Lagu berikutnya belum bisa disiapkan.' });
    }
});

module.exports = router;
