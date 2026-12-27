# Railway: satu service musik terpisah. Node 24 = JS runtime untuk yt-dlp,
# ffmpeg hanya fallback/remux (format audio asli diprioritaskan).
FROM node:24-bookworm-slim
RUN apt-get update && apt-get install -y --no-install-recommends ffmpeg ca-certificates curl \
 && curl -fsSL https://github.com/yt-dlp/yt-dlp/releases/latest/download/yt-dlp_linux -o /usr/local/bin/yt-dlp \
 && chmod 755 /usr/local/bin/yt-dlp \
 && apt-get purge -y curl && apt-get autoremove -y && rm -rf /var/lib/apt/lists/*
WORKDIR /app
COPY package.json ./
RUN npm install --omit=dev --ignore-scripts
COPY api ./api
COPY public ./public
COPY index.js ./
ENV NODE_ENV=production TRUST_PROXY=1
EXPOSE 3000
CMD ["node", "index.js"]
