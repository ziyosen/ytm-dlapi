# Railway: satu service musik terpisah. Node 24 = JS runtime untuk yt-dlp,
# ffmpeg hanya fallback/remux (format audio asli diprioritaskan).
# PO token provider bgutil jalan di container yang sama, localhost saja
# (tanpa auth, jangan pernah diekspos publik).
# SABR fallback: yt-dlp-sabr-googlevideo 0.1.0 (MIT) + YouTube.js/BgUtils/
# googlevideo (MIT) di Deno tanpa network permission; butuh Python >=3.13
# (Debian trixie) + Deno >=2.8. yt-dlp via pip supaya plugin satu env.
# Cookie tidak pernah masuk image/repo.
FROM brainicism/bgutil-ytdlp-pot-provider:2.0.2 AS potprovider

FROM node:24-trixie-slim
RUN apt-get update && apt-get install -y --no-install-recommends ffmpeg ca-certificates curl python3 python3-venv unzip \
 && python3 -m venv /opt/ytvenv \
 && /opt/ytvenv/bin/pip install --no-cache-dir -U "yt-dlp[default]" "yt-dlp-sabr-googlevideo==0.1.0" "ytmusicapi==1.12.5" \
 && ln -s /opt/ytvenv/bin/yt-dlp /usr/local/bin/yt-dlp \
 && curl -fsSL https://github.com/denoland/deno/releases/latest/download/deno-x86_64-unknown-linux-gnu.zip -o /tmp/deno.zip \
 && unzip -o /tmp/deno.zip -d /usr/local/bin && chmod 755 /usr/local/bin/deno && rm /tmp/deno.zip \
 && mkdir -p /app/yt-dlp-plugins \
 && curl -fsSL https://github.com/Brainicism/bgutil-ytdlp-pot-provider/releases/download/2.0.2/bgutil-ytdlp-pot-provider.zip -o /app/yt-dlp-plugins/bgutil-ytdlp-pot-provider.zip \
 && python3 --version && deno --version && yt-dlp --version \
 && apt-get purge -y curl unzip && apt-get autoremove -y && rm -rf /var/lib/apt/lists/*
COPY --from=potprovider /app /opt/bgutil
WORKDIR /app
COPY package.json ./
RUN npm install --omit=dev --ignore-scripts
COPY api ./api
COPY public ./public
COPY index.js ./
ENV NODE_ENV=production TRUST_PROXY=1 YTDLP_PLUGIN_DIRS=/app/yt-dlp-plugins SABR_PLUGIN=1
EXPOSE 3000
CMD ["sh", "-c", "node /opt/bgutil/build/main.js --host 127.0.0.1 --port 4416 & exec node index.js"]
