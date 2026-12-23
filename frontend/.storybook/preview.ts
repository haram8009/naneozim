import { setup, type Preview } from '@storybook/vue3-vite'
import { createPinia } from 'pinia'
import { createMemoryHistory, createRouter } from 'vue-router'
import '@fontsource-variable/noto-sans-kr/index.css'
import '../src/assets/main.css'

// RouterLink를 쓰는 컴포넌트(아래 탭 등)를 위한 이름만 있는 라우터. 화면은 그리지 않는다.
const empty = { render: () => null }
const router = createRouter({
  history: createMemoryHistory(),
  routes: [
    { path: '/', name: 'entry', component: empty },
    { path: '/trips/:tripId', name: 'trip-home', component: empty },
    { path: '/trips/:tripId/menu/guide/install', name: 'install-guide', component: empty },
    { path: '/trips/:tripId/menu/members/host', name: 'host-transfer', component: empty },
    { path: '/trips/:tripId/my-items', name: 'my-items', component: empty },
    { path: '/trips/:tripId/my-items/baggage', name: 'baggage', component: empty },
    { path: '/trips/:tripId/my-items/:itemId', name: 'my-item-edit', component: empty },
    { path: '/trips/:tripId/expenses', name: 'expenses', component: empty },
    { path: '/trips/:tripId/members/:memberId', name: 'member-items', component: empty },
    { path: '/trips/:tripId/shared-items/new', name: 'shared-item-create', component: empty },
    { path: '/trips/:tripId/shared-items/:itemId', name: 'shared-item-edit', component: empty },
  ],
})

setup((app) => {
  app.use(createPinia())
  app.use(router)
})

const preview: Preview = { parameters: { layout: 'fullscreen' } }

export default preview
