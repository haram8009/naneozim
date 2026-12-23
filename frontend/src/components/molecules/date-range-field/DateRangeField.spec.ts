import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { mount, type VueWrapper } from '@vue/test-utils'
import { ref } from 'vue'
import DateRangeField from './DateRangeField.vue'

let w: VueWrapper
beforeEach(() => vi.useFakeTimers())
afterEach(() => {
  w.unmount()
  vi.useRealTimers()
})

/** 오늘이 2026-12-03(목)인 날짜 범위 칸을 열어 둔다. */
async function setup(props: { start?: string; end?: string; error?: string } = {}, opened = true) {
  const start = ref<string | null>(props.start ?? null)
  const end = ref<string | null>(props.end ?? null)
  w = mount(
    {
      components: { DateRangeField },
      setup: () => ({ start, end, error: props.error }),
      template:
        '<DateRangeField v-model:start-date="start" v-model:end-date="end" today="2026-12-03" :error="error" />',
    },
    { attachTo: document.body },
  )
  if (opened) await toggle().trigger('click')
  return { start, end }
}

const toggle = () => w.get('button[aria-expanded]')
const day = (label: string) => w.get(`button[aria-label="${label}"]`)
const isOpen = () => toggle().attributes('aria-expanded') === 'true'
async function pick(...labels: string[]) {
  for (const label of labels) await day(label).trigger('click')
  await vi.advanceTimersByTimeAsync(600)
}

describe('DateRangeField', () => {
  it('고르기 전에는 출발·종료 모두 날짜 선택이고, 누르면 오늘이 있는 달이 열린다', async () => {
    await setup({}, false)
    expect(
      toggle()
        .text()
        .match(/날짜 선택/g),
    ).toHaveLength(2)
    expect(isOpen()).toBe(false)
    await toggle().trigger('click')
    expect(isOpen()).toBe(true)
    expect(w.text()).toContain('2026년 12월')
  })

  it('접히기 시작하면 달력 조작을 막고 다시 열면 풀어 준다', async () => {
    await setup()
    const calendar = w.get(`[id="${toggle().attributes('aria-controls')}"]`)
    expect(calendar.attributes('inert')).toBeUndefined()
    await toggle().trigger('click')
    expect(calendar.attributes('inert')).toBeDefined()
    await toggle().trigger('click')
    expect(calendar.attributes('inert')).toBeUndefined()
  })

  it('NT54 오늘보다 앞선 날과 그 앞 달은 고를 수 없다', async () => {
    await setup()
    expect(day('12월 2일 수요일').attributes('disabled')).toBeDefined()
    expect(day('12월 3일 목요일, 오늘').attributes('disabled')).toBeUndefined()
    expect(w.get('button[aria-label="이전 달"]').attributes('disabled')).toBeDefined()
  })

  it('출발일과 종료일을 차례로 누르면 두 날짜를 넣고 달력을 닫는다', async () => {
    const { start, end } = await setup()
    await pick('12월 3일 목요일, 오늘', '12월 6일 일요일')
    expect([start.value, end.value]).toEqual(['2026-12-03', '2026-12-06'])
    expect(isOpen()).toBe(false)
    expect(document.activeElement).toBe(toggle().element)
    expect(toggle().text()).toMatch(/12\/3\s*목요일.*12\/6\s*일요일/)
  })

  it('NT03 같은 날을 두 번 누르면 당일치기가 된다', async () => {
    const { start, end } = await setup()
    await pick('12월 5일 토요일', '12월 5일 토요일')
    expect([start.value, end.value]).toEqual(['2026-12-05', '2026-12-05'])
  })

  it('NT02 종료일을 고르다 출발일보다 앞선 날을 누르면 그날로 출발일을 다시 고른다', async () => {
    const { start, end } = await setup()
    await pick('12월 10일 목요일', '12월 4일 금요일')
    expect(isOpen()).toBe(true)
    await pick('12월 8일 화요일')
    expect([start.value, end.value]).toEqual(['2026-12-04', '2026-12-08'])
  })

  it('다음 달로 넘겨 종료일을 고를 수 있다', async () => {
    const { end } = await setup()
    await day('12월 30일 수요일').trigger('click')
    await w.get('button[aria-label="다음 달"]').trigger('click')
    expect(w.text()).toContain('2027년 1월')
    await pick('1월 2일 토요일')
    expect(end.value).toBe('2027-01-02')
  })

  it('다 고르기 전에 닫으면 전에 넣은 날짜를 그대로 둔다', async () => {
    const { start, end } = await setup({ start: '2026-12-10', end: '2026-12-12' })
    await day('12월 20일 일요일').trigger('click')
    await toggle().trigger('click')
    expect([start.value, end.value]).toEqual(['2026-12-10', '2026-12-12'])
    expect(toggle().text()).toContain('12/10')
  })

  it('Esc를 누르면 닫히고 포커스가 칸으로 돌아온다', async () => {
    await setup()
    ;(day('12월 4일 금요일').element as HTMLElement).focus()
    await day('12월 4일 금요일').trigger('keydown', { key: 'Escape' })
    expect(isOpen()).toBe(false)
    expect(document.activeElement).toBe(toggle().element)
  })

  it('공휴일과 오늘은 날짜 이름에도 알린다', async () => {
    await setup()
    expect(day('12월 25일 금요일, 공휴일').attributes('data-red')).toBe('true')
    expect(day('12월 3일 목요일, 오늘').text()).toBe('3')
    expect(day('12월 24일 목요일').attributes('data-red')).toBeUndefined()
  })

  it('오류가 있으면 칸 아래에 이유를 보이고 칸에 잇는다', async () => {
    await setup(
      { start: '2026-11-28', end: '2026-12-03', error: '출발일은 오늘이나 이후여야 해요' },
      false,
    )
    expect(w.text()).toContain('출발일은 오늘이나 이후여야 해요')
    expect(toggle().attributes('aria-describedby')).toBeDefined()
    expect(toggle().attributes('aria-invalid')).toBe('true')
  })

  it('오류가 있어도 달력을 열어 다시 고르는 동안에는 틀렸다고 표시하지 않는다', async () => {
    await setup({
      start: '2026-11-28',
      end: '2026-12-03',
      error: '출발일은 오늘이나 이후여야 해요',
    })
    await day('12월 5일 토요일').trigger('click')
    expect(toggle().attributes('aria-invalid')).toBe('false')
    expect(toggle().find('.text-danger').exists()).toBe(false)
  })
})
