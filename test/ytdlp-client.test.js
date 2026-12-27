const test = require('node:test');
const assert = require('node:assert');
const fs = require('fs');
const path = require('path');

const sumber = fs.readFileSync(path.join(__dirname, '..', 'api', 'ytdlp.js'), 'utf8');

test('client yt-dlp WebPO saja: web_safari,mweb,tv', () => {
  assert.match(sumber, /YTDLP_PLAYER_CLIENTS \|\| 'web_safari,mweb,tv'/);
  assert.doesNotMatch(sumber, /'visionos'|'mweb,web_music'/);
});

test('health helper ejs/bgutil mengembalikan boolean', () => {
  const { ejsSiap, bgutilSiap } = require('../api/ytdlp.js');
  assert.equal(typeof ejsSiap(), 'boolean');
  assert.equal(typeof bgutilSiap(), 'boolean');
});

test('supervisor Altare menjalankan server bgutil dan pidfile tunnel', () => {
  const sup = fs.readFileSync(path.join(__dirname, '..', 'altare', 'supervisor-zeinth.sh'), 'utf8');
  assert.match(sup, /bgutil\/server\/build\/main\.js|build\/main\.js --host 127\.0\.0\.1 --port 4416/);
  assert.match(sup, /run\/tunnel\.pid/);
  assert.match(sup, /YTDLP_PLUGIN_DIRS/);
});
