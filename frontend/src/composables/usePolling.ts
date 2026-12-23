import {
  hasInjectionContext,
  inject,
  onScopeDispose,
  watch,
  type InjectionKey,
  type Ref,
} from 'vue'

/** 화면이 보이는 동안 다시 부르는 간격(ADR 0005). */
export const POLL_INTERVAL_MS = 5000

/** 참이면 화면이 연결 안내에 덮여 있다(#730). 그동안은 부르지 않고, 걷히면 바로 한 번 부른다. */
export const pollingPausedKey: InjectionKey<Ref<boolean>> = Symbol('pollingPaused')

/**
 * 화면이 보이는 동안 load를 5초마다 부른다(ADR 0005). 탭이 숨으면 멈추고, 다시 보이면 바로 한 번
 * 부른 뒤 이어 간다. 화면을 떠나면(scope가 끝나면) 멈춘다. 첫 조회는 부르는 쪽이 한다.
 * 앞 조회가 아직 끝나지 않았으면 5초 차례는 건너뛴다. 부르는 쪽이 마지막 조회의 응답만 쓰므로,
 * 느린 망에서 매번 새 조회가 앞 조회를 버려 화면이 멈춰 있지 않게 한다.
 * busy가 참이면(부르는 쪽이 따로 다시 부르는 중) 5초 차례를 건너뛴다. 탭 복귀 조회는 건너뛰지 않는다.
 */
export function usePolling(
  load: () => unknown,
  {
    intervalMs = POLL_INTERVAL_MS,
    busy = () => false,
  }: { intervalMs?: number; busy?: () => boolean } = {},
) {
  const paused = hasInjectionContext() ? inject(pollingPausedKey, null) : null
  let timer: ReturnType<typeof setInterval> | undefined
  /** 끝나지 않은 조회 수. 탭 복귀 조회는 앞 조회와 겹칠 수 있다. */
  let pending = 0

  function run() {
    const result = load()
    if (!(result instanceof Promise)) return
    pending += 1
    const done = () => {
      pending -= 1
    }
    result.then(done, done)
  }

  function stop() {
    clearInterval(timer)
    timer = undefined
  }
  function start() {
    stop()
    timer = setInterval(() => {
      if (pending === 0 && !busy() && !paused?.value) run()
    }, intervalMs)
  }
  function onVisibilityChange() {
    if (document.visibilityState === 'hidden') return stop()
    if (!paused?.value) run()
    start()
  }

  if (paused) {
    watch(paused, (now) => {
      if (!now && document.visibilityState !== 'hidden') run()
    })
  }
  document.addEventListener('visibilitychange', onVisibilityChange)
  if (document.visibilityState !== 'hidden') start()
  onScopeDispose(() => {
    stop()
    document.removeEventListener('visibilitychange', onVisibilityChange)
  })
}
