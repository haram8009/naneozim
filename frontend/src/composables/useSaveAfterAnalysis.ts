import { nextTick, onScopeDispose, ref, watch, type Ref } from 'vue'
import type { AnalysisPhase } from './useItemAnalysis'

/** 분석이 끝난 뒤 반입 미리보기를 더 기다리는 시간. 넘으면 저장하지 않고 버튼을 풀어 다시 누르게 한다. */
const PREVIEW_WAIT_MS = 5000

/**
 * 짐 이름을 적고 바로 저장을 눌러도 한 번에 저장한다(#806).
 * 누르기 시작할 때 이름 칸이 포커스를 잃으면 자동 분석이 시작되고 버튼이 잠겨 click이 생기지 않는다.
 * 그래서 버튼은 `@mousedown.prevent`로 포커스를 두고, 누른 뒤 여기서 칸을 떠나 분석을 시작한다.
 * 분석과 미리보기가 끝나면 이어서 저장한다. 사용자가 볼 것이 생겼거나(`stopped`) 이름을 고치거나 취소하면 저장하지 않는다.
 */
export function useSaveAfterAnalysis({
  phase,
  previewing,
  stopped,
  save,
  button,
}: {
  phase: Readonly<Ref<AnalysisPhase>>
  /** 지금 입력의 반입 미리보기를 기다리는 중인지. 위험 품목인지는 이것이 와야 안다. */
  previewing: Readonly<Ref<boolean>>
  stopped: () => boolean
  save: () => unknown
  button: Readonly<Ref<{ focus: () => void } | null>>
}) {
  /** 저장을 눌러 둔 채 기다리는 중인지. 버튼을 잠근다. */
  const waiting = ref(false)
  let timer: ReturnType<typeof setTimeout> | undefined

  function finish() {
    clearTimeout(timer)
    waiting.value = false
  }
  onScopeDispose(finish)

  /** 저장하지 않고 멈춘다. 시트가 뜨지 않았고 쓰던 칸도 없으면 잠겨 잃은 포커스를 버튼으로 돌려준다. */
  function stop() {
    finish()
    void nextTick(() => {
      if (document.activeElement === document.body) button.value?.focus()
    })
  }

  function press() {
    if (waiting.value) return
    const active = document.activeElement
    if (active instanceof HTMLInputElement) active.blur()
    if (phase.value !== 'ANALYZING') return save()
    waiting.value = true
  }

  // 이름을 고친 뒤 곧바로 다시 분석해도 놓치지 않게 바뀌는 순간에 본다.
  watch(
    [phase, previewing],
    async ([now, loading]) => {
      if (!waiting.value || now === 'ANALYZING') return
      if (now === 'IDLE' || now === 'CANCELLED') return stop()
      clearTimeout(timer)
      if (loading) {
        timer = setTimeout(stop, PREVIEW_WAIT_MS)
        return
      }
      // 결과를 화면에 옮기고 안내 시트를 열 때까지 기다린다.
      await nextTick()
      if (!waiting.value || phase.value !== now || previewing.value) return
      if (stopped()) return stop()
      finish()
      await save()
    },
    { flush: 'sync' },
  )

  return { waiting, press }
}
