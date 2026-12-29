import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'
import { viteSingleFile } from 'vite-plugin-singlefile'
export default defineConfig({
  base: './',
  plugins: [react(), viteSingleFile()],
  build: { reportCompressedSize: true, chunkSizeWarningLimit: 1600 },
  server: { port: 5185, strictPort: true, hmr: false },
})
