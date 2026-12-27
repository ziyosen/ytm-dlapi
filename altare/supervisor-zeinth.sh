#!/bin/sh
# Supervisor Zeinth Music di Altare: backend :3006 + frontend :3005 +
# quick tunnel backend. Dipanggil dari supervisor utama /opt/zain/supervisor.sh
# atau manual: nohup /opt/zeinth/supervisor-zeinth.sh >>/opt/zeinth/logs/supervisor.log 2>&1 &
# Sandbox restart = semua proses mati; nyalakan lagi manual (tanpa systemd).
DIR=/opt/zeinth
export PORT=3006 TRUST_PROXY=1 NODE_ENV=production
export YTDLP_PLUGIN_DIRS="$DIR/yt-dlp-plugins"
# TANPA YTDLP_COOKIES: cookie Bos hanya di Railway, tidak disalin ke Altare.
unset YTDLP_COOKIES YTDLP_COOKIES_FILE SABR_PLUGIN

jalan() { pgrep -f "$1" >/dev/null 2>&1; }

while true; do
  if ! jalan "node /opt/zeinth/backend/index.js"; then
    (cd "$DIR/backend" && nohup node /opt/zeinth/backend/index.js >>"$DIR/logs/backend.log" 2>&1 &)
    echo "$(date -Is) backend zeinth dinyalakan"
  fi
  if ! jalan "node /opt/zeinth/frontend/server.js"; then
    (cd "$DIR/frontend" && PORT=3005 ZEINTH_API=https://zeinth-music-production.up.railway.app \
      ZEINTH_API_ALT=http://127.0.0.1:3006 \
      nohup node /opt/zeinth/frontend/server.js >>"$DIR/logs/frontend.log" 2>&1 &)
    echo "$(date -Is) frontend zeinth dinyalakan"
  fi
  if ! jalan "cloudflared tunnel --url http://127.0.0.1:3006"; then
    nohup cloudflared tunnel --no-autoupdate --url http://127.0.0.1:3006 \
      >>"$DIR/logs/quick-tunnel.log" 2>&1 &
    echo "$(date -Is) quick tunnel backend dinyalakan"
    sleep 8
    grep -oE 'https://[a-z0-9-]+\.trycloudflare\.com' "$DIR/logs/quick-tunnel.log" | tail -1 > "$DIR/altare-url.txt" || true
  fi
  sleep 10
done
