const { test } = require('node:test');
const assert = require('node:assert');
const { parseRange } = require('../api/range.js');
const { parseLink } = require('../api/get.js');

test('range awal dibatasi segmen', () => {
  assert.deepEqual(parseRange('bytes=0-', 100000000, 1000), { mulai: 0, akhir: 999 });
});
test('range tengah', () => {
  assert.deepEqual(parseRange('bytes=500-599', 10000, 1000), { mulai: 500, akhir: 599 });
});
test('suffix range = byte terakhir', () => {
  assert.deepEqual(parseRange('bytes=-500', 10000, 1000), { mulai: 9500, akhir: 9999 });
});
test('di luar ukuran = tidak puas', () => {
  assert.equal(parseRange('bytes=10000-', 10000, 1000).tidakPuas, true);
});
test('tanpa header = segmen pertama', () => {
  assert.deepEqual(parseRange('', 500, 1000), { mulai: 0, akhir: 499 });
});
test('link youtube dikenali, host lain ditolak (anti SSRF)', () => {
  assert.equal(parseLink('https://music.youtube.com/watch?v=Zq1Jg0H5fzc').videoId, 'Zq1Jg0H5fzc');
  assert.equal(parseLink('https://evil.example.com/watch?v=Zq1Jg0H5fzc'), null);
  assert.equal(parseLink('https://www.youtube.com/playlist?list=PL1234567890abc').listId, 'PL1234567890abc');
});
