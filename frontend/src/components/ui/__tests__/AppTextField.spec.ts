import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import AppTextField from '../AppTextField.vue'

type Props = InstanceType<typeof AppTextField>['$props']

function field(props: Partial<Props> = {}, attrs: Record<string, string> = {}) {
  return mount(AppTextField, {
    props: { label: '여행방에서 쓸 내 이름', modelValue: '', ...props },
    attrs,
  })
}

describe('AppTextField', () => {
  it('제목을 입력칸의 이름으로 잇는다', () => {
    const w = field()
    const id = w.get('label').attributes('for')
    expect(w.get('input').attributes('id')).toBe(id)
  })

  it('입력한 값을 알린다', async () => {
    const w = field()
    await w.get('input').setValue('시온')
    expect(w.emitted('update:modelValue')).toEqual([['시온']])
  })

  it('placeholder 같은 속성은 입력칸에 붙인다', () => {
    const w = field({}, { placeholder: '예: 시온', inputmode: 'decimal' })
    expect(w.get('input').attributes('placeholder')).toBe('예: 시온')
    expect(w.get('input').attributes('inputmode')).toBe('decimal')
    expect(w.attributes('placeholder')).toBeUndefined()
  })

  it('글자 수는 앞뒤 공백을 빼고 서버처럼 코드 포인트로 센다', () => {
    expect(field({ modelValue: ' 시온 ', maxLength: 10 }).text()).toContain('2/10')
    expect(field({ modelValue: '👍🏻시온', maxLength: 10 }).text()).toContain('4/10')
  })

  it('글자 수를 입력칸 설명으로 읽게 한다', () => {
    const w = field({ modelValue: '시온', maxLength: 10 })
    const described = w.get('input').attributes('aria-describedby')!
    expect(w.get(`#${described}`).text()).toBe('2/10')
  })

  it('단위를 입력칸 끝에 보인다', () => {
    expect(field({ label: '무게 (1개)', suffix: 'kg' }).text()).toContain('kg')
  })

  it('오류가 있으면 문구를 보이고 입력칸이 잘못됐다고 알린다', () => {
    const w = field({ error: '이름을 넣어 주세요' })
    const input = w.get('input')
    expect(input.attributes('aria-invalid')).toBe('true')
    const described = input.attributes('aria-describedby')!
    expect(w.get(`#${described}`).text()).toBe('이름을 넣어 주세요')
  })

  it('오류가 없으면 잘못됐다고 알리지 않는다', () => {
    expect(field().get('input').attributes('aria-invalid')).toBeUndefined()
  })

  it('오류 문구를 글자 수보다 먼저 읽게 한다', () => {
    const w = field({ error: '이름을 넣어 주세요', maxLength: 10 })
    const first = w.get('input').attributes('aria-describedby')!.split(' ')[0]
    expect(w.get(`#${first}`).text()).toBe('이름을 넣어 주세요')
  })

  it('배치용 class는 입력칸이 아니라 칸 전체에 붙인다', () => {
    const w = field({}, { class: 'w-24' })
    expect(w.classes()).toContain('w-24')
    expect(w.get('input').classes()).not.toContain('w-24')
  })

  it('잠긴 칸은 입력을 받지 않는다', () => {
    expect(field({}, { disabled: '' }).get('input').attributes('disabled')).toBeDefined()
  })
})
