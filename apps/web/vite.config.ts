import react from '@vitejs/plugin-react';
import { defineConfig } from 'vitest/config';

// The Java API (services/api) listens on 8091. In development the browser talks only to Vite,
// which forwards /api/* there: same origin, so no CORS (like a NestJS app behind a reverse proxy).
const API = process.env.API_URL ?? 'http://127.0.0.1:8091';

export default defineConfig({
  plugins: [react()],
  server: {
    host: '127.0.0.1', // like the API and the gateway: this machine only
    port: 5174, // not ai-harness-lab's 5173: both can run
    strictPort: true,
    proxy: {
      '/api': { target: API, rewrite: (path) => path.replace(/^\/api/, '') },
    },
  },
  test: {
    name: 'web',
    environment: 'jsdom',
    include: ['src/**/*.test.{ts,tsx}', 'scripts/**/*.test.ts'],
    setupFiles: ['src/test/setup.ts'],
  },
});
