'use strict';
/* Cache file audio ephemeral (disk container Railway, hilang saat redeploy).
   Lagu yang berhasil diputar/di-prepare diisi ke cache di latar belakang;
   putar ulang dilayani dari file lokal tanpa resolve YouTube lagi, jadi
   bot-check/cooldown tidak menghalangi lagu yang sudah pernah bunyi.
   Batas: total + per-lagu + TTL, eviksi LRU. Tanpa cookie siapa pun. */
const fs = require('fs');
const os = require('os');
const path = require('path');
const { Readable } = require('stream');

function angkaEnv(nama, bawaan) {
    const n = parseInt(process.env[nama] || '', 10);
    return Number.isFinite(n) && n >= 0 ? n : bawaan;
}
const DIR = process.env.AUDIO_CACHE_DIR || path.join(os.tmpdir(), 'zeinth-audio-cache');
const MAKS_TOTAL = angkaEnv('AUDIO_CACHE_MAX_MB', 512) * 1024 * 1024;
const MAKS_PER_LAGU = angkaEnv('AUDIO_CACHE_SONG_MAX_MB', 25) * 1024 * 1024;
const TTL_MS = angkaEnv('AUDIO_CACHE_TTL_HOURS', 72) * 3600 * 1000; // 3 hari, LRU 512MB tetap membatasi
const ID_VALID = /^[A-Za-z0-9_-]{11}$/;
const EXT_VALID = /^[a-z0-9]{2,5}$/;

const indeks = new Map(); // videoId -> {file,size,ext,at} urutan = LRU
let totalByte = 0;
let siapDir = false;

function pastikanDir() {
    if (siapDir) return true;
    try { fs.mkdirSync(DIR, { recursive: true }); siapDir = true; } catch (e) { return false; }
    // Muat sisa file dari proses sebelumnya (container sama).
    try {
        for (const nama of fs.readdirSync(DIR)) {
            const m = /^([A-Za-z0-9_-]{11})\.([a-z0-9]{2,5})$/.exec(nama);
            if (!m) continue;
            const file = path.join(DIR, nama);
            try {
                const st = fs.statSync(file);
                if (!st.isFile() || st.size === 0 || st.size > MAKS_PER_LAGU) { fs.unlinkSync(file); continue; }
                indeks.set(m[1], { file, size: st.size, ext: m[2], at: st.mtimeMs });
                totalByte += st.size;
            } catch (e) { /* abaikan */ }
        }
        // Urutkan LRU dari mtime terlama, lalu eviksi bila lewat batas.
        const urut = [...indeks.entries()].sort((a, b) => a[1].at - b[1].at);
        indeks.clear(); for (const [k, v] of urut) indeks.set(k, v);
        eviksi();
    } catch (e) { /* cache opsional, jangan jatuhkan server */ }
    return true;
}

function hapusEntri(videoId) {
    const e = indeks.get(videoId);
    if (!e) return;
    indeks.delete(videoId);
    totalByte -= e.size;
    try { fs.unlinkSync(e.file); } catch (err) { /* abaikan */ }
}

function eviksi() {
    const now = Date.now();
    for (const [id, e] of [...indeks]) if (now - e.at > TTL_MS) hapusEntri(id);
    while (totalByte > MAKS_TOTAL && indeks.size > 1) {
        hapusEntri(indeks.keys().next().value); // paling lama tidak dipakai
    }
}

/* Ambil entri cache yang masih segar; sentuh LRU. null bila tidak ada. */
function ambil(videoId) {
    if (!ID_VALID.test(videoId) || !pastikanDir()) return null;
    const e = indeks.get(videoId);
    if (!e) return null;
    if (Date.now() - e.at > TTL_MS) { hapusEntri(videoId); return null; }
    try {
        const st = fs.statSync(e.file);
        if (!st.isFile() || st.size !== e.size) { hapusEntri(videoId); return null; }
    } catch (err) { hapusEntri(videoId); return null; }
    indeks.delete(videoId); indeks.set(videoId, e); // jadi paling baru
    /* TTL geser: lagu populer yang terus diputar tidak kedaluwarsa
       di tengah jalan (cache jangan sampai dingin). */
    e.at = Date.now();
    return e;
}

/* Isi cache dari info hasil resolve yang SUDAH terbukti bisa diputar.
   Satu pengisian pada satu waktu (antrean), dedupe per lagu. */
const antreIsi = [];
const sedangIsi = new Set();
let mengisi = false;

function jadwalkanIsi(info) {
    if (!info || !ID_VALID.test(info.videoId || '') || !info.url) return;
    if (ambil(info.videoId) || sedangIsi.has(info.videoId)) return;
    if (info.size && info.size > MAKS_PER_LAGU) return;
    sedangIsi.add(info.videoId);
    antreIsi.push(info);
    prosesAntreIsi();
}

async function prosesAntreIsi() {
    if (mengisi) return;
    mengisi = true;
    while (antreIsi.length) {
        const info = antreIsi.shift();
        // Jeda dulu: fetch isi paralel dengan stream yang sedang diputar
        // kena 403 googlevideo (terbukti di log Railway 27 Des 2026).
        await new Promise((r) => setTimeout(r, angkaEnv('AUDIO_CACHE_FILL_DELAY_MS', 0)));
        try { await isiSatu(info); } catch (e) {
            console.warn('cache audio gagal isi', info.videoId, String(e && e.message || e).slice(0, 120));
            await new Promise((r) => setTimeout(r, 20000));
            try { await isiSatu(info); } catch (e2) {
                console.warn('cache audio gagal isi ulang', info.videoId, String(e2 && e2.message || e2).slice(0, 120));
            }
        }
        sedangIsi.delete(info.videoId);
    }
    mengisi = false;
}

async function isiSatu(info) {
    if (!pastikanDir() || ambil(info.videoId)) return;
    const ext = EXT_VALID.test(info.ext || '') ? info.ext : 'webm';
    const tujuan = path.join(DIR, info.videoId + '.' + ext);
    const sementara = tujuan + '.part';
    try { fs.unlinkSync(sementara); } catch (e) { /* abaikan */ }
    /* Unduh per potongan Range 1 MB dengan header PERSIS jalur stream
       (termasuk User-Agent cadangan yang sama). GET penuh di-throttle
       dan fetch tanpa UA kena 403 googlevideo (terbukti 27 Des 2026). */
    const POTONG = 1024 * 1024;
    let total = info.size || 0;
    let tertulis = 0;
    const out = fs.createWriteStream(sementara);
    try {
        while (!total || tertulis < total) {
            const akhir = total ? Math.min(tertulis + POTONG, total) - 1 : tertulis + POTONG - 1;
            const h = Object.assign({}, info.headers || {});
            if (!h['User-Agent'] && !h['user-agent']) {
                h['User-Agent'] = 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/149.0.0.0 Safari/537.36';
            }
            h.Range = 'bytes=' + tertulis + '-' + akhir;
            const resp = await fetch(info.url, { headers: h, signal: AbortSignal.timeout(30000) });
            if (!resp.ok && resp.status !== 206) throw new Error('upstream ' + resp.status + ' headers=' + Object.keys(h).join(','));
            const cr = resp.headers.get('content-range') || '';
            const m = /\/(\d+)$/.exec(cr.trim());
            if (m) total = parseInt(m[1], 10);
            if (!resp.body) throw new Error('body kosong');
            let potong = 0;
            for await (const d of Readable.fromWeb(resp.body)) {
                potong += d.length;
                tertulis += d.length;
                if (tertulis > MAKS_PER_LAGU) throw new Error('lewat batas per lagu');
                if (!out.write(d)) await new Promise((r) => out.once('drain', r));
            }
            if (!potong) break;
            if (resp.status === 200) break;
            if (!total) total = tertulis;
        }
    } catch (e) {
        out.destroy();
        try { fs.unlinkSync(sementara); } catch (err) { /* abaikan */ }
        throw e;
    }
    await new Promise((r) => out.end(r));
    if (!tertulis || (total && tertulis !== total)) {
        try { fs.unlinkSync(sementara); } catch (e) { /* abaikan */ }
        return;
    }
    fs.renameSync(sementara, tujuan);
    const lama = indeks.get(info.videoId);
    if (lama) totalByte -= lama.size;
    indeks.delete(info.videoId);
    indeks.set(info.videoId, { file: tujuan, size: tertulis, ext, at: Date.now() });
    totalByte += tertulis;
    eviksi();
}

/* Pastikan lagu ada di cache file: unduh utuh sekali via yt-dlp
   (pengunduh disuntik dari stream.js supaya tidak sirkular), dedupe
   per lagu. Hasil unduhan didaftarkan ke indeks LRU. */
const inflightPastikan = new Map();
function pathUnduh(videoId) {
    pastikanDir();
    return path.join(DIR, videoId + '.unduh');
}
function daftarkan(videoId, file, ext, size) {
    const lama = indeks.get(videoId);
    if (lama) totalByte -= lama.size;
    indeks.delete(videoId);
    indeks.set(videoId, { file, size, ext, at: Date.now() });
    totalByte += size;
    eviksi();
    return indeks.get(videoId);
}
function pastikan(videoId, pengunduh) {
    const ada = ambil(videoId);
    if (ada) return Promise.resolve(ada);
    const jalan = inflightPastikan.get(videoId);
    if (jalan) return jalan;
    const p = (async function () {
        const hasil = await pengunduh(videoId, pathUnduh(videoId));
        const ext = EXT_VALID.test(hasil.ext || '') ? hasil.ext : 'webm';
        const tujuan = path.join(DIR, videoId + '.' + ext);
        if (hasil.file !== tujuan) fs.renameSync(hasil.file, tujuan);
        return daftarkan(videoId, tujuan, ext, hasil.size);
    })();
    inflightPastikan.set(videoId, p);
    p.then(function () { inflightPastikan.delete(videoId); }, function () { inflightPastikan.delete(videoId); });
    return p;
}

/* Isi cache penuh di LATAR BELAKANG (perbaikan seek 27 Des 2026):
   response seek TIDAK PERNAH menunggu unduh utuh. Dedupe per lagu
   lewat pastikan(), kegagalan ditahan 5 menit per lagu, dan tidak
   mulai saat circuit breaker bot-check aktif (hormat cooldown). */
const gagalPastikan = new Map();
function jadwalkanPastikan(videoId, pengunduh) {
    if (!ID_VALID.test(videoId || '') || ambil(videoId)) return false;
    if (inflightPastikan.has(videoId)) return false;
    if (Date.now() < (gagalPastikan.get(videoId) || 0)) return false;
    try {
        const { sisaCooldown } = require('./ytdlp.js');
        if (sisaCooldown() > 0) return false;
    } catch (e) { /* cooldown tidak terbaca: pengunduh tetap menjaga */ }
    pastikan(videoId, pengunduh).then(function (entri) {
        gagalPastikan.delete(videoId);
        console.log('cache background ok', videoId, 'byte=' + entri.size);
    }, function (e) {
        gagalPastikan.set(videoId, Date.now() + 5 * 60 * 1000);
        console.warn('cache background gagal', videoId,
            String(e && e.message || e).slice(0, 140));
    });
    return true;
}

/* Prewarm bertahap: unduh utuh satu per satu dengan jeda, berhenti
   hormat cooldown bot-check. Dipakai untuk Pilihan cepat halaman depan. */
let prewarmJalan = false;
function prewarm(videoIds, jedaMs) {
    const ids = (videoIds || []).filter((id) => ID_VALID.test(id || '')).slice(0, 4);
    if (!ids.length || prewarmJalan) return;
    prewarmJalan = true;
    (async function () {
        const { infoLagu, sisaCooldown, penggunaBaruAktif } = require('./ytdlp.js');
        for (const id of ids) {
            if (ambil(id)) continue;
            if (sisaCooldown() > 0 || penggunaBaruAktif(60000)) break; // pengguna + cooldown didahulukan
            try {
                // Resolve URL saja; file terisi tee-cache saat diputar.
                // Unduh utuh terbukti memicu bot-check (27 Des 2026).
                await infoLagu(id, false, '', true);
            } catch (e) { break; } // bot-check/gagal: berhenti, bukan burst
            await new Promise((r) => setTimeout(r, jedaMs || 45000));
        }
        prewarmJalan = false;
    })().catch(function () { prewarmJalan = false; });
}

function statistik() {
    pastikanDir();
    return { lagu: indeks.size, byte: totalByte, maksByte: MAKS_TOTAL, maksPerLaguByte: MAKS_PER_LAGU, ttlJam: TTL_MS / 3600000, prewarmBerkalaMenit: 20 };
}

/* Tee-cache: byte yang mengalir ke pendengar ditulis ke file .part pada
   offset-nya; bila cakupan segmen utuh, file jadi cache. Tanpa fetch
   upstream tambahan (fetch isi terpisah kena 403 googlevideo). */
const cakupan = new Map(); // videoId -> {total, ext, segmen:[[a,b]], file}
function catatSegmen(videoId, total, ext, mulai, akhir) {
    if (!ID_VALID.test(videoId) || !total || total > MAKS_PER_LAGU) return null;
    if (!pastikanDir() || ambil(videoId)) return null;
    let c = cakupan.get(videoId);
    if (!c || c.total !== total) {
        c = { total, ext: EXT_VALID.test(ext || '') ? ext : 'webm', segmen: [],
              file: path.join(DIR, videoId + '.part') };
        cakupan.set(videoId, c);
    }
    // File harus ada sebelum dibuka 'r+' di stream.js; buat sparse
    // sebesar total supaya tulis per offset tidak gagal diam-diam.
    try {
        if (!fs.existsSync(c.file)) {
            const fd = fs.openSync(c.file, 'w');
            fs.ftruncateSync(fd, total);
            fs.closeSync(fd);
        }
    } catch (e) { return null; }
    return {
        file: c.file,
        selesai: function () {
            c.segmen.push([mulai, akhir]);
            c.segmen.sort((a, b) => a[0] - b[0]);
            let sampai = -1;
            for (const [a, b] of c.segmen) {
                if (a > sampai + 1) break;
                sampai = Math.max(sampai, b);
            }
            if (sampai >= c.total - 1) {
                const tujuan = path.join(DIR, videoId + '.' + c.ext);
                try {
                    const st = fs.statSync(c.file);
                    if (st.size !== c.total) return;
                    fs.renameSync(c.file, tujuan);
                    const lama = indeks.get(videoId);
                    if (lama) totalByte -= lama.size;
                    indeks.delete(videoId);
                    indeks.set(videoId, { file: tujuan, size: c.total, ext: c.ext, at: Date.now() });
                    totalByte += c.total;
                    cakupan.delete(videoId);
                    eviksi();
                } catch (e) { /* abaikan */ }
            }
        }
    };
}
module.exports = { ambil, jadwalkanIsi, prewarm, statistik, catatSegmen, pastikan, jadwalkanPastikan, pathUnduh, daftarkan, _indeks: indeks };
