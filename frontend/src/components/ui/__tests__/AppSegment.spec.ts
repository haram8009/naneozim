import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import AppSegment from '../AppSegment.vue'

const options = [
  { value: 'DOMESTIC', label: '국내' },
  { value: 'INTERNATIONAL', label: '국제' },
]

function segment(modelValue: string | null = null) {
  return mount(AppSegment, {
    props: {
      label: '국내와 국제 중 어디인가요?',
      options,
      modelValue,
      'onUpdate:modelValue': () => {},
    },
  })
}
const radio = (w: ReturnType<typeof segment>, label: string) =>
  w
    .findAll('label')
    .find((l) => l.text() === label)!
    .get<HTMLInputElement>('input')

describe('AppSegment', () => {
  it('제목을 묶음 이름으로 두고 칸마다 라디오를 둔다', () => {
    const w = segment()
    expect(w.get('legend').text()).toBe('국내와 국제 중 어디인가요?')
    expect(w.findAll('input[type="radio"]')).toHaveLength(2)
  })

  it('칸들이 한 묶음이라 화살표로 오갈 수 있다', () => {
    const w = segment()
    const name = radio(w, '국내').attributes('name')
    expect(name).toBeTruthy()
    expect(radio(w, '국제').attributes('name')).toBe(name)
  })

  it('고른 값을 알린다', async () => {
    const w = segment()
    await radio(w, '국제').setValue(true)
    expect(w.emitted('update:modelValue')).toEqual([['INTERNATIONAL']])
  })

  it('받은 값의 칸을 골라 둔다', () => {
    expect(radio(segment('DOMESTIC'), '국내').element.checked).toBe(true)
  })

  it('잠기면 칸을 고를 수 없다', () => {
    const w = mount(AppSegment, {
      props: { label: '어떻게 준비하나요?', options, modelValue: 'DOMESTIC', disabled: true },
    })
    expect(radio(w as ReturnType<typeof segment>, '국제').attributes('disabled')).toBeDefined()
  })

  it('안내 글이 있으면 칸 아래에 보인다', () => {
    const w = mount(AppSegment, {
      props: {
        label: '국내와 국제 중 어디인가요?',
        options,
        hint: '짐 목록과 반입 기준이 달라져요.',
      },
    })
    expect(w.text()).toContain('짐 목록과 반입 기준이 달라져요.')
    const described = w.get('fieldset').attributes('aria-describedby')!
    expect(w.get(`#${described}`).text()).toBe('짐 목록과 반입 기준이 달라져요.')
  })
})
