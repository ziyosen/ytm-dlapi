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
            // Bukti PO token benar-benar dibuat (tanpa mencatat tokennya).
            if (/Generating a .* PO Token/.test(err)) console.log('bgutil PO token dibuat');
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
const MAKS_SLOT = Math.max(1, Math.min(8, parseInt(process.env.RESOLVE_CONCURRENCY || '1', 10) || 1));
const MAKS_ANTRE = 24;
let slotDipakai = 0;
let aktivitasPenggunaTerakhir = 0;
const antreSlot = [];
function denganSlot(fn, prioritas) {
    if (prioritas !== 'rendah') aktivitasPenggunaTerakhir = Date.now();
    return new Promise(function (resolve, reject) {
        const jalan = function () {
            slotDipakai++;
            Promise.resolve().then(fn).then(
                function (v) { slotDipakai--; const n = antreSlot.shift(); if (n) n.jalan(); resolve(v); },
                function (e) { slotDipakai--; const n = antreSlot.shift(); if (n) n.jalan(); reject(e); }
            );
        };
        if (slotDipakai < MAKS_SLOT) jalan();
        else if (antreSlot.length < MAKS_ANTRE) {
            const item = { jalan, prioritas: prioritas === 'rendah' ? 0 : 1 };
            const idx = antreSlot.findIndex(x => x.prioritas < item.prioritas);
            if (idx === -1) antreSlot.push(item); else antreSlot.splice(idx, 0, item);
        }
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
/* Circuit breaker sabar bertingkat: bot-check berulang dalam 30 menit
   menaikkan cooldown 90d -> 5m -> 15m -> 30m. Sukses me-reset level.
   Retry cepat hanya membakar IP yang sedang diblokir. */
const COOLDOWN_TINGKAT_MS = [90, 300, 900, 1800].map(function (d) { return d * 1000; });
let cooldownSampai = 0;
let cooldownLevel = 0;
let botCheckTerakhir = 0;
function picuCooldown() {
    const kini = Date.now();
    cooldownLevel = (kini - botCheckTerakhir < 30 * 60 * 1000)
        ? Math.min(cooldownLevel + 1, COOLDOWN_TINGKAT_MS.length - 1) : 0;
    botCheckTerakhir = kini;
    cooldownSampai = kini + COOLDOWN_TINGKAT_MS[cooldownLevel];
    console.warn('circuit breaker bot-check level=' + cooldownLevel +
        ' cooldownDetik=' + Math.round(COOLDOWN_TINGKAT_MS[cooldownLevel] / 1000));
}
function resetCooldown() { cooldownLevel = 0; botCheckTerakhir = 0; }
function sabrSiap() {
    return process.env.SABR_PLUGIN === '1' && fs.existsSync('/usr/local/bin/deno');
}

/* PO token provider bgutil 2.0.2: plugin yt-dlp + server lokal.
   Dicek dari filesystem saja; token terbukti dibuat dari log resolve. */
function bgutilSiap() {
    const pluginDirs = (process.env.YTDLP_PLUGIN_DIRS || '').split(path.delimiter).filter(Boolean);
    const pluginAda = pluginDirs.some(function (dir) {
        try { return fs.readdirSync(dir).some(n => n.includes('bgutil')); }
        catch (e) { return false; }
    });
    const serverAda = [
        '/opt/bgutil/build/main.js',                 // Railway
        '/opt/zeinth/bgutil/server/build/main.js'    // Altare
    ].some(p => fs.existsSync(p));
    return pluginAda && serverAda;
}

/* Solver tantangan JS YouTube (yt-dlp-ejs): paket Python di venv yang
   sama dengan yt-dlp, dijalankan runtime Node (--js-runtimes node).
   Dicek dari filesystem saja, tanpa resolve lagu. */
let ejsCache = null;
function ejsSiap() {
    if (ejsCache !== null) return ejsCache;
    const kandidat = [
        process.env.YTDLP_VENV || '',
        '/opt/ytvenv',        // Railway
        '/opt/zeinth/venv'    // Altare
    ].filter(Boolean);
    ejsCache = kandidat.some(function (venv) {
        try {
            const lib = path.join(venv, 'lib');
            return fs.readdirSync(lib).some(function (py) {
                return fs.existsSync(path.join(lib, py, 'site-packages', 'yt_dlp_ejs'));
            });
        } catch (e) { return false; }
    });
    return ejsCache;
}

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

function resolveSekali(videoId, paksa, client, prioritas) {
    const kunci = videoId + '|' + (client || '') + '|' + (paksa ? '1' : '0');
    const ada = inflight.get(kunci);
    if (ada) return ada;
    const p = denganSlot(function () { return infoLaguInti(videoId, paksa, client); }, prioritas);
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

    /* Set client WebPO saja (temuan GitHub 28 Des 2026): visionos/
       android_vr memakai jenis token berbeda, formatnya bisa menang
       dipilih lalu 403 saat audio diambil. web_safari juga jalur HLS.
       Urutan: web_safari,mweb,tv + PO token bgutil -> cookie. */
    const clientUtama = process.env.YTDLP_PLAYER_CLIENTS || 'web_safari,mweb,tv';
    const clientFallback = process.env.YTDLP_FALLBACK_CLIENT || '';
    async function cobaResolve(clientCoba, pakaiCookie) {
        const tambahan = clientCoba
            ? ['--extractor-args', 'youtube:player_client=' + clientCoba + ';fetch_pot=always']
            : [];
        return jalankan(
            ['-J', '-f', process.env.YTDLP_FORMAT || 'bestaudio[abr<=160][protocol=https]/bestaudio[protocol=https]/best[protocol=https]'].concat(argsDasar(pakaiCookie), tambahan, [
                'https://www.youtube.com/watch?v=' + videoId
            ])
        );
    }

    let out = null;
    /* Tanpa cookie dulu (terbukti menang 27 Des 2026 malam); cookie
       akun khusus hanya cadangan bila jalur PO token kena bot-check. */
    const urutanCookie = (!client && cookiesFile()) ? [false, true] : [false];
    let galatTerakhir = null;
    for (const pakaiCookie of urutanCookie) {
        try {
            out = await cobaResolve(client || clientUtama, pakaiCookie);
            console.log('resolve ok', videoId, 'client=' + (client || clientUtama), 'cookie=' + pakaiCookie);
            break;
        } catch (e) {
            galatTerakhir = e;
            console.warn('resolve gagal', videoId, 'client=' + (client || clientUtama),
                'cookie=' + pakaiCookie, String(e && e.message || e).slice(0, 140));
        }
    }
    if (!out && !client && clientFallback && clientFallback !== clientUtama) {
        try {
            out = await cobaResolve(clientFallback, false);
            console.log('resolve ok', videoId, 'client=' + clientFallback, 'cookie=false');
        } catch (e2) {
            galatTerakhir = e2;
            console.warn('resolve gagal', videoId, 'client=' + clientFallback,
                String(e2 && e2.message || e2).slice(0, 140));
        }
    }
    if (!out) {
        if (iniBotCheck(galatTerakhir && galatTerakhir.message)) {
            picuCooldown();
            throw errorCooldown();
        }
        throw galatTerakhir || new Error('Resolve gagal');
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

    resetCooldown();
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
function infoLagu(videoId, paksa, client, segarkanBilaTua) {
    if (!client) {
        const c = cache.get(videoId + '|');
        /* Penghangat berkala: resolve di-refresh SEBELUM kedaluwarsa
           (umur > 30 mnt dari TTL 45 mnt) supaya klik pengguna tidak
           menanggung resolve dingin. Gagal refresh -> cache lama tetap
           dipakai selama belum kedaluwarsa. */
        if (segarkanBilaTua && !c) return Promise.reject(Object.assign(new Error('Penghangat tidak resolve lagu dingin'), {code:'WARMER_SKIP'}));
        if (segarkanBilaTua && c && Date.now() - c.at > 30 * 60 * 1000 && sisaCooldown() === 0) {
            return resolveSekali(videoId, true, '', 'rendah').catch(function () { return c.data; });
        }
        if (c && Date.now() - c.at < TTL && !paksa) {
            cache.delete(videoId + '|'); cache.set(videoId + '|', c); // LRU
            return Promise.resolve(c.data);
        }
        return resolveSekali(videoId, paksa, '', segarkanBilaTua ? 'rendah' : 'pengguna');
    }
    return resolveSekali(videoId, paksa, client, 'pengguna');
}

function cookieSiap() { try { return !!cookiesFile(); } catch (e) { return false; } }

/* ===== UNDUH UTUH KE CACHE (jalur utama sejak 27 Des 2026 malam) =====
   Proxy segmen Range ke googlevideo terbukti rapuh: segmen pertama 206,
   segmen kedua 403, lalu fallback resolve memicu cooldown bot-check.
   yt-dlp sendiri yang mengunduh utuh sekali (chunk HTTP 1 MB, cookie
   akun khusus bila ada, PO token bgutil) ke file cache ephemeral;
   sesudah itu semua Range dilayani lokal, kebal 403/cooldown.
   Dedupe + semaphore + cooldown yang sama dengan resolve. */
const inflightUnduh = new Map();
function unduhAudio(videoId, basisPath, prioritas) {
    const ada = inflightUnduh.get(videoId);
    if (ada) return ada;
    const p = denganSlot(function () { return unduhAudioInti(videoId, basisPath); }, prioritas || 'rendah');
    inflightUnduh.set(videoId, p);
    p.then(function () { inflightUnduh.delete(videoId); }, function () { inflightUnduh.delete(videoId); });
    return p;
}

async function unduhAudioInti(videoId, basisPath) {
    if (Date.now() < cooldownSampai) throw errorCooldown();
    const clientUtama = process.env.YTDLP_PLAYER_CLIENTS || 'web_safari,mweb,tv';
    const formatUtama = process.env.YTDLP_FORMAT || 'bestaudio[abr<=160][protocol=https]/bestaudio[protocol=https]/best[protocol=https]';
    /* Set client WebPO saja (28 Des 2026): web_safari,mweb,tv +
       fetch_pot=always + bgutil. Tanpa cookie dulu; cookie cadangan
       terakhir (mengurangi risiko akun + delay dingin). Bot-check
       langsung berhenti (circuit breaker), varian berikutnya hanya
       untuk 403/format hilang. */
    const varian = [
        { pakaiCookie: false, client: clientUtama, format: formatUtama },
        { pakaiCookie: false, client: clientUtama, format: 'bestaudio[protocol*=m3u8]/best[protocol*=m3u8]' }
    ];
    /* SABR (yt-dlp-sabr-googlevideo, MIT): sesi playback web asli via
       YouTube.js+BgUtils+googlevideo di Deno tanpa network permission,
       PO token terikat video ID. Hanya fallback bila HTTPS 403/format
       hilang; tidak menolong bila player request kena bot-check. */
    if (sabrSiap()) {
        const vSabr = { pakaiCookie: false, sabr: true, client: 'web',
            format: 'bestaudio[protocol=sabr_googlevideo][abr<=160]/bestaudio[protocol=sabr_googlevideo]' };
        // SABR_PRIORITAS=1 hanya untuk uji A/B operator; default fallback.
        if (process.env.SABR_PRIORITAS === '1') varian.unshift(vSabr); else varian.push(vSabr);
    }
    if (cookiesFile()) {
        varian.push(
            { pakaiCookie: true, client: clientUtama, format: formatUtama },
            { pakaiCookie: true, client: clientUtama, format: 'bestaudio[protocol*=m3u8]/best[protocol*=m3u8]' }
        );
    }
    let galatTerakhir = null;
    for (const v of varian) {
        const pakaiCookie = v.pakaiCookie;
        // Bersihkan sisa percobaan sebelumnya (file utuh/.part).
        try {
            const dir = path.dirname(basisPath);
            const awalan = path.basename(basisPath) + '.';
            for (const nama of fs.readdirSync(dir)) {
                if (nama.startsWith(awalan)) { try { fs.unlinkSync(path.join(dir, nama)); } catch (e) {} }
            }
        } catch (e) { /* abaikan */ }
        try {
            const out = await jalankan([
                '-f', v.format,
                '--http-chunk-size', '1M',
                '--concurrent-fragments', '1',
                '--max-filesize', '25M',
                '--no-part',
                '-o', basisPath + '.%(ext)s',
                '--print', 'after_move:filepath'
            ].concat(argsDasar(pakaiCookie),
                v.sabr
                    ? ['--cache-dir', '/tmp/yt-dlp-cache', '--js-runtimes', 'deno:/usr/local/bin/deno',
                       '--extractor-args', 'youtube:player_client=web;sabr_attempts=2']
                    : (v.client ? ['--extractor-args', 'youtube:player_client=' + v.client + ';fetch_pot=always'] : []),
                ['https://www.youtube.com/watch?v=' + videoId]), 180000);
            const file = out.split('\n').filter(Boolean).pop();
            if (!file || !fs.existsSync(file)) throw new Error('File hasil unduh tidak ditemukan');
            const st = fs.statSync(file);
            if (!st.size) throw new Error('File hasil unduh kosong');
            resetCooldown();
            console.log('unduh audio ok', videoId, 'jalur=' + (v.sabr ? 'sabr' : 'https'), 'cookie=' + pakaiCookie, 'client=' + v.client);
            return { file: file, size: st.size, ext: path.extname(file).slice(1).toLowerCase() || 'webm' };
        } catch (e) {
            galatTerakhir = e;
            console.warn('unduh audio gagal', videoId, 'cookie=' + pakaiCookie,
                'client=' + v.client, String(e && e.message || e).slice(0, 160));
            // Hanya lanjut ke varian berikutnya bila kegagalan
            // memang soal akses (bot-check/403), bukan galat lain.
            if (iniBotCheck(e && e.message)) break; // circuit breaker: stop, jangan bakar IP
            if (!/HTTP Error 403|403 Forbidden|Requested format is not available|No video formats|sabr/i.test(String(e && e.message || ''))) break;
        }
    }
    if (iniBotCheck(galatTerakhir && galatTerakhir.message)) {
        picuCooldown();
        throw errorCooldown();
    }
    throw galatTerakhir || new Error('Unduh audio gagal');
}

module.exports = { infoLagu: infoLagu, lupakan: lupakan, dapatkanBinary: dapatkanBinary, infoLaguBalap: infoLaguBalap, sisaCooldown: sisaCooldown, cookieSiap: cookieSiap, unduhAudio: unduhAudio, sabrSiap: sabrSiap, ejsSiap: ejsSiap, bgutilSiap: bgutilSiap, cooldownLevel: function () { return cooldownLevel; }, penggunaBaruAktif: function (ms) { return Date.now() - aktivitasPenggunaTerakhir < (ms || 60000); } };
