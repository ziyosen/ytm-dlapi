/* api/meta.js — Metadata YT Music via sigma67/ytmusicapi (Python, MIT).
   Search/beranda/radio/lirik/saran lebih persis YT Music.
   ytmusicapi TIDAK mengambil stream audio; pemutaran tetap jalur lama.
   Cache metadata 30 menit + dedupe; gagal -> fallback endpoint lama di UI. */
const express = require('express');
const { spawn } = require('child_process');
const path = require('path');
const router = express.Router();

const PYTHON = process.env.YTM_PYTHON || '/opt/ytvenv/bin/python';
const SCRIPT = path.join(__dirname, 'ytm_meta.py');
const cache = new Map();
const TTL = 30 * 60 * 1000;

function panggil(req) {
  return new Promise(function (resolve, reject) {
    const p = spawn(PYTHON, [SCRIPT], { timeout: 25000 });
    let out = '', err = '';
    p.stdout.on('data', d => { out += d; });
    p.stderr.on('data', d => { err += d; });
    p.on('error', reject);
    p.on('close', function () {
      try {
        const j = JSON.parse(out.trim().split('\n').pop());
        if (j && j.ok) resolve(j); else reject(new Error((j && j.error) || 'ytmusicapi gagal'));
      } catch (e) { reject(new Error('ytmusicapi tidak menjawab')); }
    });
    p.stdin.end(JSON.stringify(req));
  });
}
function cached(kunci, req) {
  const c = cache.get(kunci);
  if (c && Date.now() - c.at < TTL) return Promise.resolve(c.data);
  if (c && c.promise) return c.promise;
  const promise = panggil(req).then(function (data) {
    cache.set(kunci, { at: Date.now(), data });
    if (cache.size > 200) cache.delete(cache.keys().next().value);
    return data;
  }).catch(function (e) { cache.delete(kunci); throw e; });
  cache.set(kunci, { at: 0, promise });
  return promise;
}
const VID = /^[A-Za-z0-9_-]{11}$/;
function gagal(res) { res.status(502).json({ ok: false, error: 'Metadata YT Music belum bisa diambil.' }); }

router.get('/meta/search', function (req, res) {
  const q = String(req.query.q || '').trim();
  const jenis = req.query.jenis === 'albums' ? 'albums' : 'songs';
  if (!q || q.length > 120) return res.status(400).json({ error: 'Kata kunci tidak valid' });
  cached('search|' + jenis + '|' + q.toLowerCase(), { aksi: 'search', q, jenis })
    .then(d => { res.setHeader('Cache-Control', 'public, max-age=60'); res.json(d.data); })
    .catch(() => gagal(res));
});
router.get('/meta/home', function (req, res) {
  cached('home', { aksi: 'home' })
    .then(d => { res.setHeader('Cache-Control', 'public, max-age=300'); res.json(d); })
    .catch(() => gagal(res));
});
router.get('/meta/radio/:videoId', function (req, res) {
  if (!VID.test(req.params.videoId)) return res.status(400).json({ error: 'videoId tidak valid' });
  cached('radio|' + req.params.videoId, { aksi: 'radio', videoId: req.params.videoId })
    .then(d => res.json({ ok: true, sumber: 'ytmusicapi', tracks: d.tracks }))
    .catch(() => gagal(res));
});
router.get('/meta/lyrics/:videoId', function (req, res) {
  if (!VID.test(req.params.videoId)) return res.status(400).json({ error: 'videoId tidak valid' });
  cached('lyrics|' + req.params.videoId, { aksi: 'lyrics', videoId: req.params.videoId })
    .then(d => res.json(d))
    .catch(() => gagal(res));
});
router.get('/meta/suggestions', function (req, res) {
  const q = String(req.query.q || '').trim();
  if (!q || q.length > 80) return res.json({ ok: true, data: [] });
  cached('sugg|' + q.toLowerCase(), { aksi: 'suggestions', q })
    .then(d => res.json(d)).catch(() => res.json({ ok: true, data: [] }));
});
module.exports = router;
