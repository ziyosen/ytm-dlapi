const test = require('node:test');
const assert = require('node:assert');
const { pilihFormatAudio } = require('../api/format.js');
const F = [
  { url: 'a', mimeType: 'audio/webm; codecs="opus"', bitrate: 256000 },
  { url: 'b', mimeType: 'audio/webm; codecs="opus"', bitrate: 160000 },
  { url: 'c', mimeType: 'audio/mp4; codecs="mp4a.40.2"', bitrate: 128000 },
  { url: 'd', mimeType: 'audio/webm; codecs="opus"', bitrate: 64000 },
  { url: 'v', mimeType: 'video/mp4', bitrate: 100000 }
];
test('format ringan: opus <=160k, bukan tertinggi', () => {
  assert.equal(pilihFormatAudio(F, {}).url, 'b');
});
test('format hemat: mendekati 96k', () => {
  assert.equal(pilihFormatAudio(F, { hemat: true }).url, 'd');
});
test('format safari: m4a', () => {
  assert.equal(pilihFormatAudio(F, { m4a: true }).url, 'c');
});
test('format kosong null', () => {
  assert.equal(pilihFormatAudio([], {}), null);
});
