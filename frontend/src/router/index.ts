import {
  createRouter,
  createWebHistory,
  type NavigationGuardWithThis,
  type RouterHistory,
} from 'vue-router'
import { pageTitle } from '@/composables/useDocumentTitle'
import { useToastStore } from '@/stores/useToastStore'
import { endDemo, startDemo } from '@/utils/betaDemo'
import { enterSite } from './enterSite'
import { oldPrivacyVersions } from '@/pages/privacy-versions'

declare module 'vue-router' {
  interface RouteMeta {
    /** 아래 탭이 있는 화면. 토스트를 탭 위로 올린다. */
    tabBar?: boolean
    /** 아래에 고정 버튼이 있고 그 버튼을 토스트와 함께 쓰는 화면. 토스트를 버튼 위로 올린다(#430). */
    toastAboveAction?: boolean
    /** 폼 화면. 방이나 짐, 초대가 달라지면 앞의 입력과 저장 중 상태를 남기지 않게 새로 연다(#149, #797). */
    form?: boolean
    /** 탭 제목의 화면 이름. 없으면 서비스 이름만 단다(log 12/15 '탭 제목'). */
    title?: string
  }
}

/** 여행방 공개 ID(ADR 0009). 옛 숫자 주소(`/trips/37`)는 맞지 않아 아래 '없는 주소'로 간다. */
const TRIP = '/trips/:tripId([A-Za-z0-9_-]{12})'

/**
 * 입구가 고르는 화면(소개·접속 오류). 새로고침이나 바로 열기(앞 화면 없음)는 입구부터 다시 고른다.
 * 입구가 보냈거나 다른 화면에서 뒤로 왔으면 그대로 보인다.
 */
const onlyThroughEntry: NavigationGuardWithThis<undefined> = (to, from) =>
  to.redirectedFrom || from.matched.length > 0 ? true : { name: 'entry' }

/** 탈퇴를 마친 사람만 보는 화면. 새로고침이나 뒤로·앞으로 오면 입구부터 다시 고른다. */
const onlyAfterWithdrawal: NavigationGuardWithThis<undefined> = (_to, from) =>
  from.name === 'withdraw' ? true : { name: 'entry' }

/** 모의 선택을 남기는 화면. 입구는 로그인 실패(`?loginError`)를 만들기로 돌릴 때만 흐름이다. */
const DEMO_FLOW = new Set<unknown>(['beta-demo', 'trip-create'])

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
        path: '/intro/install',
        name: 'intro-install',
        meta: { title: '홈 화면에 추가' },
        component: () => import('@/pages/InstallGuideView.vue'),
      },
      {
        path: '/intro',
        name: 'intro',
        meta: { title: '서비스 안내' },
        beforeEnter: onlyThroughEntry,
        component: () => import('@/pages/IntroView.vue'),
      },
      {
        path: `${TRIP}/menu/guide`,
        name: 'trip-guide',
        // 토스트는 카카오톡에서 여는 외부 브라우저 안내의 버튼 위로 올린다.
        meta: { title: '서비스 안내', toastAboveAction: true },
        component: () => import('@/pages/ServiceGuideView.vue'),
      },
      {
        path: `${TRIP}/menu/guide/intro`,
        name: 'trip-intro',
        meta: { title: '나너짐 소개' },
        component: () => import('@/pages/IntroView.vue'),
      },
      {
        path: `${TRIP}/menu/guide/install`,
        name: 'install-guide',
        meta: { title: '홈 화면에 추가' },
        component: () => import('@/pages/InstallGuideView.vue'),
      },
      {
        path: '/entry-error',
        name: 'entry-error',
        beforeEnter: onlyThroughEntry,
        meta: { title: '연결 확인' },
        component: () => import('@/pages/EntryErrorView.vue'),
      },
      {
        // 모의 시작 경로. 화면 없이 모의 선택을 남기고 만들기로 보낸다(#339).
        path: '/beta/demo',
        name: 'beta-demo',
        component: { render: () => null },
        beforeEnter: () => {
          startDemo()
          return { name: 'trip-create' }
        },
      },
      {
        // 방에 묶이지 않은 내 여행. 방을 나가거나 내보내진 사람이 온다(#430). 방 안에서는 my-trips로 연다.
        path: '/trips',
        name: 'trips',
        meta: { title: '내 여행', toastAboveAction: true },
        component: () => import('@/pages/MyTripsView.vue'),
      },
      {
        // 방에 묶이지 않은 내 계정. 참여 중인 여행방이 없어도 탈퇴할 수 있게 한다(#472). 방 안에서는 my-account로 연다.
        path: '/account',
        name: 'account',
        meta: { title: '내 계정' },
        component: () => import('@/pages/MyAccountView.vue'),
      },
      {
        path: '/account/ai',
        name: 'ai-settings',
        meta: { title: 'AI 전송 설정' },
        component: () => import('@/pages/AiSettingsView.vue'),
      },
      {
        path: '/account/usage',
        name: 'usage-settings',
        meta: { title: '이용 분석 설정' },
        component: () => import('@/pages/UsageSettingsView.vue'),
      },
      {
        path: '/account/withdraw',
        name: 'withdraw',
        meta: { title: '회원 탈퇴', toastAboveAction: true },
        component: () => import('@/pages/WithdrawView.vue'),
      },
      {
        path: '/account/withdrawn',
        name: 'withdrawn',
        beforeEnter: onlyAfterWithdrawal,
        meta: { title: '탈퇴 완료' },
        component: () => import('@/pages/WithdrawnView.vue'),
      },
      {
        path: '/trips/new',
        name: 'trip-create',
        meta: { title: '새 여행방' },
        component: () => import('@/pages/TripCreateView.vue'),
      },
      {
        path: TRIP,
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
          {
            path: 'my-info',
            name: 'my-info',
            meta: { title: '내 정보' },
            component: () => import('@/pages/MyInfoView.vue'),
          },
        ],
      },
      {
        // 없앤 메뉴 시트(#626). 시트가 떠 있던 홈으로 보낸다.
        path: `${TRIP}/menu`,
        redirect: (to) => ({ name: 'trip-home', params: { tripId: to.params.tripId } }),
      },
      {
        // 없앤 여행방 관리(#417)와 멤버 관리(#626) 화면. 열어 둔 탭이나 저장한 주소는 방 정보로 보낸다.
        path: `${TRIP}/manage/:rest(.*)*`,
        redirect: (to) => ({ name: 'trip-info', params: { tripId: to.params.tripId } }),
      },
      {
        path: `${TRIP}/menu/members`,
        redirect: (to) => ({ name: 'trip-info', params: { tripId: to.params.tripId } }),
      },
      {
        path: `${TRIP}/menu/account`,
        name: 'my-account',
        meta: { title: '내 계정' },
        component: () => import('@/pages/MyAccountView.vue'),
      },
      {
        path: `${TRIP}/menu/account/ai`,
        name: 'my-ai-settings',
        meta: { title: 'AI 전송 설정' },
        component: () => import('@/pages/AiSettingsView.vue'),
      },
      {
        path: `${TRIP}/menu/account/usage`,
        name: 'my-usage-settings',
        meta: { title: '이용 분석 설정' },
        component: () => import('@/pages/UsageSettingsView.vue'),
      },
      {
        path: `${TRIP}/menu/trips`,
        name: 'my-trips',
        meta: { title: '내 여행', toastAboveAction: true },
        component: () => import('@/pages/MyTripsView.vue'),
      },
      {
        path: `${TRIP}/menu/favorites`,
        name: 'favorite-items',
        meta: { title: '자주 챙기는 짐' },
        component: () => import('@/pages/FavoriteItemsView.vue'),
      },
      {
        path: `${TRIP}/menu/favorites/add`,
        name: 'favorite-copy',
        meta: { title: '이번 여행에 추가' },
        component: () => import('@/pages/FavoriteCopyView.vue'),
      },
      {
        path: `${TRIP}/menu/info`,
        name: 'trip-info',
        meta: { title: '방 정보' },
        component: () => import('@/pages/TripInfoView.vue'),
      },
      {
        path: `${TRIP}/menu/info/edit`,
        name: 'trip-edit',
        meta: { title: '여행 정보 수정', toastAboveAction: true, form: true },
        component: () => import('@/pages/TripEditView.vue'),
      },
      {
        path: `${TRIP}/menu/members/host`,
        name: 'host-transfer',
        meta: { title: '방장 넘기기', form: true },
        component: () => import('@/pages/HostTransferView.vue'),
      },
      {
        path: `${TRIP}/my-items/new`,
        name: 'my-item-create',
        meta: { title: '짐 추가', form: true },
        component: () => import('@/pages/MyItemCreateView.vue'),
      },
      {
        path: `${TRIP}/my-items/baggage`,
        name: 'baggage',
        meta: { title: '수하물 허용량', form: true },
        component: () => import('@/pages/BaggageView.vue'),
      },
      {
        path: `${TRIP}/my-items/:itemId(\\d+)`,
        name: 'my-item-edit',
        meta: { title: '짐 수정', form: true },
        component: () => import('@/pages/MyItemEditView.vue'),
      },
      {
        path: `${TRIP}/members/:memberId(\\d+)`,
        name: 'member-items',
        component: () => import('@/pages/MemberItemsView.vue'),
      },
      {
        path: `${TRIP}/shared-items/new`,
        name: 'shared-item-create',
        meta: { title: '공용 짐 추가', form: true },
        component: () => import('@/pages/SharedItemCreateView.vue'),
      },
      {
        path: `${TRIP}/shared-items/:itemId(\\d+)`,
        name: 'shared-item-edit',
        meta: { title: '공용 짐 수정', form: true },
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
        meta: { title: '이름 입력', form: true },
        component: () => import('@/pages/InviteNameView.vue'),
      },
      {
        path: '/feedback',
        name: 'feedback',
        meta: { title: '의견 보내기' },
        component: () => import('@/pages/FeedbackView.vue'),
      },
      {
        path: '/privacy',
        name: 'privacy',
        meta: { title: '개인정보 처리방침' },
        component: () => import('@/pages/PrivacyView.vue'),
      },
      {
        path: `/privacy/:version(${oldPrivacyVersions.map((v) => v.version).join('|')})`,
        name: 'privacy-old',
        props: true,
        meta: { title: '이전 개인정보 처리방침' },
        component: () => import('@/pages/PrivacyOldView.vue'),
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
  // 만들기 흐름(모의 시작 경로 · 만들기 · 로그인 실패로 거치는 입구)을 떠나면 모의 선택을 지운다(#339, log 12/22).
  // 카카오 로그인에서 돌아온 첫 이동도 여기를 지난다. 취소는 만들기로, 실패는 `/?loginError`로 와서 남는다.
  router.beforeEach((to) => {
    const loginFailed = to.name === 'entry' && 'loginError' in to.query
    if (!loginFailed && !DEMO_FLOW.has(to.name)) endDemo()
  })
  // 화면마다 탭 제목을 바꾼다. 불러온 값으로 정하는 제목은 화면이 useDocumentTitle로 덮는다.
  router.afterEach((to, _from, failure) => {
    if (!failure) document.title = pageTitle(to.meta.title)
  })
  return router
}

export default createAppRouter(createWebHistory(import.meta.env.BASE_URL))
