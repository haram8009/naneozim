import { onScopeDispose } from 'vue'

/** 화면이 보이는 동안 다시 부르는 간격(ADR 0005). */
export const POLL_INTERVAL_MS = 5000

/**
 * 화면이 보이는 동안 load를 5초마다 부른다(ADR 0005). 탭이 숨으면 멈추고, 다시 보이면 바로 한 번
 * 부른 뒤 이어 간다. 화면을 떠나면(scope가 끝나면) 멈춘다. 첫 조회는 부르는 쪽이 한다.
 */
export function usePolling(load: () => unknown, intervalMs = POLL_INTERVAL_MS) {
  let timer: ReturnType<typeof setInterval> | undefined

  function stop() {
    clearInterval(timer)
    timer = undefined
  }
  function start() {
    stop()
    timer = setInterval(() => void load(), intervalMs)
  }
  function onVisibilityChange() {
    if (document.visibilityState === 'hidden') return stop()
    void load()
    start()
  }

  document.addEventListener('visibilitychange', onVisibilityChange)
  if (document.visibilityState !== 'hidden') start()
  onScopeDispose(() => {
    stop()
    document.removeEventListener('visibilitychange', onVisibilityChange)
  })
}
