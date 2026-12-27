'use strict';
/* Pola limusic/Metrolist (GPL-3.0; pola saja, kode ditulis sendiri):
   client VISIONOS InnerTube memberi URL audio langsung tanpa cipher
   dan tanpa PO token, dan URL-nya dilayani sampai habis. Client
   android_vr/mweb terbukti dicap googlevideo hanya 1 MiB pertama.
   Modul ini hanya resolve; proxy Range tetap di stream.js. */
const crypto = require('crypto');
const { pilihFormatAudio } = require('./format.js');
const UA = 'Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 ' +
    '(KHTML, like Gecko) Version/18.0 Safari/605.1.15';

/* Auth opsional dari secret YTDLP_COOKIES (cookies.txt Netscape atau
   header k=v): Cookie + Authorization SAPISIDHASH, pola InnerTube
   signed-in. Nilai cookie tidak pernah dilog/dikirim ke publik. */
function authCookie() {
    const mentah = (process.env.YTDLP_COOKIES || '').trim();
    if (!mentah) return null;
    const pasangan = new Map();
    if (mentah.includes('\t')) {
        for (const baris of mentah.replace(/\\n/g, '\n').split('\n')) {
            const kolom = baris.split('\t');
            if (kolom.length >= 7 && /youtube\.com$/.test(kolom[0].replace(/^\./, ''))) {
                pasangan.set(kolom[5], kolom[6]);
            }
        }
    } else {
        for (const bagian of mentah.split(';')) {
            const i = bagian.indexOf('=');
            if (i > 0) pasangan.set(bagian.slice(0, i).trim(), bagian.slice(i + 1).trim());
        }
    }
    const sapisid = pasangan.get('SAPISID') || pasangan.get('__Secure-3PAPISID');
    if (!sapisid || !pasangan.size) return null;
    const ts = Math.floor(Date.now() / 1000);
    const hash = crypto.createHash('sha1')
        .update(ts + ' ' + sapisid + ' https://www.youtube.com').digest('hex');
    return {
        cookie: [...pasangan.entries()].map(function (e) { return e[0] + '=' + e[1]; }).join('; '),
        authorization: 'SAPISIDHASH ' + ts + '_' + hash
    };
}

const cache = new Map();
const TTL = 45 * 60 * 1000;

let gagalSampai = 0;
async function infoVisionos(videoId, opts) {
    const kunciCache = videoId + '|' + ((opts && opts.m4a) ? 'm4a' : 'webm') + '|' + ((opts && opts.hemat) ? 'hemat' : 'normal');
    const c = cache.get(kunciCache);
    if (c && Date.now() - c.at < TTL) return c.data;
    // Negative cache: IP server sedang ditolak, jangan tembak berulang
    // tiap segmen (menambah delay + membakar IP).
    if (Date.now() < gagalSampai) throw new Error('InnerTube visionos sedang ditolak (negative cache)');
    const body = {
        context: {
            client: {
                clientName: 'VISIONOS',
                clientVersion: '0.1',
                osName: 'visionOS',
                osVersion: '1.3.21O771',
                deviceMake: 'Apple',
                deviceModel: 'RealityDevice14,1',
                hl: 'id',
                gl: 'ID'
            }
        },
        videoId: videoId,
        playbackContext: {
            contentPlaybackContext: { html5Preference: 'HTML5_PREF_WANTS' }
        },
        racyCheckOk: true,
        contentCheckOk: true
    };
    const auth = authCookie();
    const headers = {
        'Content-Type': 'application/json',
        'User-Agent': UA,
        'X-YouTube-Client-Name': '101',
        'X-YouTube-Client-Version': '0.1',
        'Origin': 'https://www.youtube.com',
        'X-Origin': 'https://www.youtube.com'
    };
    if (auth) {
        headers.Cookie = auth.cookie;
        headers.Authorization = auth.authorization;
    }
    const resp = await fetch('https://www.youtube.com/youtubei/v1/player?prettyPrint=false', {
        method: 'POST',
        headers: headers,
        body: JSON.stringify(body),
        signal: AbortSignal.timeout(20000)
    });
    if (!resp.ok) throw new Error('InnerTube visionos HTTP ' + resp.status);
    const d = await resp.json();
    const status = d && d.playabilityStatus && d.playabilityStatus.status;
    if (status !== 'OK') {
        gagalSampai = Date.now() + 10 * 60 * 1000;
        const alasan = (d && d.playabilityStatus && d.playabilityStatus.reason) || status || 'tidak diketahui';
        throw new Error('InnerTube visionos tidak bisa diputar: ' + String(alasan).slice(0, 120));
    }
    const f = pilihFormatAudio((d.streamingData || {}).adaptiveFormats || [], opts || {});
    if (!f) throw new Error('InnerTube visionos: format audio langsung tidak ada');
    const ext = /webm/.test(f.mimeType) ? 'webm' : (/mp4/.test(f.mimeType) ? 'm4a' : 'webm');
    const data = {
        videoId: videoId,
        title: (d.videoDetails || {}).title || '',
        artist: (d.videoDetails || {}).author || '',
        duration: parseInt((d.videoDetails || {}).lengthSeconds || '0', 10) || 0,
        size: parseInt(f.contentLength || '0', 10) || 0,
        ext: ext,
        url: f.url,
        headers: { 'User-Agent': UA }
    };
    cache.set(kunciCache, { at: Date.now(), data: data });
    if (cache.size > 80) cache.delete(cache.keys().next().value);
    return data;
}

function lupakanVisionos(videoId) { for (const k of [...cache.keys()]) if (k.startsWith(videoId + '|')) cache.delete(k); }

module.exports = { infoVisionos, lupakanVisionos };
