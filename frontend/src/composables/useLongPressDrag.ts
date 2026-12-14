import { onScopeDispose, ref, type Ref } from 'vue'

/** 꾹 누르는 시간(my-bag-flow 구현 메모 '0.5초 안팎'). */
export const LONG_PRESS_MS = 500
/** 들기 전에 이만큼 움직이면 스크롤로 본다. */
export const MOVE_TOLERANCE_PX = 8

/**
 * 줄을 꾹 눌러 들고, 손가락 아래 `data-drop-location` 칸에 놓는다(S19, log 12/03 '내 짐 흐름 방향').
 * - 0.5초 안에 움직이거나 손을 떼면 들지 않는다. 짧은 누르기는 그대로 짐 수정을 연다.
 * - 버튼(체크 상자, '기내로')에서 시작한 누르기는 들지 않는다.
 * - 누르는 동안 길게 누르기 메뉴와 링크 끌기를, 끄는 동안 화면 스크롤을 막고, 손을 뗀 뒤 따라오는 누르기가 링크를 열지 않게 한다.
 * - 칸 밖에서 손을 떼거나 Esc를 누르면 놓지 않는다.
 * `hitTest`는 손가락 아래 요소를 찾는다. 기본은 `document.elementFromPoint`.
 */
export function useLongPressDrag<K, T extends string>(options: {
  canStart: (key: K) => boolean
  onDrop: (key: K, target: T) => void
  hitTest?: (x: number, y: number) => Element | null
}) {
  const { canStart, onDrop } = options
  const hitTest = options.hitTest ?? ((x: number, y: number) => document.elementFromPoint(x, y))
  const dragging = ref(null) as Ref<K | null>
  const over = ref(null) as Ref<T | null>
  let pressed: { key: K; x: number; y: number } | null = null
  let timer: ReturnType<typeof setTimeout> | undefined

  function reset() {
    clearTimeout(timer)
    pressed = null
    dragging.value = null
    over.value = null
    window.removeEventListener('pointermove', onMove)
    window.removeEventListener('pointerup', onUp)
    window.removeEventListener('pointercancel', reset)
    window.removeEventListener('keydown', onKey)
    window.removeEventListener('touchmove', preventDefault)
    window.removeEventListener('contextmenu', preventDefault, true)
    window.removeEventListener('dragstart', preventDefault, true)
  }

  function press(key: K, event: PointerEvent) {
    if (!event.isPrimary || event.button !== 0 || pressed) return
    if ((event.target as Element | null)?.closest('button, input')) return
    if (!canStart(key)) return
    pressed = { key, x: event.clientX, y: event.clientY }
    window.addEventListener('pointermove', onMove)
    window.addEventListener('pointerup', onUp)
    window.addEventListener('pointercancel', reset)
    window.addEventListener('contextmenu', preventDefault, true)
    // 줄 안 링크를 누른 채 움직이면 브라우저가 링크 끌기를 시작하고 pointercancel을 보내 들린 짐이 풀린다.
    window.addEventListener('dragstart', preventDefault, true)
    timer = setTimeout(lift, LONG_PRESS_MS)
  }

  function lift() {
    if (!pressed) return
    dragging.value = pressed.key
    window.addEventListener('keydown', onKey)
    window.addEventListener('touchmove', preventDefault, { passive: false })
  }

  function onMove(event: PointerEvent) {
    if (!pressed) return
    if (dragging.value === null) {
      const moved = Math.hypot(event.clientX - pressed.x, event.clientY - pressed.y)
      if (moved > MOVE_TOLERANCE_PX) reset()
      return
    }
    const zone = hitTest(event.clientX, event.clientY)?.closest('[data-drop-location]')
    over.value = (zone?.getAttribute('data-drop-location') as T | null) ?? null
  }

  function onUp() {
    const key = dragging.value
    const target = over.value
    reset()
    if (key === null) return
    swallowNextClick()
    if (target !== null) onDrop(key, target)
  }

  function onKey(event: KeyboardEvent) {
    if (event.key === 'Escape') reset()
  }

  onScopeDispose(reset)
  return { dragging, over, press }
}

function preventDefault(event: Event) {
  event.preventDefault()
}

/** 끌고 손을 뗀 뒤 브라우저가 보내는 click이 짐 수정 링크를 열지 않게 한 번만 삼킨다. */
function swallowNextClick() {
  const swallow = (event: Event) => {
    event.preventDefault()
    event.stopPropagation()
  }
  window.addEventListener('click', swallow, { capture: true, once: true })
  // click이 오지 않는 기기(터치)에서 다음 진짜 누르기를 삼키지 않게 곧 뗀다.
  setTimeout(() => window.removeEventListener('click', swallow, true))
}
