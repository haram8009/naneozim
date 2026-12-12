import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { effectScope } from 'vue'
import { usePolling } from '../usePolling'

let visibility: DocumentVisibilityState = 'visible'

/** 탭을 숨기거나 다시 보이게 한다. */
function setVisibility(state: DocumentVisibilityState) {
  visibility = state
  document.dispatchEvent(new Event('visibilitychange'))
}

beforeEach(() => {
  vi.useFakeTimers()
  visibility = 'visible'
  vi.spyOn(document, 'visibilityState', 'get').mockImplementation(() => visibility)
})
afterEach(() => {
  vi.useRealTimers()
  vi.restoreAllMocks()
})

function start(load = vi.fn<() => unknown>()) {
  const scope = effectScope()
  scope.run(() => usePolling(load))
  return { load, scope }
}

describe('usePolling', () => {
  it('보이는 동안 5초마다 부른다', () => {
    const { load, scope } = start()
    expect(load).not.toHaveBeenCalled()
    vi.advanceTimersByTime(4999)
    expect(load).not.toHaveBeenCalled()
    vi.advanceTimersByTime(1)
    expect(load).toHaveBeenCalledTimes(1)
    vi.advanceTimersByTime(5000)
    expect(load).toHaveBeenCalledTimes(2)
    scope.stop()
  })

  it('탭이 숨으면 멈추고, 다시 보이면 바로 부른 뒤 5초마다 부른다', () => {
    const { load, scope } = start()
    setVisibility('hidden')
    vi.advanceTimersByTime(20000)
    expect(load).not.toHaveBeenCalled()

    setVisibility('visible')
    expect(load).toHaveBeenCalledTimes(1)
    vi.advanceTimersByTime(5000)
    expect(load).toHaveBeenCalledTimes(2)
    scope.stop()
  })

  it('화면을 떠나면 멈추고 탭이 다시 보여도 부르지 않는다', () => {
    const { load, scope } = start()
    scope.stop()
    vi.advanceTimersByTime(20000)
    setVisibility('hidden')
    setVisibility('visible')
    expect(load).not.toHaveBeenCalled()
  })

  it('숨은 탭에서 열면 보일 때까지 부르지 않는다', () => {
    visibility = 'hidden'
    const { load, scope } = start()
    vi.advanceTimersByTime(20000)
    expect(load).not.toHaveBeenCalled()
    setVisibility('visible')
    expect(load).toHaveBeenCalledTimes(1)
    scope.stop()
  })

  it('앞 조회가 5초 안에 끝나지 않으면 그 차례는 건너뛰고, 끝난 뒤 다음 차례에 부른다', async () => {
    let finish!: () => void
    const load = vi.fn<() => Promise<void>>(() => new Promise<void>((r) => (finish = r)))
    const { scope } = start(load)
    vi.advanceTimersByTime(5000)
    vi.advanceTimersByTime(5000)
    expect(load).toHaveBeenCalledTimes(1)

    finish()
    await Promise.resolve()
    vi.advanceTimersByTime(5000)
    expect(load).toHaveBeenCalledTimes(2)
    scope.stop()
  })

  it('앞 조회가 끝나지 않았어도 탭으로 돌아오면 바로 부른다', () => {
    const load = vi.fn<() => Promise<void>>(() => new Promise<void>(() => {}))
    const { scope } = start(load)
    vi.advanceTimersByTime(5000)
    setVisibility('hidden')
    setVisibility('visible')
    expect(load).toHaveBeenCalledTimes(2)
    scope.stop()
  })
})
