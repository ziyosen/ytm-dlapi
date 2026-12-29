# Zeinth Music Android

Aplikasi Android Kotlin native untuk Zeinth Music. Resolver, PO token, dan cache berjalan di HP pengguna, jadi pemutaran tidak lewat IP Railway yang kena cooldown YouTube.

## Fitur v0.2

- Beranda anonim, Cari, Riwayat, Favorit, Pengaturan
- Bahasa Indonesia dan English, pilihan tersimpan di perangkat
- Mix anonim dan antrean YouTube Music
- Antrean, shuffle, repeat, seek
- Favorit dan terakhir diputar tersimpan lokal
- Cache audio perangkat 256 MB dan prefetch satu lagu berikutnya
- Pencarian menerima link lagu tunggal, playlist, album, dan Mix YouTube/YouTube Music
- Build optimized (R8, bukan debug) agar geser daftar ringan; UI hitam ala YouTube Music dengan aksen Zeinth dan logo baru
- Background playback, notifikasi, dan kontrol lock-screen lewat Media3
- Anti-skip: lagu yang gagal dicoba lagi, tidak lompat sendiri

## Build

GitHub Actions `.github/workflows/android.yml` menjalankan unit test parser link lalu membangun APK optimized:

- `zeinth-music-0.2.0-armeabi-v7a.apk`
- `zeinth-music-0.2.0-universal.apk`

Workflow hanya jalan bila `android/**` atau workflow-nya berubah. Push Android pertama dilakukan ke branch `zeinth-android` supaya deploy Railway dari `main` tidak terganggu dan cache backend tidak kosong.

## Lisensi

Aplikasi ini memakai InnerTubeX v0.14.0 yang berlisensi GPL-3.0. Source Zeinth Android didistribusikan dengan GPL-3.0-or-later. Lihat `NOTICE.md`.

Tidak ada login atau kredensial apa pun di aplikasi. Beranda, Cari, dan Mix berjalan anonim; sesi login lama dari build sebelumnya dibersihkan aman dari perangkat saat aplikasi dibuka.
