const test = require('node:test');
const assert = require('node:assert');
const fs = require('fs');
const path = require('path');
const root = path.join(__dirname, '..');
const html = fs.readFileSync(path.join(root, 'public/index.html'), 'utf8');

test('media session lengkap', () => {
  for (const x of ['MediaMetadata','playbackState','setPositionState','seekbackward','seekforward','seekto','stop','previoustrack','nexttrack','visibilitychange','serviceWorker'])
    assert.ok(html.includes(x), x);
  assert.ok(!/visibilitychange[\s\S]{0,200}AudioEl\.pause/.test(html), 'visibilitychange tidak boleh pause');
});
test('manifest + sw shell saja', () => {
  const m = JSON.parse(fs.readFileSync(path.join(root, 'public/manifest.webmanifest'), 'utf8'));
  assert.equal(m.display, 'standalone');
  const sw = fs.readFileSync(path.join(root, 'public/sw.js'), 'utf8');
  assert.ok(sw.includes("startsWith('/api/')"));
});
test('cache hangat: TTL 72 jam + penghangat 20 menit', () => {
  const ac = fs.readFileSync(path.join(root, 'api/audiocache.js'), 'utf8');
  assert.ok(ac.includes("AUDIO_CACHE_TTL_HOURS', 72"));
  const ph = fs.readFileSync(path.join(root, 'api/penghangat.js'), 'utf8');
  assert.ok(ph.includes('20 * 60 * 1000'));
});
