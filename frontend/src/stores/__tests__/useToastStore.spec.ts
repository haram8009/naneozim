import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { TOAST_DURATION_MS, useToastStore } from '../useToastStore'

describe('useToastStore', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.useFakeTimers()
  })
  afterEach(() => vi.useRealTimers())

  it('Figma Toast대로 2.2초 동안 보인다', () => {
    const toast = useToastStore()
    toast.show('저장했어요.')
    vi.advanceTimersByTime(2199)
    expect(toast.message).toBe('저장했어요.')
    vi.advanceTimersByTime(1)
    expect(toast.message).toBeNull()
  })

  it('문구를 띄웠다가 정한 시간이 지나면 지운다', () => {
    const toast = useToastStore()
    toast.show('저장했어요.')
    expect(toast.message).toBe('저장했어요.')

    vi.advanceTimersByTime(TOAST_DURATION_MS - 1)
    expect(toast.message).toBe('저장했어요.')
    vi.advanceTimersByTime(1)
    expect(toast.message).toBeNull()
  })

  it('새 문구가 오면 바꾸고 시간을 처음부터 다시 센다', () => {
    const toast = useToastStore()
    toast.show('첫 문구')
    vi.advanceTimersByTime(TOAST_DURATION_MS - 1)
    toast.show('둘째 문구')

    vi.advanceTimersByTime(TOAST_DURATION_MS - 1)
    expect(toast.message).toBe('둘째 문구')
    vi.advanceTimersByTime(1)
    expect(toast.message).toBeNull()
  })
})
