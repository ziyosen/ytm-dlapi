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
