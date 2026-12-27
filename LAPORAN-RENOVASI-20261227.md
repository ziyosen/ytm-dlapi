# Laporan Renovasi ytm-dlapi — 27 Desember 2026

Status: **renovasi + tes lokal selesai. Belum deploy, belum push GitHub.**
Menunggu gas Bos untuk deploy Railway.

## UI diganti total (pola YouTube Music)
- Nama: **Zeinth Music**, tema hitam pekat, aksen merah.
- Desktop: sidebar Beranda/Jelajahi/Perpustakaan, search pill di tengah
  atas, chips filter, "Dengarkan lagi" (riwayat lokal), "Pilihan cepat"
  3 kolom, grid album dengan hover-play, player bar bawah penuh
  (seekline merah, shuffle/repeat, volume, label waktu).
- Mobile: bottom nav 3 menu, mini player melayang di atasnya, chips
  geser, daftar 1 kolom.
- Now Playing: cover besar + blur latar, seek, kontrol besar,
  antrean "Berikutnya" di kanan (desktop) / bawah (mobile).
- Tambahan: shuffle, repeat, volume, shortcut spasi/←/→, MediaSession,
  skeleton loading, empty state, riwayat putar (localStorage).
- Bukti screenshot: `shots/desktop.png`, `shots/mobile.png`,
  `shots/now-playing.png`.
  Catatan jujur: cover lagu tidak termuat di browser headless mesin
  Keira (egress/proxy lokal memblokir host gambar; curl ke host yang
  sama 200). Di browser pengguna normal cover termuat dari
  googleusercontent/ytimg. Layout/teks terbukti dari screenshot.

## Backend
- Resolve: konkurensi terbatas default 2 (`RESOLVE_CONCURRENCY`, maks 8),
  antrean maks 24 → 429 `QUEUE_FULL` + Retry-After. Cache URL bersama
  45 menit LRU 80 + inflight dedupe (tetap).
- Satu jalur utama (client default) + satu fallback `tv`, cooldown
  bot-check 90 detik, prefetch satu lagu (tetap).
- Range: parser RFC 9110 baru (`api/range.js`) — suffix `bytes=-N`
  diperbaiki, 416 + `Content-Range: bytes */total`, segmen maks 12 MB.
- Cache pencarian bersama 10 menit + dedupe; cache koleksi
  (album/playlist/mix) 10 menit.
- Rate-limit bertingkat per IP: prepare 30/menit, search/get 90/menit,
  stream 600/menit. `TRUST_PROXY=1` untuk Railway; default tidak
  percaya X-Forwarded-For (anti spoof).
- CORS default same-origin saja; domain lain via `CORS_ORIGINS`.
- Header keamanan: nosniff, Referrer-Policy, X-Frame-Options,
  Permissions-Policy; `x-powered-by` mati.
- Validasi videoId/ID koleksi/panjang query; host non-YouTube ditolak
  (anti SSRF, ada tesnya). Error upstream tidak dibocorkan ke publik;
  petunjuk cookie dihapus dari pesan error.
- Format audio asli diprioritaskan (m4a/opus), ffmpeg tidak memaksa
  transcode MP3. Content-Type mengikuti format sumber.
- Siap Railway: `Dockerfile` (Node 24 = JS runtime yt-dlp, yt-dlp
  terbaru saat build, ffmpeg, ca-certificates) + `railway.json`
  (healthcheck `/health`) + `.dockerignore`. **Belum deploy.**

## Bukti tes lokal (27 Des 2026, mesin Keira)
- `npm run build:ui` lolos; `npm test` 6/6 lolos (range + parseLink).
- `/health` 200 + header keamanan terverifikasi.
- Search lagu "Hindia" 200 dalam 1,68 dtk; ulangan dari cache 0,002 dtk.
- Search album "Tulus" 200; track album 200 dalam 1,67 dtk.
- Stream nyata: `GET /api/stream/song/Zq1Jg0H5fzc` Range 0-262143 →
  **206, 262.144 byte audio/mp4**, Content-Range `0-262143/3830173`,
  ffprobe mengenali m4a durasi 236 dtk. Resolve dingin lokal 14,3 dtk
  (dua client + proxy egress Keira; bukan angka Railway).
- Seek tengah Range 1000000-1065535 → 206, 65.536 byte, 2,46 dtk.
- Suffix `bytes=-1000` → Content-Range `3829173-3830172/3830173`.
- Range lewat ukuran → 416. videoId invalid → 400.
- Prepare dari cache → 200 dalam 0,002 dtk.
- Link lagu music.youtube.com → 200; playlist OLAK5uy → 200 (1 track);
  mix RDAMVM → 200 antrean radio terisi.
- Klik→bunyi di browser headless: klik Pilihan cepat pertama,
  `state=playing`, currentTime maju ke 1,33 dtk pada ±15 dtk setelah
  klik (resolve dingin lokal). Lagu berikutnya ter-prefetch.
- Bug yang ketemu dari screenshot dan sudah diperbaiki: semua lagu
  tampil "sedang diputar" (classList.toggle tanpa boolean), tombol
  play Now Playing lonjong (padding button), kolom desktop overflow.

## Risiko / belum terbukti
- Delay klik-ke-bunyi dingin lokal ±15 dtk itu lambat dibanding
  standar fresh Bos. Penyebab: resolve yt-dlp dua client lewat proxy
  egress Keira. Di Railway kemarin resolve 8–11 dtk; angka pastinya
  hanya terbukti setelah deploy + tes jalur Bos. Cache + prefetch
  membuat lagu berikutnya jauh lebih cepat (prepare cache 0,002 dtk).
- IP Railway bisa kena bot-check YouTube sewaktu-waktu; cooldown +
  cache menahan, cookie akun Bos sengaja tidak dipakai.
- Cover belum terbukti termuat di screenshot headless (lihat catatan
  UI di atas); perlu cek visual sekali di HP Bos setelah deploy.
- Hak cipta/ToS: streaming audio hasil ekstraksi YouTube untuk publik
  + monetisasi tetap berisiko, sudah disampaikan ke Bos sebelumnya.
- Judge 100x belum jalan (model judge belum dipilih, Playwright belum
  terpasang) — review mandiri saja, tidak diklaim lolos judge.

## Langkah deploy saat Bos gas
1. Push repo ke GitHub `ziyosen/ytm-dlapi` (main).
2. Railway: service baru terpisah dari repo itu (Dockerfile otomatis),
   jangan campur zona-api/anime-api.
3. Tes jalur nyata: buka domain, cari, klik, bunyi, seek, lagu
   berikutnya, di HP Bos. Ukur delay klik-ke-bunyi dingin vs cache.
4. Pantau kredit Railway (egress $0,05/GB; CPU/RAM metered).

## Deploy 27 Des 2026 malam (gas Bos 18:22 WIB)
- Push GitHub main: commit d96e1e8c29810feb064b81f61cf66d3aa0c1cdba
  (15 file teks; shots/*.png dan yarn.lock tidak ikut push snapshot).
- Railway service terpisah: zeinth-music
  (id 5e454bb6-ab9d-456f-9f44-50ab964d3006) di project zona-cinema,
  zona-api/anime-api tidak disentuh. Domain:
  https://zeinth-music-production.up.railway.app
- Sempat 502 karena domain targetPort 3000 sedangkan Railway memberi
  PORT 8080; diperbaiki dengan variabel PORT=3000 + redeploy.
- Verifikasi publik: homepage 200 (1,20 dtk dari mesin Keira),
  /health 200, search "Hindia" 200 dalam 2,04 dtk (cache 1,08 dtk,
  baseline jaringan Keira ~1 dtk), cover googleusercontent 200.
- Stream lagu nyata: 429 bot-check YouTube dari IP Railway
  (8,27 dtk), cooldown 90 dtk bekerja; retry sekali setelah cooldown
  habis tetap 429 (10,68 dtk). Link/mix ikut 429 selama cooldown.
  Cookie/cache browser Bos tidak dipakai. Langkah berikutnya:
  PO token provider / ganti player client / tunggu IP pulih —
  keputusan Bos, jangan retry membabi buta.

## Perbaikan bot-check + UI mobile 27 Des 2026 malam (gas Bos 18:28-18:30 WIB)
- PO token provider bgutil 2.0.2 dipasang di container yang sama
  (localhost 127.0.0.1:4416, tidak diekspos publik), plugin yt-dlp
  via YTDLP_PLUGIN_DIRS. Tanpa cookie/cache browser Bos.
- Client terukur satu per satu di Railway: default+tv 429 bot-check;
  web_safari,mweb + fetch_pot=always resolve lolos tapi fetch
  googlevideo 403 (format m4a); tv_samsung,visionos 403;
  android_vr 429 bot-check. Kombinasi menang: client mweb,web_music
  + fetch_pot=always + format bestaudio[ext=webm][protocol=https]
  + http_headers persis yt-dlp saat fetch. Dikunci sebagai default
  kode + variabel Railway YTDLP_PLAYER_CLIENTS/YTDLP_FORMAT.
- Bukti publik final (commit ae9ac44, deploy SUCCESS):
  stream Zq1Jg0H5fzc Range 0-262143 -> 206, 262.144 byte audio/webm,
  Content-Range 0-262143/3861386, dingin 9,24 dtk; lagu kedua dingin
  206 dalam 6,19 dtk; seek tengah 206 1,10 dtk; cache 206 1,16 dtk;
  homepage 200 1,03 dtk; search 200; playlist 200; mix 200;
  /health cooldown 0. Delay dingin 6-10 dtk masih di atas standar
  fresh Bos; cache/prefetch menolong lagu berikutnya.
- UI mobile dirombak: brand ringkas (ikon saja), search pill
  placeholder "Cari lagu atau album…" tidak kepotong, chips pill
  44px geser, daftar lagu lega (cover 56px, baris 74px), mini player
  di atas bottom nav dengan safe-area, target sentuh >=44px,
  overflow-x hidden (scrollWidth 390 = lebar layar).
- Daftar putar/Now Playing khusus mobile satu kolom sempit
  (maks 520px, cover min(78vw,340px), kontrol proporsional,
  antrean "Berikutnya" di bawah player, bukan kolom samping desktop).
  Bug tombol play lonjong (class `main` bentrok layout `.main`,
  tinggi 246px) diperbaiki jadi `mainbtn` (68x68 terbukti).
  Cover gagal muat -> placeholder nada, bukan ikon rusak.
  Screenshot: shots/mobile-baru.png, shots/mobile-daftar-putar.png
  (lokal; cover asli terblokir proxy headless Keira, di HP Bos cover
  googleusercontent terbukti 200).
- Zona/Animeku tidak disentuh. Risiko: IP Railway bisa kena
  bot-check lagi sewaktu-waktu; cooldown 90 dtk + cache menahan.

## Laporan Mix "Berhenti" 27 Des 2026 19:01 WIB
- Bos lapor pesan "Berhenti. YouTube mungkin sedang membatasi akses
  server." saat Mix. Reproduksi: /health menunjukkan cooldown
  bot-check 59 dtk aktif (deploy baru 19:00 WIB), antrean Mix
  RDAMVM 200. Setelah cooldown habis: stream lagu 1 Mix 206
  (262.144 byte, cache 1,01 dtk), prepare lagu 2 200 (7,35 dtk),
  stream lagu 2 206 (1,58 dtk), prepare lagu 3 200 (7,84 dtk),
  cooldown 0. Jadi bot-check sesaat, bukan Mix rusak permanen.
- Root cause yang diperbaiki: (1) prefetch lagu berikutnya langsung
  saat lagu mulai = burst resolve beruntun pemicu bot-check;
  sekarang prefetch menunggu lagu berjalan 25 dtk. (2) Frontend
  saat audio error retry 2,5 dtk lalu skip beruntun sampai
  "Berhenti" selama cooldown; sekarang tanya prepare, bila 429
  tunggu cooldown habis lalu putar lagu yang sama otomatis sekali,
  tanpa membakar failStreak/skip.
- Build UI lolos, tes unit 6/6. Risiko sisa: IP Railway tetap bisa
  bot-check sewaktu-waktu; delay dingin resolve 6-10 dtk.
- Push GitHub commit 4434435186ff3ef704baa5f677b437e560f3a819,
  deploy Railway zeinth-music dari commit terbaru terverifikasi
  kode baru live. Verifikasi Mix publik setelah deploy: home 200
  (0,94 dtk), search 200 (1,94 dtk), Mix RDAMVM 200 25 lagu
  (1,96 dtk), stream lagu 1 dingin 206 262.144 byte (8,34 dtk),
  prepare lagu 2 200 (6,53 dtk), stream lagu 2 206 (1,55 dtk),
  cooldown 0. Zona/Animeku tidak disentuh, tanpa cookie Bos.

## Cache audio 27 Des 2026 19:14 WIB (gas Bos)
- Bos: "Perlu cacghe kayaknya" setelah pesan menunggu cooldown 91 dtk.
- Cache file audio ephemeral baru (`api/audiocache.js`): disk container
  (/tmp, hilang saat redeploy), LRU total maks 512 MB, per lagu maks
  25 MB, TTL 12 jam (atur via AUDIO_CACHE_*). Isi hanya dari lagu yang
  terbukti bisa diputar/di-prepare, pengisian latar satu per satu
  dedupe. Putar ulang dilayani dari file lokal Range 206
  (`X-Sumber: cache-audio`) tanpa resolve YouTube, kebal cooldown.
  Prepare lagu ter-cache langsung ok tanpa resolve.
- Prewarm Pilihan cepat: pencarian "lagu indonesia populer" memicu
  pemanasan 6 lagu pertama bertahap jeda 15 dtk, berhenti hormat
  cooldown bot-check, bukan burst.
- /health kini melaporkan statistik cacheAudio.
- Tes lokal: unit 7/7 (termasuk isi+ambil cache), /health 200 +
  statistik cache, search Hindia 200. Stream dingin lokal 502 dalam
  7,4 dtk (IP mesin Keira tanpa PO provider lokal; bukan bug cache —
  di Railway PO provider jalan). Bukti cache publik menyusul deploy.
- Perbaikan isi cache: GET penuh googlevideo di-throttle (cache tetap
  0 lagu setelah 2 menit di Railway) -> unduh per potongan Range 1 MB
  (commit 69bd056). Bukti publik setelah deploy: home 200 0,93 dtk;
  stream dingin Zq1Jg0H5fzc 206 x-sumber stream 9,19 dtk, cache
  langsung terisi 1 lagu 3.861.386 byte; putar ulang 206
  x-sumber cache-audio 1,21 dtk byte identik; seek tengah cache 206
  1,38 dtk; prepare ter-cache ok cached:true 1,34 dtk (baseline
  jaringan Keira ~1 dtk); search 200; Mix 200 25 lagu. Prewarm
  Pilihan cepat terbukti: cache tumbuh 1->6 lagu 26,3 MB bertahap,
  lagu populer n8rLISm84_k akhirnya 206 cache-audio 1,22 dtk.
  Cache ephemeral: hilang saat redeploy/restart, lagu dingin pertama
  tetap resolve 6-10 dtk.
- Cookie opsional aman (tawaran Bos akun Google lain khusus, bukan
  akun utama): dibaca hanya dari env/secret Railway YTDLP_COOKIES
  atau YTDLP_COOKIES_FILE, tidak pernah dari chat/repo/log, file
  ditulis mode 600. Hanya dipakai satu kali bila resolve tanpa
  cookie kena bot-check; fallback tanpa cookie tetap jalan.
  /health melaporkan cookieOpsionalSiap (boolean saja). Belum ada
  cookie terpasang; parent memandu jalur aman terpisah bila perlu.
- Koreksi isi cache: fetch isi terpisah berulang kena 403 googlevideo
  dan unduh yt-dlp memicu cooldown; diganti tee-cache — byte yang
  mengalir ke pendengar disalin ke file pada offset-nya, cakupan utuh
  menjadi cache, tanpa fetch upstream tambahan. Prewarm kini hanya
  menghangatkan cache URL. Cookie opsional tetap siap (belum terpasang,
  cookieOpsionalSiap:false, tanpa cookie stream tetap bunyi).
- Verifikasi akhir 27 Des 2026 malam: cache-audio terbukti pada deploy
  pertama (putar ulang 206 x-sumber cache-audio 1,21 dtk, seek cache
  206, prewarm tumbuh 6 lagu). Setelah itu pengujian berulang
  membakar IP Railway: upstream 403 setelah ~786 KB kumulatif dan
  cooldown bot-check berulang, jadi tee-cache versi terakhir belum
  terverifikasi utuh di publik. Berhenti menembak IP; cookie akun
  khusus Bos (jalur aman terpisah) adalah langkah berikutnya bila
  cache saja belum cukup. Commit terakhir a819f62.
- Perbaikan segmen 403 (27 Des 2026 malam, Bos lapor pesan menunggu
  69 detik): root cause proxy Range googlevideo segmen kedua 403 +
  fallback android_vr memicu cooldown. Jalur stream diganti unduh
  utuh sekali via yt-dlp ke cache ephemeral lalu Range lokal.
  Referensi PO Token Guide yt-dlp: client paksa lama bisa usang,
  default kini tv_samsung/visionos/web (cookie: web_embedded/
  tv_samsung/web), mweb/web_music butuh GVS PO token bgutil.
  Varian cookie kena bot-check/403; yang menang tanpa cookie client
  default, jadi cookie kini cadangan terakhir. Konkurensi resolve 1,
  prewarm maks 2 lagu jeda 30 dtk. Bukti publik commit 62e9f97:
  everything u are terunduh utuh 3.861.386 byte (dingin 34,1 dtk
  karena varian gagal duluan), segmen 2-4 cache-audio 206,
  putar ulang 1,08 dtk, seek 1,33 dtk, home/search/Mix 200
  (Mix 25 lagu), cooldown 0. Delay dingin lagu baru tetap risiko.

## Perbaikan skip + uji jalur langsung (27 Des 2026 ~20:42-20:52 WIB)

- Bug skip sendiri: retryUsed sekali pakai per lagu, error kedua di
  lagu yang sama langsung skip; ended palsu aliran terpotong ikut
  nextTrack. Diperbaiki: error/ended-palsu retry lagu sama dari
  posisi terakhir maks 3x (jeda 2/5/10 dtk, cooldown dihormati),
  lalu berhenti jelas, tidak auto-skip. Commit 0fc1b66.
- Segmen 403 sesudah 1 MiB: fallback unduh utuh sekali ke cache
  (dedupe, kegagalan ditahan 5 menit/lagu). VisionOS negative-cache
  10 menit saat bot-check supaya tidak menambah delay tiap lagu.
- Uji jalur langsung (gas Bos 20:44): endpoint /api/stream/direct
  resolve saja, cookie tidak ke browser. Terbukti URL googlevideo
  terikat IP server (param ip): dari IP lain 403 semua segmen
  (0, 1 MiB, 2 MiB, 3 MiB). CORS bukan penghalang utama elemen
  audio; ikatan IP yang menolak. Karena itu direct opt-in
  ?direct=1 saja, default server, fallback otomatis. Commit
  f8edc02 + e8690db.
- Bukti publik sesudah deploy: home 200 ~1,0 dtk, search Hindia
  200, Mix 200, health cooldown 0. Lagu Zq1Jg0H5fzc 15/15 segmen
  206 utuh (termasuk lewat 1 MiB, ~1,1-1,6 dtk/segmen hangat),
  tee-cache terisi 3.861.386 byte, replay cache-audio 206 ~1 dtk.
  Cache ephemeral hilang saat redeploy.
- Sisa risiko: resolve dingin bisa ~7 dtk+, IP Railway bisa kena
  bot-check lagi; tes HP Bos tetap penentu rasa playback.

## Background playback + cache hangat + resolve browser tahap 1 (27 Des 2026 20:52-20:57 WIB)

- Background playback: Media Session lengkap (metadata, playbackState,
  positionState, play/pause/next/prev/seekbackward/seekforward/seekto/
  stop), visibilitychange tidak pause, PWA manifest + service worker
  shell saja (API/stream selalu jaringan). Batas: layar mati/tab
  background tergantung HP+browser; browser ditutup total tetap
  menghentikan pemutaran web. Tes HP Bos penentu.
- Cache jangan dingin: TTL file audio 12 jam -> 72 jam + TTL geser
  saat diputar, LRU tetap 512 MB; search/koleksi 10 -> 30 menit;
  penghangat berkala 20 menit (awal 90 dtk setelah boot) refresh
  resolve Pilihan cepat maks 4 lagu jeda 45 dtk, hormat cooldown,
  resolve di-refresh sebelum kedaluwarsa (umur >30 dari TTL 45 mnt,
  gagal refresh pakai cache lama). Tanpa volume persisten berbayar:
  cache ephemeral hilang saat redeploy, itu batas jujurnya.
- Rombak arsitektur tahap 1 (gas Bos 20:57): mode ?direct=1 kini
  mencoba resolve InnerTube VISIONOS langsung dari browser pengguna
  (IP HP, pola limusic/Metrolist, tanpa cookie), gagal/CORS ->
  fallback /api/stream/direct lalu server/cache otomatis. Audit
  youtubei.js: lisensi MIT, jalan di browser, tetapi dokumentasi
  resminya menyatakan browser usage harus proxy lewat server sendiri
  (CORS), jadi bundle besar belum dipasang sebelum bukti HP Bos.
  Signature/n/BotGuard/PO token penuh di browser belum terbukti.
- Bukti publik sebelum tahap browser: home 200 1,13 dtk, search
  Hindia 200 2,07 dtk, health ttlJam 72 prewarmBerkalaMenit 20
  cooldown 0; lagu everything u are segmen 0-3 stream 206 (dingin
  10,12 dtk), segmen 4-14 cache-audio 206, cache 1 lagu 3.861.386
  byte, replay cache-audio 206 1,14 dtk. Commit background/cache
  445a4d9.

## Tahap 2 tiru referensi + upgrade UI (27 Des 2026 21:06 WIB)
- Audit: limusic GPL-3.0 native desktop (Rust/libmpv, tanpa backend), Metrolist GPL-3.0 native, NouTube AGPL-3.0 WebView, ytmusicapi MIT metadata/search/radio/lirik. Pola/logika saja, tidak copy kode GPL/AGPL.
- Diterapkan: resolver browser multi-client VISIONOS->ANDROID_VR->IOS (timeout 4 dtk/client, kegagalan direct diingat per sesi), format audio ringan <=160 kbps (hemat <=96k, m4a bila browser tidak bisa opus) di browser+server+yt-dlp, cache resolve direct 25 mnt, prefetch bertahap detik 20/90, automix radio antrean habis (/api/get/radio), prepare jalur cepat VISIONOS, timer tidur, hero sapaan + polish UI mobile/desktop.
- Mentok web/native: signature cipher, parameter n, BotGuard, PO token penuh dan resolve IP pengguna penuh adalah mesin native; browser dibatasi CORS dan URL googlevideo terikat IP resolver. Fallback server/cache tetap.
- Stabilisasi 21:09: health publik cooldown bot-check 45 dtk, cache 5 lagu 30,6 MB, lagu ter-cache 206 1,04 dtk. Kacau di lagu dingin saat cooldown, bukan cache/UI.
- Deploy tahap 2 yang benar (gas Bos 21:14): serviceInstanceDeploy
  latestCommit membangun commit dc2d7a4 (bukan restart image lama),
  deployment SUCCESS. Publik: radio /api/get/radio/Zq1Jg0H5fzc 200
  (tidak 404 lagi), home 200, search Hindia 200, health cooldown 0
  ttlJam 72 prewarmBerkalaMenit 20 cookie siap, manifest/sw 200.
  Lagu dingin everything u are: prepare 200 8,46 dtk, stream awal
  206 1,37 dtk, seek memicu isi cache utuh 26,01 dtk, replay
  cache-audio 206 1,08 dtk, cache 1 lagu 3.861.386 byte.
  Sisa macet: delay dingin/seek lagu baru masih belasan-26 dtk dan
  IP Railway tetap bisa kena bot-check; Mix link RDAMVM polos 502,
  radio endpoint yang benar 200. Screenshot mobile publik headless
  kosong karena proxy mesin Keira, UI publik terbukti dari HTML 63.723
  byte + marker, visual tetap perlu mata Bos di HP.

## Cache perangkat ala Metrolist (27 Des 2026 21:24 WIB, gas Bos)
- IndexedDB `zeinth-device-cache` di HP/komputer pengguna: LRU total
  256 MB, per lagu maks 25 MB, TTL 72 jam geser (lastUsed).
- Putar ulang lagu utuh dari perangkat (object URL) tanpa server/
  YouTube; blob rusak dibuang lalu fallback server lagu yang sama.
- Pre-cache ala Metrolist: setelah lagu berjalan 1,5 detik, 1 MiB
  pertama dua lagu berikutnya diambil serial per potongan Range
  256 KB (anti-burst, hormat cooldown, gagal ditahan 5 menit,
  hemat jaringan/save-data dilewati). Isi penuh lagu aktif setelah
  20 detik, melanjutkan entri parsial. Antrean isi serial satu.
- Perpustakaan menampilkan statistik cache perangkat + tombol hapus.
- Cookie tidak pernah masuk browser/cache perangkat.
- Bukti lokal: build UI lolos, unit 17/17, headless Chromium
  simpan/ambil/statistik IndexedDB terbukti (1 lagu, 123456 byte).
- Mentok apa adanya: resolver browser penuh tetap dibatasi CORS/
  BotGuard/PO token dan URL googlevideo terikat IP resolver;
  cache perangkat menolong putar ulang + lagu berikutnya yang
  sudah terisi, lagu dingin pertama tetap lewat server.

## SABR hybrid + audit aeri + rancangan login (27 Des 2026 malam)

- Plugin yt-dlp-sabr-googlevideo 0.1.0 (MIT; YouTube.js/BgUtils/googlevideo MIT),
  Deno tanpa network permission, relay HTTPS allowlist YouTube/BotGuard.
  Container node:24-trixie-slim + Python 3.13 venv + Deno, commit d032854.
- Urutan unduh utuh: HTTPS tanpa cookie -> mweb/web_music PO token -> SABR
  (PO token terikat video) -> cookie cadangan -> circuit breaker bertingkat
  90d/5m/15m/30m, bot-check langsung berhenti (tidak bakar IP).
- Uji A/B SABR_PRIORITAS=1: health sabrSiap:true, segmen awal lagu dingin
  206 5,46 dtk, segmen 2 MiB memicu unduh SABR lalu bot-check 429
  (player WEB ditolak IP Railway; SABR tidak menolong bila player request
  ditolak). SABR_PRIORITAS dimatikan, redeploy fallback sukses,
  home/search/radio 200, cooldown 0. SABR belum terbukti mengalir utuh.
- Audit ziyosen/aeri (GPL-3.0, pola saja): visionOS dulu, signed-in
  Premium web/TV, Safari HLS backup sesudah bot-check, yt-dlp terakhir,
  negative-cache penolakan per sumber, cache audio opt-in lagu utuh LRU,
  prefetch staged gapless/crossfade. Layak web: urutan sumber, refusals,
  cache perangkat, prefetch, EQ/normalisasi WebAudio, lirik. Mentok:
  rodio/egui native, tray, AirPlay/Chromecast native, sumber lossless lokal.
- Login opsional pengguna sendiri (rancangan, belum dibangun): tanpa login
  tetap putar. Login hanya untuk library/rekomendasi/Premium pengguna itu.
  Jangan minta password/cookie lewat chat; jangan cookie Bos bersama.
  Jalur aman: OAuth/device-code resmi bila tersedia untuk scope yang sah,
  atau sesi per pengguna terenkripsi di perangkat (IndexedDB) yang tidak
  dikirim ke server bersama; server hanya menerima token sesi Zeinth
  berumur pendek. Risiko: akun pengguna bisa dibatasi YouTube, sesi bocor
  = akun diambil alih, ToS. Perlu persetujuan eksplisit per pengguna,
  tombol putus sesi/hapus data, dan audit sebelum dibangun.

## Perbaikan seek simpel (27 Des 2026 21:50 WIB)

- Akar: seek lagu belum ter-cache yang ditolak upstream menunggu
  `await audioCache.pastikan(...)` unduh utuh (~26 detik muter).
- Perbaikan: Range seek 256 KB langsung dilayani; 403/401 -> resolve
  ulang client sama satu kali, lalu resolver alternatif
  (visionos <-> yt-dlp) satu kali untuk Range yang sama (offset byte
  hanya bila format sama / dari awal). Masih ditolak -> isi cache
  penuh dijadwalkan LATAR BELAKANG (`jadwalkanPastikan`: dedupe,
  hormat cooldown, gagal ditahan 5 menit) dan response balas cepat
  502 supaya player retry lagu yang sama.
- Lagu aktif: tee-cache sejak segmen awal + isi penuh background
  dijadwalkan sesudah 20 detik segmen awal berhasil.
- Bukti lokal: build UI lolos, unit 19/19 (2 tes baru: jadwal
  background tidak menunggu unduh + dedupe, kegagalan ditahan).
- Bukti publik commit da67b95 deploy SUCCESS (zeinth-music saja):
  home 200, search Hindia 200 2,38 dtk, radio 200, health cooldown 0.
  Seek tengah 2 MiB lagu dingin: 502 dalam 21,53 dtk — TIDAK lagi
  menunggu unduh utuh, tetapi antre di belakang resolve penghangat
  (semaphore 1) + segmen ditolak + resolver alternatif negative
  cache. Background fill lalu mengisi cache (2 lagu 12.110.368 byte).
  Seek tengah sesudah ter-cache: 206 cache-audio 1,21 dtk
  (262.144 byte, Content-Range benar). Lagu utuh 15/15 segmen
  cache-audio. Manifest/sw 200, Media Session ada di HTML.
  Sisa: seek dingin pertama masih lambat karena antre resolve +
  IP Railway ditolak segmen; perlu prioritas resolve pengguna di
  atas penghangat/background bila Bos gas tahap berikut.

## UI gabungan dua CodePen, tetap Astro (27 Des 2026 21:56 WIB)
- Referensi Bos: Idin-Spea zYXZNPZ (pastel biru/pink bubble, kartu
  putih membulat, Now Playing cover bundar berputar) + ecemgo
  MWxjXeq (dashboard kaca gelap, slider/hero, artis bundar, album,
  rekomendasi, player). Inspirasi pola saja, ditulis ulang; kode
  CodePen tidak dicopy mentah (lisensi tidak jelas).
- Tetap Astro statis satu halaman, tanpa library UI tambahan;
  Google Fonts dilepas, font sistem dipakai biar enteng.
- Beranda: hero slider kaca + cover bundar unggulan, rail
  "Artis untukmu" (klik = cari artis), "Dengarkan lagi",
  "Rekomendasi untukmu". Album/search/playlist/radio tetap.
- Now Playing pastel terang: cover bundar berputar saat playing,
  visualizer garis, antrean kartu putih satu kolom di mobile.
  Mini player mobile pastel, desktop kaca gelap; cover bundar.
- Fungsi dipertahankan: search, playlist, radio, cache perangkat,
  background Media Session/PWA, seek simpel. Target sentuh >=44px.
- Bukti lokal: build Astro lolos, unit 19/19, HTML publik lokal
  85.743 byte (gzip 22.268 byte), overflow mobile 390/390,
  desktop 1430/1440. Screenshot desktop/mobile/daftar putar/
  Now Playing: shots/*codepen*.png (cover contoh lokal; sebagian
  cover asli fallback placeholder di headless Keira karena proxy,
  visual cover asli tetap perlu mata Bos di HP).

## ytmusicapi (sigma67) — 27 Des 2026 malam
- Integrasi metadata: search lagu/album, beranda section kurasi ID, radio watch-playlist, lirik, saran pencarian via `api/ytm_meta.py` + `api/meta.js`, cache metadata 30 menit, fallback endpoint lama.
- ytmusicapi 1.12.5 (MIT) di venv container; TIDAK mengambil stream audio.
- UI: pencarian meta-dulu, section beranda meta, panel Lirik di Now Playing.
- Bahasa 'id' tidak didukung ytmusicapi; dipakai en + lokasi ID.

## Failover dua backend Railway -> Altare (27 Des 2026 22:37 WIB, gas Bos)
- Logika di frontend VM (`frontend-vm/server.js`): Railway utama, Altare
  cadangan (`ZEINTH_API_ALT`). Stream/prepare/direct kena 429 bot-check,
  502/503/504, timeout, atau jaringan putus -> otomatis pindah backend
  berikutnya untuk request yang sama. Dua-duanya 429 -> balas jeda
  terpanjang, berhenti, tidak bakar IP.
- Sticky per lagu: backend yang berhasil diingat 72 jam, segmen berikut
  langsung ke backend sama (cache audionya di sana). Circuit breaker
  proxy: backend 429 di-skip selama Retry-After. Health gabungan
  melaporkan dua backend + `failoverSiap`. Header `x-zeinth-backend` /
  `x-zeinth-failover` untuk bukti jalur. Cookie Bos tidak lewat proxy
  (hanya Range/Accept/UA diteruskan) dan tidak disalin ke Altare.
- Tes unit mock `test/failover.test.js` 4/4: 429->206 Altare, sticky
  tanpa menembak Railway, dua-duanya 429 jeda terpanjang, health gabungan.
- Frontend failover terdeploy di VM yeyy :3005 (backup server.js lama),
  health publik 200, `failoverSiap:false` karena URL Altare belum ada.
- Uji failover di VM (primary mock 429 -> cadangan Railway asli): jalur
  pindah terbukti (`x-zeinth-failover: 1`), tetapi Railway asli saat itu
  kena bot-check sungguhan 429 dalam ~7 detik, cooldown naik 297 detik
  level 1. Berhenti menembak IP. Lagu dingin belum terbukti bunyi malam ini.
- Paket backend Altare siap: `altare/install.sh` +
  `altare/supervisor-zeinth.sh` (backend :3006 tanpa cookie/SABR,
  frontend :3005 lokal failover, quick tunnel backend).
- BLOKIR: SSH Altare `us-pdx03.altare.global:25645` connection refused
  dari VM yeyy (22:37-22:45 WIB), direct dari mesin Keira reset proxy.
  Backend Altare BELUM terdeploy dan failover Altare asli BELUM terbukti.
  Perlu Bos cek console Altare: sandbox nyala, SSH port, lalu supervisor
  `nohup /opt/zain/supervisor.sh &` bila proses mati. Sesudah SSH hidup:
  deploy paket, ambil URL quick tunnel / hostname named tunnel
  `music-alt` -> localhost:3006, set `ZEINTH_API_ALT` di frontend VM
  (dan muse saat handover), uji satu lagu dingin + failover paksa.
- Zona/Animeku tidak disentuh, publik keduanya 200.

## Failover Altare terdeploy (27 Des 2026 ±23:00 WIB)

- Bos menyetujui deploy paket `zeinth-altare-backend.tgz` di Altare.
- Altare sempat restart: supervisor utama dinyalakan lagi (Zona :3000, apinime :3003, Animeku :3004 = 200, nonton :8090 root 404 desain).
- Backend Zeinth terdeploy di Altare :3006 + frontend lokal :3005, node /opt/node v22.14.0, yt-dlp 2026.12.12 + ytmusicapi 1.12.5 di venv, tanpa cookie Bos, tanpa SABR, tanpa ffmpeg (tidak dipakai backend). Server bgutil PO token belum terpasang; plugin zip ada tapi YTDLP_PLUGIN_DIRS dimatikan.
- Quick tunnel backend: https://violin-raised-stephen-stands.trycloudflare.com (URL acak, berubah bila tunnel restart).
- Frontend VM muse: ZEINTH_API_ALT diset ke URL itu, service restart, health gabungan failoverSiap:true (Railway cooldown 478 dtk, Altare 0 saat diset).
- Uji satu lagu dingin "Ditelan Alam" (soWh0hI3mgY) lewat music.xinquins.de5.net: failover terbukti pindah Railway -> Altare (x-zeinth-backend: altare, x-zeinth-failover: 1), tetapi Altare juga kena bot-check "Sign in to confirm you're not a bot" di semua client (visionos-innertube, visionos, mweb/web_music), 429 dalam 8,26 dtk, cooldown Altare 90 dtk. Lagu belum bunyi; IP Altare datacenter juga ditandai YouTube, PO token saja tidak menembus blokir IP tanpa cookie.
- Bug pola pgrep quick tunnel (spawn berulang) diperbaiki; hook supervisor-zeinth ditambah ke /opt/zain/supervisor.sh.
- Parity ZEINTH_API_ALT ke yeyy belum (reserve paused); pasang saat handover berikutnya. URL quick tunnel perlu dicek ulang tiap Altare/tunnel restart; hostname named tunnel lebih stabil.

## bgutil Altare + client WebPO (28 Des 2026 ±00:10-00:23 WIB)

- Bos menyetujui urutan: perbaiki bgutil Altare, client
  `web_safari,mweb,tv`, push GitHub, redeploy Railway, update Altare,
  buktikan `ejsSiap` dua backend, tes satu lagu dingin lalu berhenti.
- Client yt-dlp diganti set WebPO saja `web_safari,mweb,tv` +
  `fetch_pot=always` (resolve dan unduh-cache); visionos/mweb,web_music
  tidak lagi dipakai yt-dlp. Health menambah `ejsSiap` + `bgutilSiap`.
- Push GitHub commit `81acf2b`; Railway `zeinth-music` redeploy commit
  itu SUCCESS, health `ejsSiap:true`, `bgutilSiap:true`, cooldown 0.
- Altare: server bgutil 2.0.2 dibangun dari sumber resmi
  (`/opt/zeinth/bgutil/server/build/main.js`), supervisor menjalankan
  bgutil 127.0.0.1:4416 + backend :3006 dengan `YTDLP_PLUGIN_DIRS`,
  pidfile tunnel + backoff 120 dtk. Tunnel duplikat dibersihkan,
  tersisa 1. Health Altare `ejsSiap:true`, `bgutilSiap:true`.
  Disk Altare sempit (±421 MB bebas sesudah cache npm dibersihkan).
- Tes SATU lagu dingin "Ditelan Alam" Eva Kholiq (1ROhrWrHVV4) lewat
  music.xinquins.de5.net: 206 audio/webm 262144 byte dalam 2,29 dtk,
  backend Railway, cooldown tetap 0. Log Railway: resolver yang menang
  `visionos-innertube`, jadi set client yt-dlp `web_safari,mweb,tv`
  dan pembuatan PO token bgutil BELUM terbukti di tes ini (jalur
  visionos tidak membutuhkannya). Berhenti, tidak tes lagu kedua.
- Music/Zona/Animeku publik 200, health gabungan `failoverSiap:true`.
- Parity `ZEINTH_API_ALT` + frontend musik ke yeyy tetap saat handover
  berikutnya (reserve paused, tidak di-exec).
