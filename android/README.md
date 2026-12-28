# Zeinth Music Android

Aplikasi Android Kotlin native untuk Zeinth Music. Resolver, PO token, dan cache berjalan di HP pengguna, jadi pemutaran tidak lewat IP Railway yang kena cooldown YouTube.

## Fitur v1

- Beranda, Cari, Koleksi
- Bahasa Indonesia dan English, pilihan tersimpan di perangkat
- Mix dan Radio dari antrean YouTube Music
- Lirik, antrean, shuffle, repeat, seek
- Favorit dan terakhir diputar tersimpan lokal
- Cache audio perangkat 512 MB dan prefetch dua lagu berikutnya
- Background playback, notifikasi, dan kontrol lock-screen lewat Media3
- Anti-skip: lagu yang gagal dicoba lagi, tidak lompat sendiri

## Build

GitHub Actions `.github/workflows/android.yml` membangun APK debug:

- `zeinth-music-0.1.0-armeabi-v7a.apk`
- `zeinth-music-0.1.0-universal.apk`

Workflow hanya jalan bila `android/**` atau workflow-nya berubah. Push Android pertama dilakukan ke branch `zeinth-android` supaya deploy Railway dari `main` tidak terganggu dan cache backend tidak kosong.

## Lisensi

Aplikasi ini memakai InnerTubeX v0.14.0 yang berlisensi GPL-3.0. Source Zeinth Android didistribusikan dengan GPL-3.0-or-later. Lihat `NOTICE.md`.

Tidak ada cookie Bos atau kredensial apa pun di aplikasi. Login tidak ada di v1.
