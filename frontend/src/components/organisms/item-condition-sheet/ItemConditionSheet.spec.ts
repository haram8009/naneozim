import { mount, type VueWrapper } from '@vue/test-utils'
import { describe, expect, it } from 'vitest'
import ItemConditionSheet from './ItemConditionSheet.vue'

const battery = { kind: 'battery' as const, types: ['보조배터리', '기기 내장'] }
const liquid = { kind: 'liquid' as const, quantity: 2 }

async function choose(w: VueWrapper, label: string) {
  const option = w.findAll('label').find((el) => el.text() === label)
  await option!.get('input').setValue(true)
}

describe('추가 조건 입력 (#443)', () => {
  it.each([99.99, 100, 100.01, 160, 160.01])(
    '직접 입력한 %s Wh는 반올림하거나 반입 판정을 하지 않는다',
    async (wh) => {
      const w = mount(ItemConditionSheet, { props: { condition: battery } })
      await choose(w, '보조배터리')
      await choose(w, 'Wh')
      await w.get('[inputmode="decimal"]').setValue(String(wh))
      await w.get('form').trigger('submit')
      expect(w.emitted('confirm')).toEqual([
        [{ kind: 'battery', type: '보조배터리', mode: 'wh', wh }],
      ])
    },
  )
  it.each(['100 Wh 이하', '100 Wh 초과 160 Wh 이하', '160 Wh 초과'])(
    '배터리 구간 %s 선택을 그대로 전달한다',
    async (range) => {
      const w = mount(ItemConditionSheet, { props: { condition: battery } })
      await choose(w, '보조배터리')
      await choose(w, '구간')
      await choose(w, range)
      await w.get('form').trigger('submit')
      expect(w.emitted('confirm')).toEqual([
        [{ kind: 'battery', type: '보조배터리', mode: 'range', range }],
      ])
    },
  )

  it('Wh에서 mAh로 바꾸면 값을 섞지 않고 정격 전압을 입력해야 계산한다', async () => {
    const w = mount(ItemConditionSheet, { props: { condition: battery } })
    await choose(w, '기기 내장')
    await choose(w, 'Wh')
    await w.get('[inputmode="decimal"]').setValue('100')
    await choose(w, 'mAh + V')
    const [capacity, voltage] = w.findAll<HTMLInputElement>('[inputmode="decimal"]')
    expect(capacity!.element.value).toBe('')
    expect(voltage!.element.value).toBe('')
    await capacity!.setValue('10000')
    await w.get('form').trigger('submit')
    expect(w.emitted('confirm')).toBeUndefined()
    await voltage!.setValue('3.7')
    expect(w.text()).toContain('37 Wh')
    await w.get('form').trigger('submit')
    expect(w.emitted('confirm')).toEqual([
      [{ kind: 'battery', type: '기기 내장', mode: 'mah', mah: 10000, voltage: 3.7, wh: 37 }],
    ])
  })

  it('분리 여부가 필요할 때만 묻고 잘 모르겠어요는 미해결로 남긴다', async () => {
    const condition = { ...battery, removableFor: ['기기 내장'] }
    const w = mount(ItemConditionSheet, { props: { condition } })
    await choose(w, '보조배터리')
    expect(w.text()).not.toContain('분리할 수 있나요?')
    await choose(w, '기기 내장')
    expect(w.text()).toContain('분리할 수 있나요?')
    await w
      .findAll('button')
      .find((b) => b.text() === '잘 모르겠어요')!
      .trigger('click')
    expect(w.emitted('unknown')).toHaveLength(1)
    expect(w.emitted('confirm')).toBeUndefined()
  })

  it('개당 150 mL는 본문 수량이 2개에서 3개가 되면 300에서 450 mL가 된다', async () => {
    const w = mount(ItemConditionSheet, { props: { condition: liquid } })
    await w.get('input').setValue('150')
    expect(w.text()).toContain('300 mL')
    await w.setProps({ condition: { ...liquid, quantity: 3 } })
    expect(w.text()).toContain('450 mL')
    await w.get('form').trigger('submit')
    expect(w.emitted('confirm')).toEqual([[{ kind: 'liquid', ml: 150, quantity: 3 }]])
  })

  it('예외 유형이 필요하면 선택 전에는 적용하지 않고 취소하면 원본을 보존한다', async () => {
    const condition = { ...liquid, exceptions: ['해당 없음', '의약품'] }
    const initial = { ...liquid, ml: 50 }
    const w = mount(ItemConditionSheet, { props: { condition, initial } })
    expect(w.get<HTMLInputElement>('[inputmode="decimal"]').element.value).toBe('50')
    await w.get('[inputmode="decimal"]').setValue('125')
    await w.get('form').trigger('submit')
    expect(w.emitted('confirm')).toBeUndefined()
    await choose(w, '의약품')
    await w.get('form').trigger('keydown.esc')
    expect(w.emitted('cancel')).toHaveLength(1)
    expect(initial.ml).toBe(50)
  })

  it.each(['0', '-1', '2g', '1e3', '1.2.3'])('용기 용량 %s는 적용하지 않는다', async (value) => {
    const w = mount(ItemConditionSheet, { props: { condition: liquid } })
    await w.get('input').setValue(value)
    await w.get('form').trigger('submit')
    expect(w.emitted('confirm')).toBeUndefined()
  })
})
