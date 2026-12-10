import { createApp } from 'vue'
import { createPinia } from 'pinia'

import App from './App.vue'
import router from './router'
import './assets/main.css'

const app = createApp(App)

app.use(createPinia())

async function bootstrap() {
  if (import.meta.env.DEV && import.meta.env.VITE_API_MOCKING === 'true') {
    const { worker } = await import('./mocks/browser')
    await worker.start({
      serviceWorker: { url: `${import.meta.env.BASE_URL}mockServiceWorker.js` },
      onUnhandledRequest(request, print) {
        if (new URL(request.url).pathname.startsWith('/api/')) print.error()
      },
    })
  }
  // 라우터는 붙이는 순간 첫 이동을 시작하고, 사이트 진입이 GET /me를 부른다. 가짜 응답이 먼저 떠 있어야 한다.
  app.use(router)
  app.mount('#app')
}

void bootstrap()
