/* ============================================================================
   api/ytdlp.js  —  Pembungkus yt-dlp
   ----------------------------------------------------------------------------
   Sejak YouTube beralih ke SABR, library Node (ytdl-core / youtubei.js) tidak
   bisa lagi mengambil URL audio. yt-dlp masih bisa dan rutin diperbarui.

   Modul ini:
     1. Menyiapkan binary yt-dlp (PATH -> /tmp -> bawaan repo -> unduh).
     2. Mengambil metadata + URL audio sebuah video (dengan cache).
   ========================================================================== */
const fs = require('fs');
const os = require('os');
const path = require('path');
const { spawn, spawnSync } = require('child_process');

const URL_BIN = 'https://github.com/yt-dlp/yt-dlp/releases/latest/download/yt-dlp_linux';

/*
  Dukungan cookie OPSIONAL (akun khusus, BUKAN akun utama):
  hanya dari env/secret Railway YTDLP_COOKIES (isi cookies.txt) atau
  YTDLP_COOKIES_FILE (path secret file). Tidak pernah dari chat/repo/log.
  Cookie hanya dipakai sebagai percobaan terakhir bila resolve TANPA
  cookie kena bot-check; tanpa cookie pun jalur utama tetap jalan
  (PO token bgutil). Akun cookie tetap berisiko dibatasi YouTube.
*/
const COOKIES_ENV = process.env.YTDLP_COOKIES || '';
const COOKIES_FILE_ENV = process.env.YTDLP_COOKIES_FILE || '';
const PROXY_ENV = process.env.YTDLP_PROXY || '';

let cookiesFileCache = null;
function cookiesFile() {
    if (cookiesFileCache) return cookiesFileCache;
    if (COOKIES_FILE_ENV && fs.existsSync(COOKIES_FILE_ENV)) {
        cookiesFileCache = COOKIES_FILE_ENV;
        return cookiesFileCache;
    }
    if (COOKIES_ENV.trim()) {
        const tujuan = path.join(os.tmpdir(), 'yt-dlp-cookies.txt');
        let isi = COOKIES_ENV.replace(/\\n/g, '\n').trim();
        // Dukung 2 format: cookies.txt Netscape, ATAU header "k=v; k2=v2" dari
        // "Copy as cookies" browser — konversi otomatis ke Netscape.
        if (!isi.startsWith('# ') && isi.includes('=') && !isi.includes('\t')) {
            const baris = isi.split(';').map(function (pasang) {
                const i = pasang.indexOf('=');
                if (i < 1) return null;
                const nama = pasang.slice(0, i).trim();
                const nilai = pasang.slice(i + 1).trim();
                // domain  includeSubdomain  path  secure  expiry  name  value
                return ['.youtube.com', 'TRUE', '/', 'TRUE', '0', nama, nilai].join('\t');
            }).filter(Boolean).join('\n');
            isi = '# Netscape HTTP Cookie File\n' + baris + '\n';
        }
        fs.writeFileSync(tujuan, isi, { mode: 0o600 });
        cookiesFileCache = tujuan;
        return cookiesFileCache;
    }
    return null;
}
const BAWAAN = path.join(__dirname, '..', 'bin', 'yt-dlp');
const TMP_BIN = path.join(os.tmpdir(), 'yt-dlp-bin');

/* Argumen dasar: tanpa cache, tanpa playlist, timeout wajar */
function argsDasar(pakaiCookie) {
    const a = [
        '--no-warnings',
        '--no-playlist',
        '--no-cache-dir',
        '--socket-timeout', '20',
        // Tanpa retry internal: satu jalur utama + satu fallback diatur
        // di infoLaguInti(). Retry berlapis hanya memperparah bot-check.
        '--retries', '0',
        '--extractor-retries', '0',
        // UA harus SAMA dengan yang dipakai api/stream.js saat streaming ke
        // googlevideo — kalau berbeda, googlevideo menjawab 403.
        '--user-agent', 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/149.0.0.0 Safari/537.36',
        // Soal "page needs to be reloaded": yt-dlp butuh JS runtime (deno/node)
        // untuk challenge/nsig YouTube sejak versi baru.
        '--js-runtimes', 'node'
    ];
    // Hanya untuk tes lokal di belakang proxy TLS perusahaan/VM.
    // JANGAN aktifkan di Railway/produksi.
    if (process.env.YTDLP_NO_CHECK_CERT === '1') a.push('--no-check-certificate');
    // Plugin PO token provider (bgutil) di container yang sama.
    if (process.env.YTDLP_PLUGIN_DIRS) a.push('--plugin-dirs', process.env.YTDLP_PLUGIN_DIRS);
    if (pakaiCookie) {
        const cf = cookiesFile();
        if (cf) { a.push('--cookies', cf); }
    }
    if (PROXY_ENV) { a.push('--proxy', PROXY_ENV); }
    return a;
}

/* ============================ 1) Binary yt-dlp =========================== */

function bisaDijalankan(bin) {
    try {
        const r = spawnSync(bin, ['--version'], { timeout: 30000, stdio: 'ignore' });
        return r.status === 0;
    } catch (e) {
        return false;
    }
}

async function unduhBinary(tujuan) {
    const resp = await fetch(URL_BIN, { redirect: 'follow' });
    if (!resp.ok) throw new Error('Gagal mengunduh yt-dlp: HTTP ' + resp.status);
    const buf = Buffer.from(await resp.arrayBuffer());
    fs.writeFileSync(tujuan, buf);
    try { fs.chmodSync(tujuan, 0o755); } catch (e) { /* diabaikan */ }
}

let siap = null;

function dapatkanBinary() {
    if (!siap) {
        siap = (async function () {
            // 1) sudah pernah disiapkan di /tmp
            //    GAGAL SAAT DIJALANKAN (mis. binary korup "PYI-189") ->
            //    hapus lalu lanjut unduh ulang, jangan kunci error selamanya.
            if (fs.existsSync(TMP_BIN)) {
                if (bisaDijalankan(TMP_BIN)) return TMP_BIN;
                try { fs.unlinkSync(TMP_BIN); } catch (e) { /* diabaikan */ }
            }

            // 2) sudah terpasang di sistem (saat dikembangkan lokal)
            if (bisaDijalankan('yt-dlp')) return 'yt-dlp';

            // 3) binary bawaan repo (hasil postinstall)
            if (fs.existsSync(BAWAAN)) {
                try {
                    fs.copyFileSync(BAWAAN, TMP_BIN);
                    fs.chmodSync(TMP_BIN, 0o755);
                    if (bisaDijalankan(TMP_BIN)) return TMP_BIN;
                } catch (e) { /* lanjut ke unduhan */ }
            }

            // 4) unduh saat dijalankan (sekali per instance)
            await unduhBinary(TMP_BIN);
            if (!bisaDijalankan(TMP_BIN)) throw new Error('yt-dlp tidak bisa dijalankan');
            return TMP_BIN;
        })().catch(function (err) {
            siap = null; // supaya bisa dicoba lagi di request berikutnya
            throw err;
        });
    }
    return siap;
}

/* ========================= 2) Menjalankan yt-dlp ========================= */

async function jalankan(args, timeoutMs) {
    const bin = await dapatkanBinary();

    return new Promise(function (resolve, reject) {
        const proc = spawn(bin, args, { stdio: ['ignore', 'pipe', 'pipe'] });
        let out = '';
        let err = '';

        const timer = setTimeout(function () {
            try { proc.kill('SIGKILL'); } catch (e) { /* diabaikan */ }
            reject(new Error('yt-dlp melebihi batas waktu'));
        }, timeoutMs || 55000);

        proc.stdout.on('data', function (d) { out += d; });
        proc.stderr.on('data', function (d) { err += d; });

        proc.on('error', function (e) {
            clearTimeout(timer);
            reject(e);
        });

        proc.on('close', function (code) {
            clearTimeout(timer);
            if (code === 0 && out.trim()) {
                resolve(out.trim());
                return;
            }
            const baris = err.trim().split('\n').filter(Boolean);
            reject(new Error((baris[baris.length - 1] || 'yt-dlp gagal').slice(0, 200)));
        });
    });
}

/* ===================== 3) Info + URL audio (dengan cache) ================ */

const cache = new Map();
const TTL = 45 * 60 * 1000;   // URL YouTube berlaku ±6 jam, kita pakai 45 menit
const MAKS_CACHE = 80;

/* ===== INFLIGHT DEDUPE (pola AnnieXMusic: deduplicate_download) =====
   Cek gudang dulu: kalau resolve lagu yang sama sedang berjalan (mis.
   2 tab / prefetch + klik serentak), hasilnya dipakai bersama — yt-dlp
   hanya benar-benar dijalankan SATU kali. Melindungi rate-limit
   bot-check yang kemarin bikin skip massal. */
const inflight = new Map();

/* ===== SATU RESOLVE PADA SATU WAKTU (pola bot musik Telegram) =====
   Semaphore global maks 1 proses yt-dlp. Klik cepat / prefetch /
   beberapa tab tidak lagi menembak YouTube bersamaan — pekerjaan
   berikutnya antre sebentar, bukan balapan. */
/* Konkurensi terbatas (bukan 1 global): default 2 resolve bersamaan,
   antrean maks 24. Di atas itu balas QUEUE_FULL (429) supaya server
   tidak menumpuk proses yt-dlp saat ramai. Atur via RESOLVE_CONCURRENCY. */
const MAKS_SLOT = Math.max(1, Math.min(8, parseInt(process.env.RESOLVE_CONCURRENCY || '2', 10) || 2));
const MAKS_ANTRE = 24;
let slotDipakai = 0;
const antreSlot = [];
function denganSlot(fn) {
    return new Promise(function (resolve, reject) {
        const jalan = function () {
            slotDipakai++;
            Promise.resolve().then(fn).then(
                function (v) { slotDipakai--; const n = antreSlot.shift(); if (n) n(); resolve(v); },
                function (e) { slotDipakai--; const n = antreSlot.shift(); if (n) n(); reject(e); }
            );
        };
        if (slotDipakai < MAKS_SLOT) jalan();
        else if (antreSlot.length < MAKS_ANTRE) antreSlot.push(jalan);
        else {
            const e = new Error('Server sedang sibuk memproses lagu. Coba lagi sebentar.');
            e.code = 'QUEUE_FULL'; e.retryAfterSec = 10;
            reject(e);
        }
    });
}

/* ===== COOLDOWN BOT-CHECK (circuit breaker) =====
   Sekali YouTube menjawab bot-check/429, resolve BERHENTI total
   selama cooldown. Tanpa ini, frontend+server retry beruntun dan
   hukuman IP makin lama (penyebab skip massal dulu). Lagu yang URL-nya
   sudah ada di cache tetap bisa diputar selama cooldown. */
const COOLDOWN_MS = 90 * 1000;
let cooldownSampai = 0;

function iniBotCheck(pesan) {
    return /Sign in to confirm|not a bot|HTTP Error 429|Too Many Requests|page needs to be reloaded/i.test(String(pesan || ''));
}

function errorCooldown() {
    const sisa = Math.max(1, Math.ceil((cooldownSampai - Date.now()) / 1000));
    const e = new Error('YouTube sedang membatasi akses server (bot-check). Coba lagi dalam ' + sisa + ' detik.');
    e.code = 'BOT_CHECK_COOLDOWN';
    e.retryAfterSec = sisa;
    return e;
}

function resolveSekali(videoId, paksa, client) {
    const kunci = videoId + '|' + (client || '') + '|' + (paksa ? '1' : '0');
    const ada = inflight.get(kunci);
    if (ada) return ada;
    const p = denganSlot(function () { return infoLaguInti(videoId, paksa, client); });
    inflight.set(kunci, p);
    /* Bersihkan setelah selesai (sukses maupun gagal) — tidak menelan
       error, hanya melepaskan slot supaya request berikutnya bebas. */
    p.then(function () { inflight.delete(kunci); }, function () { inflight.delete(kunci); });
    return p;
}

/**
 * Ambil metadata + URL audio langsung sebuah video.
 * @param {string} videoId
 * @param {boolean} [paksa]  true = abaikan cache (dipakai kalau URL kedaluwarsa)
 * @param {string}  [client] paksa player client yt-dlp, mis. 'android_vr'.
 *                           Dipakai kalau IP server diblokir YouTube
 *                           ("Sign in to confirm you're not a bot").
 */
async function infoLaguInti(videoId, paksa, client) {
    const now = Date.now();
    const kunci = videoId + '|' + (client || '');

    if (!paksa) {
        const c = cache.get(kunci);
        if (c && now - c.at < TTL) return c.data;
    }

    /* Cooldown aktif? Gagal cepat dengan pesan jelas, JANGAN tembak
       YouTube lagi. (Cache hit sudah kembali di atas sebelum titik ini.) */
    if (Date.now() < cooldownSampai) throw errorCooldown();

    /* SATU JALUR UTAMA + SATU FALLBACK, tanpa retry berlapis.
       Utama = client web (web_safari,mweb) + PO token bgutil dengan
       fetch_pot=always: tanpa itu token tidak diminta untuk request
       player dan IP datacenter langsung kena bot-check (terbukti di
       Railway 27 Des 2026, client default+tv dua-duanya 429).
       Fallback = android_vr (tidak butuh PO token).
       Bisa diatur via YTDLP_PLAYER_CLIENTS / YTDLP_FALLBACK_CLIENT
       untuk tes terukur tanpa ubah kode. Tanpa cookie akun siapa pun. */
    const clientUtama = process.env.YTDLP_PLAYER_CLIENTS || 'mweb,web_music';
    const clientFallback = process.env.YTDLP_FALLBACK_CLIENT || 'android_vr';
    async function cobaResolve(clientCoba, pakaiCookie) {
        const tambahan = clientCoba
            ? ['--extractor-args', 'youtube:player_client=' + clientCoba + ';fetch_pot=always']
            : [];
        return jalankan(
            ['-J', '-f', process.env.YTDLP_FORMAT || 'bestaudio[ext=webm][protocol=https]/bestaudio[protocol=https]/best[protocol=https]'].concat(argsDasar(pakaiCookie), tambahan, [
                'https://www.youtube.com/watch?v=' + videoId
            ])
        );
    }

    let out = null;
    try {
        out = await cobaResolve(client || clientUtama, false);
    } catch (e1) {
        if (client) {
            if (iniBotCheck(e1 && e1.message)) { cooldownSampai = Date.now() + COOLDOWN_MS; throw errorCooldown(); }
            throw e1;
        }
        // Bot-check tanpa cookie + cookie opsional tersedia: satu kali
        // coba client utama DENGAN cookie sebelum fallback/cooldown.
        if (iniBotCheck(e1 && e1.message) && cookiesFile()) {
            try { out = await cobaResolve(clientUtama, true); } catch (eC) { /* lanjut fallback */ }
        }
        if (!out) try {
            out = await cobaResolve(clientFallback, false);
        } catch (e2) {
            if (iniBotCheck(e1 && e1.message) || iniBotCheck(e2 && e2.message)) {
                cooldownSampai = Date.now() + COOLDOWN_MS;
                throw errorCooldown();
            }
            throw e2;
        }
    }
    if (!out) throw new Error('Resolve gagal');

    let d;
    try {
        d = JSON.parse(out);
    } catch (e) {
        throw new Error('Jawaban yt-dlp tidak bisa dibaca');
    }

    const data = {
        videoId: d.id || videoId,
        title: d.title || '',
        artist: d.artist || d.uploader || d.channel || '',
        cover: d.thumbnail || '',
        duration: d.duration || 0,
        size: d.filesize || d.filesize_approx || 0,
        ext: d.ext || '',
        acodec: d.acodec || '',
        url: d.url || '',
        // Header persis yang dipakai yt-dlp (UA client web_safari/mweb).
        // Fetch googlevideo dengan UA lain = 403 (terbukti 27 Des 2026).
        headers: d.http_headers || {}
    };

    if (!data.url) throw new Error('URL audio tidak ditemukan untuk video ini');

    cache.set(kunci, { at: now, data });
    if (cache.size > MAKS_CACHE) cache.delete(cache.keys().next().value);

    return data;
}

/** Hapus satu video dari cache (dipakai saat URL kedaluwarsa) */
function lupakan(videoId, client) {
    cache.delete(videoId + '|' + (client || ''));
}

/* Nama lama dipertahankan untuk kompatibilitas pemanggil lama.
   TIDAK ada balapan lagi: infoLagu() sendiri sudah satu jalur utama
   (default) + satu fallback ('tv'), bergantian lewat semaphore. */
function infoLaguBalap(videoId, paksa) {
    return infoLagu(videoId, paksa, '');
}

/* Sisa cooldown bot-check dalam detik (0 = tidak cooldown) */
function sisaCooldown() {
    return Math.max(0, Math.ceil((cooldownSampai - Date.now()) / 1000));
}

/* API publik: cek cache -> inflight dedupe -> resolve baru. */
function infoLagu(videoId, paksa, client) {
    if (!client) {
        const c = cache.get(videoId + '|');
        if (c && Date.now() - c.at < TTL && !paksa) {
            cache.delete(videoId + '|'); cache.set(videoId + '|', c); // LRU
            return Promise.resolve(c.data);
        }
        return resolveSekali(videoId, paksa, '');
    }
    return resolveSekali(videoId, paksa, client);
}

/* Unduh file audio utuh untuk cache (yt-dlp sendiri yang mengunduh:
   fetch manual ke googlevideo kena 403/throttle, terbukti 27 Des 2026).
   Hormat slot konkurensi + cooldown yang sama, cookie hanya bila
   bot-check tanpa cookie. Mengembalikan path file hasil unduhan. */
async function unduhAudio(videoId, dirTujuan) {
    return denganSlot(async function () {
        if (Date.now() < cooldownSampai) throw errorCooldown();
        const clientUtama = process.env.YTDLP_PLAYER_CLIENTS || 'mweb,web_music';
        const clientFallback = process.env.YTDLP_FALLBACK_CLIENT || 'android_vr';
        async function coba(clientCoba, pakaiCookie) {
            const out = await jalankan([
                '-f', process.env.YTDLP_FORMAT || 'bestaudio[ext=webm][protocol=https]/bestaudio[protocol=https]/best[protocol=https]',
                '--no-playlist', '--print', 'after_move:filepath',
                '-o', dirTujuan + '/' + videoId + '.%(ext)s'
            ].concat(argsDasar(pakaiCookie), [
                '--extractor-args', 'youtube:player_client=' + clientCoba + ';fetch_pot=always',
                'https://www.youtube.com/watch?v=' + videoId
            ]), 240000);
            return out.split('\n').filter(Boolean).pop();
        }
        try { return await coba(clientUtama, false); } catch (e1) {
            if (iniBotCheck(e1 && e1.message) && cookiesFile()) {
                try { return await coba(clientUtama, true); } catch (eC) { /* lanjut */ }
            }
            try { return await coba(clientFallback, false); } catch (e2) {
                if (iniBotCheck(e1 && e1.message) || iniBotCheck(e2 && e2.message)) {
                    cooldownSampai = Date.now() + COOLDOWN_MS;
                    throw errorCooldown();
                }
                throw e2;
            }
        }
    });
}
function cookieSiap() { try { return !!cookiesFile(); } catch (e) { return false; } }
module.exports = { infoLagu: infoLagu, lupakan: lupakan, dapatkanBinary: dapatkanBinary, infoLaguBalap: infoLaguBalap, sisaCooldown: sisaCooldown, cookieSiap: cookieSiap, unduhAudio: unduhAudio };
