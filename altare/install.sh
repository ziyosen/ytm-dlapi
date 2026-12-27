#!/bin/sh
# Zeinth Music backend cadangan di Altare (gas Bos 27 Des 2026 22:37 WIB).
# Jalan sebagai root di sandbox Altare. Tanpa cookie Bos (cookie tetap
# hanya di Railway), tanpa SABR (butuh Python 3.13; Altare Debian 12).
# Backend listen 127.0.0.1:3006, diekspos lewat quick tunnel cloudflared
# (hostname acak ditulis ke /opt/zeinth/altare-url.txt) dan/atau frontend
# lokal :3005 dengan ZEINTH_API_ALT=http://127.0.0.1:3006.
# PO token provider bgutil 2.0.2: plugin yt-dlp + server HTTP lokal
# 127.0.0.1:4416 (tanpa auth, jangan pernah diekspos publik).
set -eu
DIR=/opt/zeinth
export PATH=/opt/node/bin:$PATH
mkdir -p "$DIR/backend" "$DIR/frontend/public" "$DIR/logs" "$DIR/run" "$DIR/yt-dlp-plugins"
cd "$DIR/backend"

command -v node >/dev/null || { echo "node belum ada di Altare"; exit 1; }
if ! command -v ffmpeg >/dev/null || ! command -v curl >/dev/null || ! command -v unzip >/dev/null; then
  apt-get update && apt-get install -y --no-install-recommends ffmpeg ca-certificates curl python3 python3-venv unzip
fi
python3 -m venv "$DIR/venv" 2>/dev/null || true
"$DIR/venv/bin/pip" install --no-cache-dir -U "yt-dlp[default]" "yt-dlp-ejs" "ytmusicapi==1.12.5"
"$DIR/venv/bin/python" -c "import yt_dlp_ejs; print('yt-dlp-ejs siap')"
ln -sf "$DIR/venv/bin/yt-dlp" /usr/local/bin/yt-dlp

# Plugin PO token provider bgutil 2.0.2 (zip rilis resmi).
if [ ! -f "$DIR/yt-dlp-plugins/bgutil-ytdlp-pot-provider.zip" ]; then
  curl -fsSL https://github.com/Brainicism/bgutil-ytdlp-pot-provider/releases/download/2.0.2/bgutil-ytdlp-pot-provider.zip \
    -o "$DIR/yt-dlp-plugins/bgutil-ytdlp-pot-provider.zip"
fi

# Server PO token provider bgutil 2.0.2 (sumber resmi, build Node).
# Tanpa server ini plugin tidak bisa membuat token (temuan 28 Des 2026).
if [ ! -f "$DIR/bgutil/server/build/main.js" ]; then
  rm -rf "$DIR/bgutil.tmp" "$DIR/bgutil"
  mkdir -p "$DIR/bgutil.tmp"
  curl -fsSL https://codeload.github.com/Brainicism/bgutil-ytdlp-pot-provider/tar.gz/refs/tags/2.0.2 \
    | tar -xz -C "$DIR/bgutil.tmp" --strip-components=1
  mv "$DIR/bgutil.tmp" "$DIR/bgutil"
  (cd "$DIR/bgutil/server" && npm ci --no-audit --no-fund && npx tsc && npm prune --omit=dev --no-audit --no-fund)
  npm cache clean --force >/dev/null 2>&1 || true
fi
test -f "$DIR/bgutil/server/build/main.js"
echo "bgutil server siap: $DIR/bgutil/server/build/main.js"

npm install --omit=dev --ignore-scripts
echo "install selesai: $(node --version) $(yt-dlp --version)"
