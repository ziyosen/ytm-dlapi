/* ============================================================================
   api/search.js  —  Pencarian album & lagu
   ----------------------------------------------------------------------------
   Memakai ytmusic-api v5 (v4 sudah rusak: header X-YouTube-Client-Name hilang).
   Hasilnya dinormalkan supaya front-end cukup pakai: name, artist, cover.
   ========================================================================== */
const M = require('ytmusic-api');
const YTMusic = M.default || M;   // v5 mengekspor class langsung
const ytmusic = new YTMusic();
const express = require('express');
const router = express.Router();
const audioCache = require('./audiocache.js');

/* initialize() cukup sekali, lalu dipakai bersama */
let siap = null;
function init() {
    if (!siap) siap = ytmusic.initialize();
    return siap;
}

function thumb(list, fallback) {
    if (Array.isArray(list) && list.length) {
        return list[list.length - 1].url || list[0].url || fallback || '';
    }
    return fallback || '';
}

/* v4: artists = [{name}]  |  v5: artist = {name} */
function artistName(x) {
    if (!x) return '';
    if (Array.isArray(x)) return (x[0] && x[0].name) || '';
    if (typeof x === 'object') return x.name || '';
    return String(x);
}

/* Cache hasil pencarian bersama (10 menit) + dedupe inflight:
   kata kunci populer tidak menembak YouTube berulang saat ramai. */
const cacheCari = new Map();
const TTL_CARI = 30 * 60 * 1000;
function cariCached(kunci, fn) {
    const c = cacheCari.get(kunci);
    if (c && Date.now() - c.at < TTL_CARI) return Promise.resolve(c.data);
    if (c && c.promise) return c.promise;
    const promise = fn().then(function (data) {
        cacheCari.set(kunci, { at: Date.now(), data });
        if (cacheCari.size > 200) cacheCari.delete(cacheCari.keys().next().value);
        return data;
    }).catch(function (e) { cacheCari.delete(kunci); throw e; });
    cacheCari.set(kunci, { at: 0, promise });
    return promise;
}
function qValid(req, res) {
    const q = String(req.query.q || '').trim();
    if (!q || q.length > 120) { res.status(400).json({ error: 'Kata kunci tidak valid' }); return null; }
    return q;
}

/* ------------------------------- Album ---------------------------------- */
router.get('/album/search', function (req, res) {
    const q = qValid(req, res); if (!q) return;
    cariCached('album|' + q.toLowerCase(), function () {
        return init().then(function () { return ytmusic.searchAlbums(q); });
    })
        .then(function (list) {
            res.setHeader('Cache-Control', 'public, max-age=60');
            res.status(200).json((list || []).slice(0, 30).map(function (a) {
                return {
                    albumId: a.albumId || '',
                    playlistId: a.playlistId || '',
                    name: a.name || '',
                    artist: artistName(a.artist || a.artists),
                    year: a.year || '',
                    cover: thumb(a.thumbnails)
                };
            }));
        })
        .catch(function (err) {
            res.status(502).json({ error: 'Pencarian album gagal. Coba lagi sebentar.' });
        });
});

/* -------------------------------- Lagu ---------------------------------- */
router.get('/song/search', function (req, res) {
    const q = qValid(req, res); if (!q) return;
    cariCached('song|' + q.toLowerCase(), function () {
        return init().then(function () { return ytmusic.searchSongs(q); });
    })
        .then(function (list) {
            // Pilihan cepat halaman depan: hangatkan cache bertahap
            // (jeda + hormat cooldown di audiocache.prewarm).
            if (q.toLowerCase() === 'lagu indonesia populer') {
                audioCache.prewarm((list || []).slice(0, 4).map(function (s) { return s.videoId; }));
            }
            res.setHeader('Cache-Control', 'public, max-age=60');
            res.status(200).json((list || []).slice(0, 30).map(function (s) {
                return {
                    videoId: s.videoId || '',
                    title: s.name || '',
                    artist: artistName(s.artist || s.artists),
                    album: (s.album && s.album.name) || '',
                    cover: thumb(s.thumbnails)
                };
            }));
        })
        .catch(function (err) {
            res.status(502).json({ error: 'Pencarian lagu gagal. Coba lagi sebentar.' });
        });
});

module.exports = router;
