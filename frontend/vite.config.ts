import react from '@vitejs/plugin-react';
import { defineConfig } from 'vitest/config';

export default defineConfig({
  plugins: [react()],
  server: {
    port: 5173,
    strictPort: true,
    // The browser only talks to this server. It passes /api on to the gateway,
    // so browser and API have the same address, as in production.
    proxy: { '/api': 'http://localhost:8080' },
  },
  test: {
    environment: 'jsdom',
    setupFiles: './src/test-setup.ts',
    reporters: ['default', 'junit'],
    outputFile: { junit: './reports/TEST-frontend.xml' },
  },
});
