# ytm-dlapi

🎵 Zeinth Music — pemutar musik web pola YouTube Music.
Express + yt-dlp (backend) dan Astro (Web UI).
Streaming online saja: lagu tidak diunduh/disimpan. Format audio asli
diprioritaskan; ffmpeg hanya fallback/remux (hemat CPU Railway).

Fitur: cari lagu/album, putar dari link, playlist, dan mix radio (RD…),
antrean dengan lanjut otomatis.

Logika pemutaran (rapi seperti bot musik Telegram):
- Satu lagu aktif per pengguna; resolve bersama dibatasi konkurensi
  (default 2, `RESOLVE_CONCURRENCY`) + antrean maks 24 + cache bersama.
- Satu jalur utama (client default) + satu fallback (`tv`), tanpa retry berlapis.
- Prefetch hanya satu lagu berikutnya, setelah lagu aktif benar-benar berbunyi.
- Bot-check/429 memicu cooldown 90 detik (HTTP 429 + `Retry-After`),
  bukan retry/skip massal.
- Dua kegagalan beruntun di frontend = berhenti dengan pesan jelas.

Build UI: `npm run build:ui` (sumber di `ui/`, hasil statis di `public/`).
Jalankan: `npm start` lalu buka `http://localhost:3000`.
Tes: `npm test`. Health check: `GET /health`.

Deploy Railway (satu service musik terpisah): `Dockerfile` +
`railway.json` sudah siap (Node 24 = JS runtime yt-dlp, yt-dlp terbaru
saat build, ffmpeg). Env opsional: `RESOLVE_CONCURRENCY`,
`CORS_ORIGINS` (default same-origin saja), `TRUST_PROXY=1` (sudah
di Dockerfile). Jangan aktifkan `YTDLP_NO_CHECK_CERT` di produksi —
itu hanya untuk tes lokal di belakang proxy TLS.

### A Quick Front-End that I created 😑
![Example Frontend](/example-frontend/example-frontend.png)

## Searching and Getting an Album/Song's Information

### /api/song/search?q={Song name}

- Filters the search for only songs, receive JSON data just like a search request on YouTube-Music.
- Method: **GET**

### /api/album/search?q={Album name}

- Search for an album, results are of the same search request on YouTube-Music, but filtered to only show albums/singles.
- Method: **GET**

### /api/get/song/${videoId}

- Fetches the song's information, gives thumbnails, duration, year, etc.
- Method: **GET**

### /api/get/album/${albumId}

- Returns the album's description, tracks (videoId, name), year, playlistId, thumbnails, etc.
- Method: **GET**
- Note: _Fetched tracks within this endpoint is not as accurate as getting the Official Audio for a song/track. For better results, use the endpoint `/api/get/album/playist/${playlistId}` for getting the proper tracks and their videoId's._

### /api/get/album/playlist/${playlistId}

- Gets the album's tracks with their respective videoId's and some other information like year, thumbnails, track number, etc. Scrapes the unlisted playlist of the said album set by YouTube.
- Method: **GET**

## Streaming

### /api/stream/song/${videoId}

- Streams a song when given a YouTube videoId, returns a readableStream
- Method: **GET**

## Link, Playlist & Mix Radio

### /api/get/url?url={link YouTube / YouTube Music}

- Link satu lagu -> `{ type:'song', track }`
- Link playlist/album/mix radio (RD…) -> `{ type:'collection', name, tracks, startIndex }`
- Method: **GET**

# Local Installation

### Requirements
- [ffmpeg](https://ffmpeg.org/download.html)
- [nodejs](https://nodejs.org/en/download/) and [npm](https://nodejs.org/en/download/)

**Step 1:** 🤲 Clone this directory using `git` 🤝
```
  git clone https://github.com/Thanatoslayer6/ytm-dlapi.git
```
**Step 2:** 🏃 Go into the root directory and install required dependencies using npm ⌨️

```
  cd ytm-dlapi/
  npm install
```
**Step 3:** 🏆 Start and enjoy your new server 🏆

```
  node index.js
```

## Special Thanks to these wonderful projects: 👏 👏 👏

[ytdl-core](https://github.com/fent/node-ytdl-core)

[ytmusic-api](https://github.com/zS1L3NT/ts-npm-ytmusic-api)

[node-id3](https://github.com/Zazama/node-id3)

[adm-zip](https://github.com/cthackers/adm-zip)

[JSZip](https://github.com/Stuk/jszip)

[FileSaver.js](https://github.com/eligrey/FileSaver.js)

😎 And other notable NodeJS Youtube Music projects 😎
