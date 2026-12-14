import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { effectScope } from 'vue'
import { LONG_PRESS_MS, useLongPressDrag } from '@/composables/useLongPressDrag'

type Location = 'CABIN' | 'CHECKED' | 'ON_BODY'

let scope: ReturnType<typeof effectScope>
let row: HTMLElement
let zone: HTMLElement
let pointAtZone: boolean

beforeEach(() => {
  vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'] })
  document.body.innerHTML =
    '<ul><li id="row"><a href="#">보조배터리</a><button id="box">상자</button></li></ul>' +
    '<div data-drop-location="CABIN"><span id="zone-text">기내</span></div>'
  row = document.getElementById('row')!
  zone = document.getElementById('zone-text')!
  pointAtZone = false
})

afterEach(() => {
  scope?.stop()
  vi.useRealTimers()
  document.body.innerHTML = ''
})

function setup(canStart = true) {
  const onDrop = vi.fn<(key: number, location: Location) => void>()
  scope = effectScope()
  const drag = scope.run(() =>
    useLongPressDrag<number, Location>({
      canStart: () => canStart,
      onDrop,
      hitTest: () => (pointAtZone ? zone : row),
    }),
  )!
  return { drag, onDrop }
}

function pointer(type: string, target: EventTarget, x = 10, y = 10, pointerId = 1) {
  const event = new PointerEvent(type, {
    pointerId,
    clientX: x,
    clientY: y,
    button: 0,
    isPrimary: true,
    bubbles: true,
    cancelable: true,
  })
  target.dispatchEvent(event)
  return event
}

function press(drag: ReturnType<typeof setup>['drag'], target: EventTarget = row) {
  const event = pointer('pointerdown', target)
  drag.press(7, event)
}

describe('useLongPressDrag', () => {
  it('0.5초 꾹 누르면 그 짐을 든다', () => {
    const { drag } = setup()
    press(drag)
    vi.advanceTimersByTime(LONG_PRESS_MS - 1)
    expect(drag.dragging.value).toBeNull()
    vi.advanceTimersByTime(1)
    expect(drag.dragging.value).toBe(7)
  })

  it('들기 전에 손가락이 움직이면 스크롤로 보고 들지 않는다', () => {
    const { drag } = setup()
    press(drag)
    pointer('pointermove', window, 10, 30)
    vi.advanceTimersByTime(LONG_PRESS_MS)
    expect(drag.dragging.value).toBeNull()
  })

  it('들기 전에 손을 떼면 들지 않는다', () => {
    const { drag } = setup()
    press(drag)
    pointer('pointerup', window)
    vi.advanceTimersByTime(LONG_PRESS_MS)
    expect(drag.dragging.value).toBeNull()
  })

  it('들 수 없는 짐이면 꾹 눌러도 들지 않는다', () => {
    const { drag } = setup(false)
    press(drag)
    vi.advanceTimersByTime(LONG_PRESS_MS)
    expect(drag.dragging.value).toBeNull()
  })

  it('체크 상자 같은 버튼을 꾹 누르면 들지 않는다', () => {
    const { drag } = setup()
    press(drag, document.getElementById('box')!)
    vi.advanceTimersByTime(LONG_PRESS_MS)
    expect(drag.dragging.value).toBeNull()
  })

  it('끄는 동안 손가락 아래 놓을 곳 칸을 알린다', () => {
    const { drag } = setup()
    press(drag)
    vi.advanceTimersByTime(LONG_PRESS_MS)
    pointAtZone = true
    pointer('pointermove', window, 50, 200)
    expect(drag.over.value).toBe('CABIN')
    pointAtZone = false
    pointer('pointermove', window, 50, 400)
    expect(drag.over.value).toBeNull()
  })

  it('칸 위에서 손을 떼면 그 칸으로 놓고 내려놓는다', () => {
    const { drag, onDrop } = setup()
    press(drag)
    vi.advanceTimersByTime(LONG_PRESS_MS)
    pointAtZone = true
    pointer('pointermove', window, 50, 200)
    pointer('pointerup', window, 50, 200)
    expect(onDrop).toHaveBeenCalledWith(7, 'CABIN')
    expect(drag.dragging.value).toBeNull()
    expect(drag.over.value).toBeNull()
  })

  it('칸 밖에서 손을 떼면 놓지 않고 내려놓는다', () => {
    const { drag, onDrop } = setup()
    press(drag)
    vi.advanceTimersByTime(LONG_PRESS_MS)
    pointer('pointerup', window)
    expect(onDrop).not.toHaveBeenCalled()
    expect(drag.dragging.value).toBeNull()
  })

  it('Esc를 누르면 놓지 않고 내려놓는다', () => {
    const { drag, onDrop } = setup()
    press(drag)
    vi.advanceTimersByTime(LONG_PRESS_MS)
    pointAtZone = true
    pointer('pointermove', window, 50, 200)
    window.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape' }))
    pointer('pointerup', window, 50, 200)
    expect(onDrop).not.toHaveBeenCalled()
    expect(drag.dragging.value).toBeNull()
  })

  it('끄는 동안 화면이 스크롤되지 않게 터치 이동을 막는다', () => {
    const { drag } = setup()
    press(drag)
    vi.advanceTimersByTime(LONG_PRESS_MS)
    const move = new Event('touchmove', { cancelable: true })
    window.dispatchEvent(move)
    expect(move.defaultPrevented).toBe(true)
  })

  it('끌고 손을 뗀 뒤 따라오는 누르기는 짐 수정을 열지 않게 막는다', () => {
    const { drag } = setup()
    press(drag)
    vi.advanceTimersByTime(LONG_PRESS_MS)
    pointer('pointerup', window)
    const click = new MouseEvent('click', { bubbles: true, cancelable: true })
    row.querySelector('a')!.dispatchEvent(click)
    expect(click.defaultPrevented).toBe(true)
  })

  it('끌지 않은 짧은 누르기는 그대로 짐 수정을 연다', () => {
    const { drag } = setup()
    press(drag)
    pointer('pointerup', window)
    const click = new MouseEvent('click', { bubbles: true, cancelable: true })
    row.querySelector('a')!.dispatchEvent(click)
    expect(click.defaultPrevented).toBe(false)
  })

  it('꾹 누르는 동안 길게 누르기 메뉴를 띄우지 않는다', () => {
    const { drag } = setup()
    press(drag)
    const menu = new MouseEvent('contextmenu', { bubbles: true, cancelable: true })
    row.dispatchEvent(menu)
    expect(menu.defaultPrevented).toBe(true)
  })

  it('누르는 동안 링크 끌기가 시작되지 않게 막는다', () => {
    const { drag } = setup()
    press(drag)
    const start = new Event('dragstart', { bubbles: true, cancelable: true })
    row.querySelector('a')!.dispatchEvent(start)
    expect(start.defaultPrevented).toBe(true)
  })

  it('든 뒤 브라우저가 누르기를 취소하면 놓지 않고 내려놓는다', () => {
    const { drag, onDrop } = setup()
    press(drag)
    vi.advanceTimersByTime(LONG_PRESS_MS)
    pointAtZone = true
    pointer('pointermove', window, 50, 200)
    pointer('pointercancel', window, 50, 200)
    pointer('pointerup', window, 50, 200)
    expect(onDrop).not.toHaveBeenCalled()
    expect(drag.dragging.value).toBeNull()
  })

  it('화면을 떠나면 누르던 것을 풀어 나중에 들지 않는다', () => {
    const { drag } = setup()
    press(drag)
    scope.stop()
    vi.advanceTimersByTime(LONG_PRESS_MS)
    expect(drag.dragging.value).toBeNull()
  })

  it('Esc로 내려놓은 뒤 손을 떼어도 따라오는 누르기가 짐 수정을 열지 않는다', () => {
    const { drag } = setup()
    press(drag)
    vi.advanceTimersByTime(LONG_PRESS_MS)
    window.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape' }))
    pointer('pointerup', window)
    const click = new MouseEvent('click', { bubbles: true, cancelable: true })
    row.querySelector('a')!.dispatchEvent(click)
    expect(click.defaultPrevented).toBe(true)
  })

  it('짐을 든 채 다른 손가락이 닿았다 떨어져도 처음 손가락만 따른다', () => {
    const { drag, onDrop } = setup()
    press(drag)
    vi.advanceTimersByTime(LONG_PRESS_MS)
    pointAtZone = true
    pointer('pointermove', window, 50, 200, 2)
    expect(drag.over.value).toBeNull()
    pointer('pointerup', window, 50, 200, 2)
    expect(onDrop).not.toHaveBeenCalled()
    expect(drag.dragging.value).toBe(7)
  })

  it('들기 전 터치 이동은 막지 않아 목록을 스크롤할 수 있다', () => {
    setup()
    const move = new Event('touchmove', { cancelable: true })
    window.dispatchEvent(move)
    expect(move.defaultPrevented).toBe(false)
  })
})
