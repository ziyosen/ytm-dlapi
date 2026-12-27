/* ============================================================================
   api/stream.js  —  Streaming audio online + cache ephemeral
   ----------------------------------------------------------------------------
   Jalur pemulihan (27 Des 2026 malam): proxy segmen Range 1 MB ke
   googlevideo adalah jalur yang terbukti bunyi. Unduh-utuh-ke-cache
   dicoba dan terbukti LEBIH PARAH (bot-check, lagu tidak bunyi sama
   sekali), jadi di-rollback.
     1. Cache hit -> Range 206 dari file lokal.
     2. Cache miss -> resolve (web_safari,mweb,tv + PO token bgutil, tanpa
        cookie dulu; cookie cadangan hanya bila bot-check), proxy
        segmen dengan header persis yt-dlp, tee-cache byte yang lewat.
     3. Segmen 403/401 -> lupakan URL, resolve ulang paksa SATU kali
        client yang sama. TIDAK ada fallback android_vr (itu yang
        memicu cooldown 90 detik dan pesan "Menunggu 69 detik").
     4. Bot-check resolve -> 429 + Retry-After.
   ========================================================================== */
const express = require('express');
const fs = require('fs');
const { Readable, Transform } = require('stream');
const { infoLagu, lupakan, unduhAudio, sisaCooldown } = require('./ytdlp.js');
const { infoVisionos, lupakanVisionos } = require('./visionos.js');
const { parseRange } = require('./range.js');
const audioCache = require('./audiocache.js');
const TIPE = { m4a: 'audio/mp4', mp4: 'audio/mp4', webm: 'audio/webm', opus: 'audio/ogg', ogg: 'audio/ogg', mp3: 'audio/mpeg' };

const router = express.Router();
const UA = 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 ' +
    '(KHTML, like Gecko) Chrome/149.0.0.0 Safari/537.36';
/* Bounded range kecil: googlevideo membatasi URL client tertentu
   hanya untuk range terbatas / 1 MiB pertama (temuan limusic).
   256 KB per response, browser meminta berikutnya otomatis. */
const UKURAN_SEG = 256 * 1024;

/* Isi cache penuh lagu aktif di latar belakang, dedupe + hormat
   cooldown di audiocache.jadwalkanPastikan. Tidak pernah ditunggu
   response seek/stream (itu akar seek 26 detik). */
function jadwalIsiBackground(videoId, tundaMs) {
    const jalan = function () {
        if (sisaCooldown() > 0) return;
        audioCache.jadwalkanPastikan(videoId, unduhAudio);
    };
    if (tundaMs > 0) {
        const t = setTimeout(jalan, tundaMs);
        if (t.unref) t.unref();
    } else jalan();
}

function balasErrorResolve(res, err) {
    if (err && (err.code === 'BOT_CHECK_COOLDOWN' || err.code === 'QUEUE_FULL')) {
        res.setHeader('Retry-After', String(err.retryAfterSec || 90));
        return res.status(429).json({ error: err.message, retryAfterSec: err.retryAfterSec || 90 });
    }
    return res.status(502).json({ error: 'Gagal memutar lagu ini. Coba lagu lain atau tunggu sebentar.' });
}

function layaniCache(req, res, entri) {
    const r = parseRange(req.headers.range || '', entri.size, UKURAN_SEG) ||
        { mulai: 0, akhir: Math.min(UKURAN_SEG, entri.size) - 1 };
    if (r.tidakPuas) {
        res.setHeader('Content-Range', 'bytes */' + entri.size);
        return res.status(416).json({ error: 'Range di luar ukuran audio' });
    }
    res.status(206);
    res.setHeader('Content-Type', TIPE[entri.ext] || 'audio/webm');
    res.setHeader('Accept-Ranges', 'bytes');
    res.setHeader('Cache-Control', 'no-store');
    res.setHeader('X-Sumber', 'cache-audio');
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
    if (dariCache) return layaniCache(req, res, dariCache);
    try {
        /* VISIONOS dulu (URL langsung, main sampai habis); yt-dlp
           mweb+PO token sebagai fallback bila InnerTube menolak. */
        let info = null;
        let sumberResolve = 'visionos';
        try {
            info = await infoVisionos(videoId, { m4a: req.query.fmt === 'm4a', hemat: req.query.hemat === '1' });
            console.log('resolve ok', videoId, 'client=visionos-innertube');
        } catch (e) {
            console.warn('resolve gagal', videoId, 'client=visionos-innertube',
                String(e && e.message || e).slice(0, 140));
            info = await infoLagu(videoId, false, '');
            sumberResolve = 'ytdlp';
        }
        const totalUkuran = info.size || 0;
        const r = parseRange(req.headers.range || '', totalUkuran, UKURAN_SEG) ||
            { mulai: 0, akhir: UKURAN_SEG - 1 };
        if (r.tidakPuas) {
            if (totalUkuran) res.setHeader('Content-Range', 'bytes */' + totalUkuran);
            return res.status(416).json({ error: 'Range di luar ukuran audio' });
        }
        const mulai = r.mulai, akhir = r.akhir;
        const ambil = function (inf) {
            const h = Object.assign({}, inf.headers || {});
            if (!h['User-Agent'] && !h['user-agent']) h['User-Agent'] = UA;
            h.Range = 'bytes=' + mulai + '-' + akhir;
            return fetch(inf.url, { headers: h });
        };
        let upstream = await ambil(info);
        if (upstream.status === 403 || upstream.status === 401) {
            /* URL ditolak: resolve ulang paksa satu kali, client sama.
               Bukan android_vr, bukan burst. Range seek yang sama
               (256 KB) langsung dilayani, tidak menunggu unduh utuh. */
            try {
                let infoBaru;
                if (sumberResolve === 'visionos') {
                    lupakanVisionos(videoId);
                    infoBaru = await infoVisionos(videoId, { m4a: req.query.fmt === 'm4a', hemat: req.query.hemat === '1' });
                } else {
                    lupakan(videoId, '');
                    infoBaru = await infoLagu(videoId, true, '');
                }
                const upBaru = await ambil(infoBaru);
                if (upBaru.ok || upBaru.status === 206) { info = infoBaru; upstream = upBaru; }
            } catch (e) {
                if (e && e.code === 'BOT_CHECK_COOLDOWN') throw e;
                /* pertahankan upstream 403 untuk percobaan alternatif */
            }
        }
        if (upstream.status === 403 || upstream.status === 401) {
            /* Resolver ALTERNATIF satu kali untuk Range seek yang sama:
               visionos <-> yt-dlp. Offset byte hanya sah bila format
               sama (atau dari awal); format beda tidak dipakai untuk
               seek tengah supaya posisi lagu tidak melompat salah. */
            try {
                const infoAlt = sumberResolve === 'visionos'
                    ? await infoLagu(videoId, false, '')
                    : await infoVisionos(videoId, { m4a: req.query.fmt === 'm4a', hemat: req.query.hemat === '1' });
                if (mulai === 0 || (infoAlt.ext || '') === (info.ext || '')) {
                    const upAlt = await ambil(infoAlt);
                    if (upAlt.ok || upAlt.status === 206) {
                        info = infoAlt; upstream = upAlt;
                        sumberResolve = sumberResolve === 'visionos' ? 'ytdlp' : 'visionos';
                        console.log('seek resolver alternatif ok', videoId, 'client=' + sumberResolve);
                    }
                }
            } catch (e) {
                if (e && e.code === 'BOT_CHECK_COOLDOWN') throw e;
                /* tetap gagal cepat di bawah, bukan menunggu unduh utuh */
            }
        }
        if (!upstream.ok && upstream.status !== 206) {
            /* Segmen ditolak: jadwalkan isi cache penuh di LATAR
               BELAKANG (dedupe, hormat cooldown, gagal ditahan
               5 menit) lalu balas CEPAT supaya player retry lagu
               yang sama. Dulu di sini await unduh utuh: seek lagu
               dingin terukur ~26 detik muter. */
            jadwalIsiBackground(videoId, 0);
            return res.status(502).json({ error: 'Server audio YouTube menolak (HTTP ' + upstream.status + ')' });
        }
        /* Lagu aktif mulai diisi cache sejak segmen awal berhasil:
           tee-cache mencatat byte yang lewat, dan isi penuh
           dijadwalkan background sesudah 20 detik (lagu terbukti
           diputar, bukan sekadar diklik) tanpa menghalangi stream. */
        if (mulai === 0) jadwalIsiBackground(videoId, 20000);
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
            try { res.end(); } catch (e) {}
            try { body.destroy(); } catch (e) {}
        }
        req.on('close', tutupRapi);
        body.on('error', tutupRapi);
        res.on('finish', function () { selesai = true; });
        aliran.pipe(res);
    } catch (err) {
        if (!res.headersSent) return balasErrorResolve(res, err);
        try { res.end(); } catch (e) {}
    }
});

/* Uji jalur langsung (gas Bos 27 Des 2026 20:44): server hanya
   resolve, browser memutar audio langsung dari googlevideo memakai
   IP pengguna. Cookie TIDAK pernah dikirim ke browser — hanya URL
   audio bertanda tangan. Bila URL terikat IP server, browser kena
   403 dan frontend fallback ke /song (proxy+cache) otomatis. */
router.get('/direct/:videoId', async function (req, res) {
    const videoId = req.params.videoId;
    if (!/^[A-Za-z0-9_-]{11}$/.test(videoId)) {
        return res.status(400).json({ error: 'videoId tidak valid' });
    }
    if (audioCache.ambil(videoId)) {
        return res.status(200).json({ ok: true, mode: 'cache', url: '/api/stream/song/' + videoId });
    }
    try {
        let info = null, client = 'visionos';
        try { info = await infoVisionos(videoId); }
        catch (e) { info = await infoLagu(videoId, false, ''); client = 'ytdlp'; }
        res.setHeader('Cache-Control', 'no-store');
        return res.status(200).json({ ok: true, mode: 'direct', client: client,
            url: info.url, ext: info.ext, size: info.size || 0, title: info.title });
    } catch (err) {
        return balasErrorResolve(res, err);
    }
});

/* Siapkan lagu berikutnya: resolve URL saja (tanpa unduh). */
router.get('/prepare/:videoId', async function (req, res) {
    const videoId = req.params.videoId;
    if (!/^[A-Za-z0-9_-]{11}$/.test(videoId)) {
        return res.status(400).json({ error: 'videoId tidak valid' });
    }
    if (audioCache.ambil(videoId)) {
        return res.status(200).json({ ok: true, videoId: videoId, cached: true });
    }
    try {
        let info;
        try { info = await infoVisionos(videoId, {}); }
        catch (e) { info = await infoLagu(videoId, false, ''); }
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
