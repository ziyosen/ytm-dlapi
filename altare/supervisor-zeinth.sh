#!/bin/sh
# Supervisor Zeinth Music di Altare: bgutil :4416 + backend :3006 +
# frontend :3005 + quick tunnel backend. Dipanggil dari supervisor utama
# /opt/zain/supervisor.sh atau manual:
#   nohup /opt/zeinth/supervisor-zeinth.sh >>/opt/zeinth/logs/supervisor.log 2>&1 &
# Sandbox restart = semua proses mati; nyalakan lagi manual (tanpa systemd).
# PID file dipakai (pgrep tunnel terbukti tidak terlihat dari supervisor
# proot dan menyebabkan tunnel spawn berulang + 429 provisioning).
DIR=/opt/zeinth
export PATH=/opt/node/bin:$PATH
export PORT=3006 TRUST_PROXY=1 NODE_ENV=production
export YTDLP_PLUGIN_DIRS="$DIR/yt-dlp-plugins"
# TANPA YTDLP_COOKIES: cookie Bos hanya di Railway, tidak disalin ke Altare.
unset YTDLP_COOKIES YTDLP_COOKIES_FILE SABR_PLUGIN
mkdir -p "$DIR/logs" "$DIR/run"

hidup() { # $1 = nama pidfile
  pid=$(cat "$DIR/run/$1.pid" 2>/dev/null || true)
  [ -n "$pid" ] && kill -0 "$pid" 2>/dev/null
}
jalan_pola() { pgrep -f "$1" >/dev/null 2>&1; }

tunnel_terakhir=0
while true; do
  if ! hidup bgutil && ! jalan_pola "bgutil/server/build/main.js"; then
    (cd "$DIR/bgutil/server" && nohup node build/main.js --host 127.0.0.1 --port 4416 \
      >>"$DIR/logs/bgutil.log" 2>&1 & echo $! > "$DIR/run/bgutil.pid")
    echo "$(date -Is) bgutil zeinth dinyalakan"
  fi
  if ! hidup backend && ! jalan_pola "node /opt/zeinth/backend/index.js"; then
    (cd "$DIR/backend" && nohup node /opt/zeinth/backend/index.js \
      >>"$DIR/logs/backend.log" 2>&1 & echo $! > "$DIR/run/backend.pid")
    echo "$(date -Is) backend zeinth dinyalakan"
  fi
  if ! hidup frontend && ! jalan_pola "node /opt/zeinth/frontend/server.js"; then
    (cd "$DIR/frontend" && PORT=3005 ZEINTH_API=https://zeinth-music-production.up.railway.app \
      ZEINTH_API_ALT=http://127.0.0.1:3006 \
      nohup node /opt/zeinth/frontend/server.js >>"$DIR/logs/frontend.log" 2>&1 & echo $! > "$DIR/run/frontend.pid")
    echo "$(date -Is) frontend zeinth dinyalakan"
  fi
  if ! hidup tunnel; then
    kini=$(date +%s)
    # Backoff 120 detik: quick tunnel 429 provisioning jangan dibakar.
    if [ $((kini - tunnel_terakhir)) -ge 120 ]; then
      tunnel_terakhir=$kini
      offset=$(wc -c < "$DIR/logs/quick-tunnel.log" 2>/dev/null || echo 0)
      nohup cloudflared tunnel --no-autoupdate --url http://127.0.0.1:3006 \
        >>"$DIR/logs/quick-tunnel.log" 2>&1 &
      echo $! > "$DIR/run/tunnel.pid"
      echo "$(date -Is) quick tunnel backend dinyalakan"
      sleep 8
      url=$(tail -c +$((offset + 1)) "$DIR/logs/quick-tunnel.log" 2>/dev/null \
        | grep -oE 'https://[a-z0-9-]+\.trycloudflare\.com' | tail -1 || true)
      if [ -n "$url" ]; then echo "$url" > "$DIR/altare-url.txt"; fi
    fi
  fi
  sleep 10
done
