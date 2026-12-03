import { federation } from '@module-federation/vite';
import react from '@vitejs/plugin-react';
import { defineConfig } from 'vite';

/** Minimal host that loads the built remote from port 5173 (004 AC-1). Not a product. */
export default defineConfig({
  root: import.meta.dirname,
  plugins: [
    react(),
    federation({
      name: 'testHost',
      remotes: {
        queueAdmin: { type: 'module', name: 'queueAdmin', entry: 'http://localhost:5173/remoteEntry.js' },
      },
      shared: { react: { singleton: true }, 'react-dom': { singleton: true } },
      dts: false,
    }),
  ],
  build: { target: 'esnext' },
  server: { port: 5174, strictPort: true, proxy: { '/api': 'http://localhost:8080' } },
});
