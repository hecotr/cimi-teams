import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'
import { viteSingleFile } from 'vite-plugin-singlefile'
import { mark } from './tests/audit/control-ids.mjs'

export default defineConfig({
  base: './',
  plugins: [
    process.env.CIMI_CONTROL_IDS === '1' && { name: 'control-id', enforce: 'pre', transform: mark },
    react(),
    viteSingleFile(),
  ],
  build: { reportCompressedSize: true, chunkSizeWarningLimit: 1600 },
  server: { port: 5185, strictPort: true, hmr: false },
})
