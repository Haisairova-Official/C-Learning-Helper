import { fileURLToPath } from 'node:url';
import { defineConfig } from 'vite';
import vue from '@vitejs/plugin-vue';
const demo = process.env.CASSIST_OFFLINE_DEMO === '1';
export default defineConfig({
  define: { __CLASSROOM_DEMO__: JSON.stringify(demo) },
  resolve: { alias: {
    '@classroom-api': fileURLToPath(new URL(demo ? './src/api/mock.ts' : './src/api/real.ts', import.meta.url)),
  } },
  plugins: [vue(), {
    name: 'classroom-demo-marker',
    transformIndexHtml: html => demo
      ? html.replace('<head>', '<head><meta name="cassist-mode" content="demo">') : html,
  }],
  server: { host: '0.0.0.0', port: 5173, strictPort: true, proxy: demo ? undefined : { '/api': 'http://127.0.0.1:8080' } },
  build: { outDir: demo ? 'dist-test' : 'dist', target: 'es2022', chunkSizeWarningLimit: 1800 },
});
