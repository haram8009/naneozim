import { createRouter, createWebHistory, type RouterHistory } from 'vue-router'
import { pageTitle } from '@/composables/useDocumentTitle'
import { useToastStore } from '@/stores/useToastStore'
import { enterSite } from './enterSite'

declare module 'vue-router' {
  interface RouteMeta {
    /** 아래 탭이 있는 화면. 토스트를 탭 위로 올린다. */
    tabBar?: boolean
    /** 방이나 짐이 달라지면 편집 폼을 새로 연다(#149). */
    itemEditor?: boolean
    /** 탭 제목의 화면 이름. 없으면 서비스 이름만 단다(log 12/15 '탭 제목'). */
    title?: string
  }
}

export function createAppRouter(history: RouterHistory) {
  const router = createRouter({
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
        meta: { title: '새 여행방' },
        component: () => import('@/pages/TripCreateView.vue'),
      },
      {
        path: '/trips/:tripId(\\d+)',
        component: () => import('@/layouts/TripLayout.vue'),
        meta: { tabBar: true },
        children: [
          {
            path: '',
            name: 'trip-home',
            meta: { title: '여행방' },
            component: () => import('@/pages/TripHomeView.vue'),
          },
          {
            path: 'my-items',
            name: 'my-items',
            meta: { title: '내 짐' },
            component: () => import('@/pages/MyItemsView.vue'),
          },
          {
            path: 'expenses',
            name: 'expenses',
            meta: { title: '경비' },
            component: () => import('@/pages/ExpensesView.vue'),
          },
        ],
      },
      {
        path: '/trips/:tripId(\\d+)/manage',
        name: 'trip-manage',
        meta: { title: '여행방 관리' },
        component: () => import('@/pages/TripManageView.vue'),
      },
      {
        path: '/trips/:tripId(\\d+)/manage/host',
        name: 'host-transfer',
        meta: { title: '방장 넘기기' },
        component: () => import('@/pages/HostTransferView.vue'),
      },
      {
        // 여행방 관리에서 가는, 아직 화면이 없는 곳. 제목은 화면이 정한다.
        path: '/trips/:tripId(\\d+)/manage/:section(trip|trips|account)',
        name: 'trip-coming-soon',
        component: () => import('@/pages/ComingSoonView.vue'),
      },
      {
        path: '/trips/:tripId(\\d+)/my-items/new',
        name: 'my-item-create',
        meta: { title: '짐 추가' },
        component: () => import('@/pages/MyItemCreateView.vue'),
      },
      {
        path: '/trips/:tripId(\\d+)/my-items/baggage',
        name: 'baggage',
        meta: { title: '수하물 허용량' },
        component: () => import('@/pages/BaggageView.vue'),
      },
      {
        path: '/trips/:tripId(\\d+)/my-items/:itemId(\\d+)',
        name: 'my-item-edit',
        meta: { title: '짐 수정', itemEditor: true },
        component: () => import('@/pages/MyItemEditView.vue'),
      },
      {
        path: '/trips/:tripId(\\d+)/members/:memberId(\\d+)',
        name: 'member-items',
        component: () => import('@/pages/MemberItemsView.vue'),
      },
      {
        path: '/trips/:tripId(\\d+)/shared-items/new',
        name: 'shared-item-create',
        meta: { title: '공용 짐 추가' },
        component: () => import('@/pages/SharedItemCreateView.vue'),
      },
      {
        path: '/trips/:tripId(\\d+)/shared-items/:itemId(\\d+)',
        name: 'shared-item-edit',
        meta: { title: '공용 짐 수정', itemEditor: true },
        component: () => import('@/pages/SharedItemEditView.vue'),
      },
      {
        path: '/invites/:token',
        name: 'invite-preview',
        meta: { title: '여행방 초대' },
        component: () => import('@/pages/InvitePreviewView.vue'),
      },
      {
        path: '/invites/:token/name',
        name: 'invite-name',
        meta: { title: '이름 입력' },
        component: () => import('@/pages/InviteNameView.vue'),
      },
      {
        path: '/privacy',
        name: 'privacy',
        meta: { title: '개인정보 처리방침' },
        component: () => import('@/pages/PrivacyView.vue'),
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
  // 화면마다 탭 제목을 바꾼다. 불러온 값으로 정하는 제목은 화면이 useDocumentTitle로 덮는다.
  router.afterEach((to, _from, failure) => {
    if (!failure) document.title = pageTitle(to.meta.title)
  })
  return router
}

export default createAppRouter(createWebHistory(import.meta.env.BASE_URL))
