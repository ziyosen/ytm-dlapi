#!/bin/sh
# Zeinth Music backend cadangan di Altare (gas Bos 27 Des 2026 22:37 WIB).
# Jalan sebagai root di sandbox Altare. Tanpa cookie Bos (cookie tetap
# hanya di Railway), tanpa SABR (butuh Python 3.13; Altare Debian 12).
# Backend listen 127.0.0.1:3006, diekspos lewat quick tunnel cloudflared
# (hostname acak ditulis ke /opt/zeinth/altare-url.txt) dan/atau frontend
# lokal :3005 dengan ZEINTH_API_ALT=http://127.0.0.1:3006.
set -eu
DIR=/opt/zeinth
mkdir -p "$DIR/backend" "$DIR/frontend/public" "$DIR/logs"
cd "$DIR/backend"

command -v node >/dev/null || { echo "node belum ada di Altare"; exit 1; }
command -v ffmpeg >/dev/null || apt-get update && apt-get install -y --no-install-recommends ffmpeg ca-certificates curl python3 python3-venv unzip
python3 -m venv "$DIR/venv" 2>/dev/null || true
"$DIR/venv/bin/pip" install --no-cache-dir -U "yt-dlp[default]" "ytmusicapi==1.12.5"
ln -sf "$DIR/venv/bin/yt-dlp" /usr/local/bin/yt-dlp

# PO token provider bgutil (localhost saja, jangan diekspos publik)
if [ ! -d "$DIR/bgutil" ]; then
  curl -fsSL https://github.com/Brainicism/bgutil-ytdlp-pot-provider/releases/download/2.0.2/bgutil-ytdlp-pot-provider.zip -o /tmp/bgutil.zip
  mkdir -p "$DIR/yt-dlp-plugins"
  cp /tmp/bgutil.zip "$DIR/yt-dlp-plugins/bgutil-ytdlp-pot-provider.zip"
fi
npm install --omit=dev --ignore-scripts
echo "install selesai: $(node --version) $(yt-dlp --version)"
