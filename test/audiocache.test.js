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
const ytdlp = require('../api/ytdlp.js');
const cache = require('../api/audiocache.js');

test('isi cache dari info terbukti, lalu ambil tanpa resolve', async () => {
  const payload = Buffer.alloc(100000, 7);
  // Stub pengunduh yt-dlp: tulis file seperti hasil unduhan asli.
  ytdlp.unduhAudio = async (videoId, dir) => {
    const f = path.join(dir, videoId + '.webm');
    fs.writeFileSync(f, payload);
    return f;
  };
  cache.jadwalkanIsi({ videoId: 'ABCDEFGHIJK', url: 'https://example.invalid/a', ext: 'webm', size: payload.length, headers: {} });
  let entri = null;
  for (let i = 0; i < 50 && !entri; i++) {
    await new Promise((r) => setTimeout(r, 100));
    entri = cache.ambil('ABCDEFGHIJK');
  }
  assert.ok(entri, 'entri cache terisi');
  assert.equal(entri.size, payload.length);
  assert.equal(cache.statistik().lagu, 1);
  assert.equal(cache.ambil('ZZZZZZZZZZZ'), null);
});
