import { onScopeDispose, provide, ref } from 'vue'
import {
  isNavigationFailure,
  NavigationFailureType,
  useRouter,
  type RouteLocationNormalized,
} from 'vue-router'
import { openPage } from '@/router/openPage'
import { useToastStore } from '@/stores/useToastStore'
import { pollingPausedKey } from './usePolling'

const RETRY_MESSAGE = '잠시 후 다시 시도해 주세요.'
const REACH_TIMEOUT_MS = 3000

/** 앱을 새로 열 수 있는지. 끊긴 채 열면 홈 화면 앱은 새로고침도 없는 브라우저 오류 화면에 갇힌다. */
async function canReach(): Promise<boolean> {
  try {
    const { ok } = await fetch(import.meta.env.BASE_URL, {
      method: 'HEAD',
      cache: 'no-store',
      signal: AbortSignal.timeout(REACH_TIMEOUT_MS),
    })
    return ok
  } catch {
    return false
  }
}

/**
 * 화면 파일을 받지 못해 이동이 멈춘 것을 처리한다(#730). App이 한 번 부른다.
 * WebKit은 받지 못한 파일을 다시 요청하지 않으므로, 연결을 확인한 뒤 그 주소를 새로 연다.
 * 연결이 없으면 아래 탭이 있는 화면은 `offline`으로 안내하고, 나머지는 보던 화면을 두고 토스트로 알린다.
 */
export function useRouteLoadFailure() {
  const router = useRouter()
  const toast = useToastStore()
  const offline = ref(false)
  // 안내가 보던 화면을 덮는 동안 그 화면의 새로고침이 실패 토스트를 띄우지 않게 한다.
  provide(pollingPausedKey, offline)
  /** 마지막으로 시작한 이동. 라우터는 이미 버린 이동의 파일이 늦게 실패해도 알린다. */
  let latest: RouteLocationNormalized | null = null
  /** 열지 못한 이동. 그사이 다른 화면으로 옮기면 비워, 늦은 연결 확인이 화면을 바꾸지 않게 한다. */
  let failed: RouteLocationNormalized | null = null

  function close() {
    failed = null
    offline.value = false
  }

  /** 연결됐으면 열지 못한 화면을 새로 열고 true. 그사이 그만둔 이동이어도 더 할 일이 없으므로 true. */
  async function reopen(): Promise<boolean> {
    const target = failed
    if (!target) return true
    const reached = await canReach()
    if (failed !== target) return true
    if (reached) openPage(router.resolve(target.fullPath).href)
    return reached
  }

  async function retry() {
    if (!(await reopen())) toast.show(RETRY_MESSAGE)
  }

  const stopBefore = router.beforeEach((to) => {
    latest = to
  })
  const stopError = router.onError(async (_error, to) => {
    if (to !== latest) return
    failed = to
    // 첫 화면부터 받지 못했으면 새로 열어도 같은 곳이라 되풀이될 수 있다. 사람이 누를 때만 다시 연다.
    const started = router.currentRoute.value.matched.length > 0
    if (started && (await reopen())) return
    if (failed !== to) return
    // 보던 화면이 없으면 남겨 둘 것도 없으니 어느 화면이든 안내한다.
    if (to.meta.tabBar || !started) offline.value = true
    else {
      close()
      toast.show(RETRY_MESSAGE)
    }
  })
  const stopAfter = router.afterEach((_to, _from, failure) => {
    // 지금 화면을 다시 눌러 기다리던 이동을 그만두면 beforeEach 없이 여기로만 온다.
    if (failure && !isNavigationFailure(failure, NavigationFailureType.duplicated)) return
    latest = null
    close()
  })
  const reopenIfOffline = () => {
    if (offline.value && document.visibilityState !== 'hidden') void reopen()
  }
  window.addEventListener('online', reopenIfOffline)
  document.addEventListener('visibilitychange', reopenIfOffline)
  onScopeDispose(() => {
    stopBefore()
    stopError()
    stopAfter()
    window.removeEventListener('online', reopenIfOffline)
    document.removeEventListener('visibilitychange', reopenIfOffline)
  })

  return { offline, retry, close }
}
