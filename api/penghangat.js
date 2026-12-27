'use strict';
/* Penghangat cache berkala (permintaan Bos: "cache jangan sampai dingin").
   Tiap 20 menit: ambil lagu Pilihan cepat populer, refresh resolve
   sebelum kedaluwarsa lewat audiocache.prewarm (maks 4 lagu, jeda
   45 detik, berhenti hormat cooldown bot-check). Tidak burst, tidak
   unduh utuh, hemat Railway: 1 search ringan + maks 4 resolve/20 mnt.
   File audio terisi tee-cache saat lagu benar-benar diputar; TTL
   file 72 jam + TTL geser menjaga lagu populer tetap hangat.
   Matikan dengan CACHE_WARMER=0. */
const audioCache = require('./audiocache.js');

let jalan = false;
async function hangatkanSekali() {
    if (jalan) return;
    jalan = true;
    try {
        const { sisaCooldown } = require('./ytdlp.js');
        if (sisaCooldown() > 0) return; // jangan tembak saat cooldown
        const M = require('ytmusic-api');
        const YTMusic = M.default || M;
        const ytmusic = new YTMusic();
        await ytmusic.initialize();
        const list = await ytmusic.searchSongs('lagu indonesia populer');
        const ids = (list || []).slice(0, 4).map((s) => s.videoId).filter(Boolean);
        if (ids.length) audioCache.prewarm(ids, 45000);
    } catch (e) {
        console.warn('penghangat cache gagal', String(e && e.message || e).slice(0, 120));
    } finally {
        jalan = false;
    }
}

function mulaiPenghangat() {
    if (process.env.CACHE_WARMER === '0') return null;
    const awal = setTimeout(hangatkanSekali, 10 * 60 * 1000);
    const berkala = setInterval(hangatkanSekali, 20 * 60 * 1000);
    if (awal.unref) awal.unref();
    if (berkala.unref) berkala.unref();
    return berkala;
}

module.exports = { mulaiPenghangat, hangatkanSekali };
