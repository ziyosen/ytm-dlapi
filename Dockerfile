# Railway: satu service musik terpisah. Node 24 = JS runtime untuk yt-dlp,
# ffmpeg hanya fallback/remux (format audio asli diprioritaskan).
# PO token provider bgutil jalan di container yang sama, localhost saja
# (tanpa auth, jangan pernah diekspos publik). Tanpa cookie akun siapa pun.
FROM brainicism/bgutil-ytdlp-pot-provider:2.0.2 AS potprovider

FROM node:24-bookworm-slim
RUN apt-get update && apt-get install -y --no-install-recommends ffmpeg ca-certificates curl \
 && curl -fsSL https://github.com/yt-dlp/yt-dlp/releases/latest/download/yt-dlp_linux -o /usr/local/bin/yt-dlp \
 && chmod 755 /usr/local/bin/yt-dlp \
 && mkdir -p /app/yt-dlp-plugins \
 && curl -fsSL https://github.com/Brainicism/bgutil-ytdlp-pot-provider/releases/download/2.0.2/bgutil-ytdlp-pot-provider.zip -o /app/yt-dlp-plugins/bgutil-ytdlp-pot-provider.zip \
 && apt-get purge -y curl && apt-get autoremove -y && rm -rf /var/lib/apt/lists/*
COPY --from=potprovider /app /opt/bgutil
WORKDIR /app
COPY package.json ./
RUN npm install --omit=dev --ignore-scripts
COPY api ./api
COPY public ./public
COPY index.js ./
ENV NODE_ENV=production TRUST_PROXY=1 YTDLP_PLUGIN_DIRS=/app/yt-dlp-plugins
EXPOSE 3000
CMD ["sh", "-c", "node /opt/bgutil/build/main.js --host 127.0.0.1 --port 4416 & exec node index.js"]
