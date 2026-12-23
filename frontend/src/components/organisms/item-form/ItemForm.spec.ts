import { afterEach, describe, expect, it } from 'vitest'
import { mount, type VueWrapper } from '@vue/test-utils'
import { emptyItemForm } from '@/utils/itemForm'
import ItemForm from './ItemForm.vue'

const HINT = 'g 단위 숫자만 넣어 주세요'

let wrapper: VueWrapper | undefined
afterEach(() => wrapper?.unmount())

function open(shared = false) {
  const w = mount(ItemForm, {
    props: {
      modelValue: { ...emptyItemForm(), name: '카메라', quantity: 2 },
      'onUpdate:modelValue': (modelValue) => w.setProps({ modelValue }),
      categories: [],
      shared,
    },
  })
  wrapper = w
  const label = w.findAll('label').find((l) => l.text().startsWith('무게'))!
  return { w, weight: w.get<HTMLInputElement>(`#${label.attributes('for')}`) }
}

describe('짐 무게 칸의 안내', () => {
  it.each(['1.5', '1,200', '-1', 'abc'])(
    'g 정수가 아닌 %s를 적으면 이유를 칸의 설명으로 알린다',
    async (text) => {
      const { w, weight } = open()
      await weight.setValue(text)
      const hint = w.findAll('p').find((p) => p.text() === HINT)!
      expect(weight.attributes('aria-invalid')).toBe('true')
      expect(weight.attributes('aria-describedby')).toBe(hint.attributes('id'))
      expect(w.text()).not.toContain('합계')
    },
  )

  it('안내가 뜰 때 낭독기가 읽도록 알림 자리를 미리 둔다', async () => {
    const { w, weight } = open()
    const live = w.get('[aria-live="polite"]')
    expect(live.text()).toBe('')
    await weight.setValue('1.5')
    expect(live.text()).toBe(HINT)
  })

  it('공용 짐에서도 알린다', async () => {
    const { w, weight } = open(true)
    await weight.setValue('1.5')
    expect(w.text()).toContain(HINT)
    expect(weight.attributes('aria-invalid')).toBe('true')
  })

  it('고치면 안내 대신 합계를, 비우면 아무것도 보이지 않는다', async () => {
    const { w, weight } = open()
    await weight.setValue('1.5')
    await weight.setValue('150')
    expect(w.text()).not.toContain(HINT)
    expect(weight.attributes('aria-invalid')).toBeUndefined()
    const total = w.findAll('p').find((p) => p.text().startsWith('합계'))!
    expect(total.text()).toBe('합계 300 g')
    expect(weight.attributes('aria-describedby')).toBe(total.attributes('id'))

    await weight.setValue('1.5')
    await weight.setValue('')
    expect(w.text()).not.toContain(HINT)
    expect(weight.attributes('aria-invalid')).toBeUndefined()
    expect(weight.attributes('aria-describedby')).toBeUndefined()
  })
})
