import { afterEach, describe, expect, it } from 'vitest'
import { mount, type VueWrapper } from '@vue/test-utils'
import { emptyItemForm } from '@/utils/itemForm'
import ItemForm from './ItemForm.vue'

const HINT = 'g 단위 숫자만 넣어 주세요'

let wrapper: VueWrapper | undefined
afterEach(() => wrapper?.unmount())

function open(shared = false, nameHint?: string[]) {
  const w = mount(ItemForm, {
    props: {
      modelValue: { ...emptyItemForm(), name: '카메라', quantity: 2 },
      'onUpdate:modelValue': (modelValue) => w.setProps({ modelValue }),
      categories: [],
      shared,
      nameHint,
    },
  })
  wrapper = w
  const field = (text: string) => {
    const label = w.findAll('label').find((l) => l.text().startsWith(text))!
    return w.get<HTMLInputElement>(`#${label.attributes('for')}`)
  }
  return { w, weight: field('무게'), name: field('무엇을') }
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
    const live = w.findAll('[aria-live="polite"]')[1]!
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

describe('짐 이름 칸의 안내', () => {
  const NAME_HINT = '이름을 1~20자로 적어 주세요'

  it.each([false, true])(
    'EX-3-02 공백만 적으면 이유를 칸의 설명으로 알리고, 고치거나 비우면 사라진다 (공용 짐 %s)',
    async (shared) => {
      const { w, name } = open(shared)
      const live = w.get('[aria-live="polite"]')
      expect(live.text()).toBe('')
      await name.setValue('   ')
      expect(live.text()).toBe(NAME_HINT)
      expect(name.attributes('aria-invalid')).toBe('true')
      expect(name.attributes('aria-describedby')).toBe(live.get('p').attributes('id'))

      await name.setValue('수건')
      expect(live.text()).toBe('')
      expect(name.attributes('aria-invalid')).toBeUndefined()
      expect(name.attributes('aria-describedby')).toBeUndefined()

      await name.setValue('   ')
      await name.setValue('')
      expect(live.text()).toBe('')
    },
  )

  it('필수 짐의 이름 안내는 잘못된 동안 이유로 바뀌고 고치면 돌아온다', async () => {
    const { w, name } = open(false, ['이름을 바꾸면 모두의 목록에서 바뀌어요.'])
    await name.setValue('   ')
    expect(w.text()).not.toContain('모두의 목록에서')
    const reason = w.findAll('p').find((p) => p.text() === NAME_HINT)!
    expect(name.attributes('aria-describedby')).toBe(reason.attributes('id'))
    await name.setValue('여권')
    const hint = w.findAll('p').find((p) => p.text().includes('모두의 목록에서'))!
    expect(name.attributes('aria-describedby')).toBe(hint.attributes('id'))
  })
})
