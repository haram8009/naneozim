import { createRouter, createWebHistory, type RouterHistory } from 'vue-router'
import { enterSite } from './enterSite'

export function createAppRouter(history: RouterHistory) {
  return createRouter({
    history,
    routes: [
      {
        // 사이트 주소. 화면 없이 enterSite가 고른 곳으로 보낸다.
        path: '/',
        name: 'entry',
        component: { render: () => null },
        beforeEnter: enterSite,
      },
      {
        path: '/trips/new',
        name: 'trip-create',
        component: () => import('@/views/TripCreateView.vue'),
      },
      {
        path: '/trips/:tripId(\\d+)',
        name: 'trip-home',
        component: () => import('@/views/TripHomeView.vue'),
      },
      {
        path: '/invites/:token',
        name: 'invite-preview',
        component: () => import('@/views/InvitePreviewView.vue'),
      },
      { path: '/:pathMatch(.*)*', redirect: '/' },
    ],
  })
}

export default createAppRouter(createWebHistory(import.meta.env.BASE_URL))
