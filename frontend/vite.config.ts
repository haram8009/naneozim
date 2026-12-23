import { readFileSync } from 'node:fs'
import { fileURLToPath, URL } from 'node:url'

import { defineConfig, loadEnv, type Plugin } from 'vite'
import vue from '@vitejs/plugin-vue'
import vueDevTools from 'vite-plugin-vue-devtools'
import tailwindcss from '@tailwindcss/vite'

/**
 * MSW 워커를 개발 서버에서만 사이트 맨 위 주소로 내려 준다. 워커가 화면 전체를 받으려면 `/`에 있어야 한다.
 * `public/`에 두면 운영 빌드에도 복사되므로 `msw/`에 두고 빌드에서는 건드리지 않는다(#217).
 */
function mswWorker(): Plugin {
  const file = fileURLToPath(new URL('./msw/mockServiceWorker.js', import.meta.url))
  return {
    name: 'naneozim:msw-worker',
    apply: 'serve',
    configureServer(server) {
      // src/main.ts가 등록하는 주소(`${BASE_URL}mockServiceWorker.js`)와 맞춘다
      server.middlewares.use(`${server.config.base}mockServiceWorker.js`, (_req, res) => {
        res.setHeader('Content-Type', 'text/javascript')
        res.end(readFileSync(file))
      })
    },
  }
}

// https://vite.dev/config/
export default defineConfig(({ mode }) => ({
  plugins: [
    vue(),
    ...(mode === 'development' || mode === 'mock' ? [vueDevTools()] : []),
    tailwindcss(),
    mswWorker(),
  ],
  define: {
    'import.meta.env.VITE_API_MOCKING': JSON.stringify(
      mode === 'packing-scenarios'
        ? 'false'
        : mode === 'mock'
          ? 'true'
          : (loadEnv(mode, process.cwd()).VITE_API_MOCKING ?? 'false'),
    ),
  },
  resolve: {
    alias: {
      '@': fileURLToPath(new URL('./src', import.meta.url)),
    },
  },
  server: {
    proxy: {
      '/api': mode === 'packing-scenarios' ? 'http://127.0.0.1:18159' : 'http://localhost:8080',
    },
  },
}))
