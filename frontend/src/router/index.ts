import { createRouter, createWebHistory, type RouterHistory } from 'vue-router'
import { useToastStore } from '@/stores/useToastStore'
import { enterSite } from './enterSite'

declare module 'vue-router' {
  interface RouteMeta {
    /** 아래 탭이 있는 화면. 토스트를 탭 위로 올린다. */
    tabBar?: boolean
    /** 방이나 짐이 달라지면 편집 폼을 새로 연다(#149). */
    itemEditor?: boolean
  }
}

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
        component: () => import('@/layouts/TripLayout.vue'),
        meta: { tabBar: true },
        children: [
          { path: '', name: 'trip-home', component: () => import('@/views/TripHomeView.vue') },
          {
            path: 'my-items',
            name: 'my-items',
            component: () => import('@/views/MyItemsView.vue'),
          },
          {
            path: 'expenses',
            name: 'expenses',
            component: () => import('@/views/ExpensesView.vue'),
          },
        ],
      },
      {
        path: '/trips/:tripId(\\d+)/my-items/new',
        name: 'my-item-create',
        component: () => import('@/views/MyItemCreateView.vue'),
      },
      {
        path: '/trips/:tripId(\\d+)/my-items/baggage',
        name: 'baggage',
        component: () => import('@/views/BaggageView.vue'),
      },
      {
        path: '/trips/:tripId(\\d+)/my-items/:itemId(\\d+)',
        name: 'my-item-edit',
        meta: { itemEditor: true },
        component: () => import('@/views/MyItemEditView.vue'),
      },
      {
        path: '/trips/:tripId(\\d+)/members/:memberId(\\d+)',
        name: 'member-items',
        component: () => import('@/views/MemberItemsView.vue'),
      },
      {
        path: '/trips/:tripId(\\d+)/shared-items/new',
        name: 'shared-item-create',
        component: () => import('@/views/SharedItemCreateView.vue'),
      },
      {
        path: '/trips/:tripId(\\d+)/shared-items/:itemId(\\d+)',
        name: 'shared-item-edit',
        meta: { itemEditor: true },
        component: () => import('@/views/SharedItemEditView.vue'),
      },
      {
        path: '/invites/:token',
        name: 'invite-preview',
        component: () => import('@/views/InvitePreviewView.vue'),
      },
      {
        path: '/invites/:token/name',
        name: 'invite-name',
        component: () => import('@/views/InviteNameView.vue'),
      },
      {
        path: '/privacy',
        name: 'privacy',
        component: () => import('@/views/PrivacyView.vue'),
      },
      {
        // 없는 주소: 왜 다른 화면에 왔는지 알리고 입구가 다시 고르게 한다(log 12/15).
        path: '/:pathMatch(.*)*',
        redirect: () => {
          useToastStore().show('열 수 없는 주소예요.')
          return '/'
        },
      },
    ],
  })
}

export default createAppRouter(createWebHistory(import.meta.env.BASE_URL))
