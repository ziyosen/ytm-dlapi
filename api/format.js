'use strict';
/* Pemilihan format audio pola limusic/Metrolist (pola saja):
   jangan ambil bitrate tertinggi membabi buta. Target ringan yang
   cukup jernih (<=160 kbps, hemat <=96 kbps) supaya buffer cepat
   dan tidak macet di jaringan HP. Safari tidak bisa opus/webm,
   jadi m4a diprioritaskan bila diminta. */
function pilihFormatAudio(formats, opts) {
    const o = opts || {};
    const target = o.hemat ? 96000 : 160000;
    const audio = (formats || []).filter(function (f) {
        return f && f.url && /^audio\//.test(f.mimeType || '');
    });
    if (!audio.length) return null;
    function skor(f) {
        const mime = f.mimeType || '';
        const cocok = o.m4a ? /audio\/mp4/.test(mime) : /audio\/webm/.test(mime);
        const br = f.bitrate || f.averageBitrate || 0;
        const jarak = br <= target ? (target - br) : (br - target) * 4;
        return (cocok ? 0 : 10000000) + jarak;
    }
    return audio.slice().sort(function (a, b) { return skor(a) - skor(b); })[0];
}
module.exports = { pilihFormatAudio };
