import { nextTick, onScopeDispose, ref, watch, type Ref } from 'vue'
import type { AnalysisPhase } from './useItemAnalysis'

/** 분석이 끝난 뒤 반입 미리보기를 더 기다리는 시간. 넘거나 실패하면 판정 없이 저장하고 서버가 정한다. */
export const PREVIEW_WAIT_MS = 5000

/**
 * 짐 이름을 적고 바로 저장을 눌러도 한 번에 저장한다(#806).
 * 누르기 시작할 때 이름 칸이 포커스를 잃으면 자동 분석이 시작되고 버튼이 잠겨 click이 생기지 않는다.
 * 그래서 버튼은 `@mousedown.prevent`로 포커스를 두고, 누른 뒤 여기서 칸을 떠나 분석을 시작한다.
 * 분석과 미리보기가 끝나면 이어서 저장한다. 사용자가 볼 것이 생겼거나(`stopped`) 이름을 고치거나 취소하면 저장하지 않는다.
 * 다른 칸에 쓰고 있어도 쓰다 만 값이 저장되지 않게 멈춘다.
 */
export function useSaveAfterAnalysis({
  name,
  phase,
  previewing,
  stopped,
  save,
  button,
}: {
  name: () => string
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

  /** 글자를 쓰는 칸이면 그 칸. 라디오와 체크박스는 고르면 끝이라 뺀다. */
  function typing() {
    const active = document.activeElement
    if (!(active instanceof HTMLInputElement)) return null
    return active.type === 'radio' || active.type === 'checkbox' ? null : active
  }

  function press() {
    if (waiting.value) return
    const before = phase.value
    typing()?.blur()
    // 분석 단계가 그대로면 이름은 이미 확인한 것이라 바로 저장한다. 이번에 이름 입력을 마쳤으면
    // 전송 선택을 이미 받아 단계가 바로 끝난 계정도 미리보기와 안내를 본다.
    if (phase.value === before) return save()
    waiting.value = true
    void settle()
  }

  async function settle(timedOut = false) {
    if (!waiting.value || phase.value === 'ANALYZING') return
    clearTimeout(timer)
    if (previewing.value && !timedOut) {
      timer = setTimeout(() => void settle(true), PREVIEW_WAIT_MS)
      return
    }
    // 결과를 화면에 옮기고 안내 시트를 열 때까지 기다린다.
    await nextTick()
    if (!waiting.value) return
    if (stopped() || typing()) return stop()
    finish()
    await save()
  }

  // 바뀌는 순간에 본다. 렌더를 기다리면 그사이 끝난 앞 이름의 결과로 저장할 수 있다.
  watch(name, () => waiting.value && stop(), { flush: 'sync' })
  watch(
    [phase, previewing],
    ([now]) => {
      if (waiting.value && now === 'CANCELLED') stop()
      else void settle()
    },
    { flush: 'sync' },
  )

  return { waiting, press, stop }
}
