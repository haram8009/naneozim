import { inject, onScopeDispose, provide, ref, watch, type InjectionKey } from 'vue'
import { useRoute } from 'vue-router'
import { ApiError } from '@/api/client'
import { useToastStore } from '@/stores/useToastStore'

const key: InjectionKey<(error: ApiError) => void> = Symbol('tripOffline')

/**
 * 아래 탭이 있는 레이아웃(TripLayout)이 부른다. `offline`이 참이면 화면 대신 연결 안내를 그린다(#348).
 * `retry`는 화면을 다시 그려 처음부터 부르게 한다. 또 실패하면 눌린 것을 토스트로 알린다.
 * 기기가 다시 연결되거나, 앱으로 돌아오거나, 다른 화면으로 옮기면 저절로 다시 부른다(ADR 0005).
 */
export function provideTripOffline() {
  const offline = ref(false)
  let retried = false
  const route = useRoute()
  const toast = useToastStore()

  provide(key, (error) => {
    offline.value = true
    if (retried) toast.show(error.message)
    retried = false
  })
  watch(
    () => route.fullPath,
    () => {
      offline.value = false
      retried = false
    },
  )
  const reopen = () => {
    if (document.visibilityState !== 'hidden') offline.value = false
  }
  window.addEventListener('online', reopen)
  document.addEventListener('visibilitychange', reopen)
  onScopeDispose(() => {
    window.removeEventListener('online', reopen)
    document.removeEventListener('visibilitychange', reopen)
  })

  function retry() {
    retried = true
    offline.value = false
  }
  return { offline, retry }
}

/**
 * 화면을 처음 불러오다 연결이 끊겼으면 연결 안내로 바꾸고 true를 준다. 서버가 답한 오류이거나
 * 아래 탭이 없는 화면이면 false이고, 부르는 쪽이 평소처럼 처리한다.
 */
export function useTripOffline() {
  const show = inject(key, null)
  return function showOffline(error: unknown): boolean {
    if (!show || !(error instanceof ApiError) || error.status !== 0) return false
    show(error)
    return true
  }
}
