// Astro UI ringan: hasil build statis masuk ke ../public,
// disajikan Express (api/index.js) dan Vercel apa adanya.
import { defineConfig } from 'astro/config';

export default defineConfig({
  outDir: '../public',
  build: { inlineStylesheets: 'always' },
});
