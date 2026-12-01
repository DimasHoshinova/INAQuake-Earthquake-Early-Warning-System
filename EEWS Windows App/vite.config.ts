import react from '@vitejs/plugin-react';
import { defineConfig } from 'vite';

// https://vite.dev/config/
export default defineConfig({
  plugins: [react()],
  clearScreen: false,
  server: {
    port: 5173,
    strictPort: true,
    watch: {
      // Prevent Vite from watching Rust build artifacts in src-tauri/target (fixes EBUSY on Windows)
      ignored: ['**/src-tauri/**'],
    },
  },
});
