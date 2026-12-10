import { fileURLToPath, URL } from 'node:url'

import { defineConfig, loadEnv } from 'vite'
import vue from '@vitejs/plugin-vue'
import vueDevTools from 'vite-plugin-vue-devtools'
import tailwindcss from '@tailwindcss/vite'

// https://vite.dev/config/
export default defineConfig(({ mode }) => ({
  plugins: [
    vue(),
    ...(mode === 'development' || mode === 'mock' ? [vueDevTools()] : []),
    tailwindcss(),
  ],
  define: {
    'import.meta.env.VITE_API_MOCKING': JSON.stringify(
      mode === 'mock' ? 'true' : (loadEnv(mode, process.cwd()).VITE_API_MOCKING ?? 'false'),
    ),
  },
  resolve: {
    alias: {
      '@': fileURLToPath(new URL('./src', import.meta.url)),
    },
  },
  server: {
    proxy: {
      '/api': 'http://localhost:8080',
    },
  },
}))
