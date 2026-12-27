const test = require('node:test');
const assert = require('node:assert');
const fs = require('fs');
const path = require('path');
const root = path.join(__dirname, '..');
const html = fs.readFileSync(path.join(root, 'public/index.html'), 'utf8');

test('cache perangkat IndexedDB LRU/TTL ala Metrolist', () => {
  for (const x of [
    'zeinth-device-cache', 'indexedDB.open', 'CACHE_PERANGKAT_MAKS = 256',
    'CACHE_PERANGKAT_PER_LAGU = 25', 'CACHE_PERANGKAT_TTL = 72',
    'PRE_CACHE_BYTE = 1024 * 1024', 'rapikanCachePerangkat',
    'Memutar dari cache perangkat', 'URL.createObjectURL',
    'Hapus cache perangkat', 'navigator.storage.persist'
  ]) assert.ok(html.includes(x), x);
});

test('pre-cache 2 lagu berikutnya setelah 1,5 detik, serial anti-burst', () => {
  assert.ok(html.includes('AudioEl.currentTime >= 1.5'));
  assert.ok(html.includes('preCacheDuaBerikutnya'));
  assert.ok(html.includes('queue[qIndex + 1], queue[qIndex + 2]'));
  assert.ok(html.includes('antreanCachePerangkat'));
  assert.ok(html.includes('cachePerangkatGagal'));
});

test('cookie tidak bocor ke browser/cache perangkat', () => {
  assert.ok(!html.includes('YTDLP_COOKIES'));
  assert.ok(!/document\.cookie/.test(html));
});
