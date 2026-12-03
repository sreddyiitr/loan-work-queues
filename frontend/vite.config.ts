import { federation } from '@module-federation/vite';
import react from '@vitejs/plugin-react';
import { defineConfig } from 'vitest/config';

export default defineConfig({
  // Relative, so that a host on another origin loads chunks and styles from here
  base: './',
  plugins: [
    react(),
    // Tests import the component directly
    ...(process.env.VITEST
      ? []
      : federation({
          name: 'queueAdmin',
          filename: 'remoteEntry.js',
          exposes: { './QueueAdminApp': './src/app/QueueAdminApp.tsx' },
          shared: { react: { singleton: true }, 'react-dom': { singleton: true } },
          dts: false,
        })),
  ],
  build: { target: 'esnext' },
  server: { port: 5173, strictPort: true, proxy: { '/api': 'http://localhost:8080' } },
  preview: { port: 5173, strictPort: true },
  test: {
    environment: 'jsdom',
    env: { TZ: 'America/Chicago' }, // dates are entered in local time
    include: ['src/**/*.test.{ts,tsx}'],
    setupFiles: ['src/test-setup.ts'],
    coverage: {
      provider: 'v8',
      include: ['src/**/*.{ts,tsx}'],
      // Only the standalone entry, tests and type-only files (plan 004, section 5)
      exclude: ['src/main.tsx', 'src/test-*.ts', 'src/**/*.test.{ts,tsx}', 'src/api/types.ts'],
      reporter: ['text-summary', 'html'],
      thresholds: { statements: 90, branches: 90 },
    },
  },
});
