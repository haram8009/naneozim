import { mount, type VueWrapper } from '@vue/test-utils'
import { describe, expect, it } from 'vitest'
import type { ItemConditions } from '@/utils/itemConditions'
import ItemConditionSheet from './ItemConditionSheet.vue'

function open(initial: ItemConditions | null = null) {
  return mount(ItemConditionSheet, { props: { initial } })
}
async function choose(w: VueWrapper, label: string) {
  const option = w.findAll('label').find((el) => el.text() === label)
  await option!.get('input').setValue(true)
}
function field(w: VueWrapper, label: string) {
  const id = w
    .findAll('label')
    .find((el) => el.text() === label)!
    .attributes('for')!
  return w.get<HTMLInputElement>(`[id="${id}"]`)
}
const press = (w: VueWrapper, text: string) =>
  w
    .findAll('button')
    .find((el) => el.text() === text)!
    .trigger('click')
const submit = (w: VueWrapper) => w.get('form').trigger('submit')

describe('추가 조건 입력 (#443)', () => {
  it.each([99.99, 100, 100.01, 160, 160.01])('%s Wh를 반올림하지 않고 알린다', async (wh) => {
    const w = open()
    await choose(w, 'Wh')
    await field(w, '정격 용량').setValue(String(wh))
    await submit(w)
    expect(w.emitted('confirm')).toEqual([[{ batteryWh: wh }]])
  })

  it('mAh와 전압을 모두 적어야 환산 용량을 보이고 두 값을 알린다', async () => {
    const w = open()
    await field(w, '정격 용량').setValue('10000')
    await submit(w)
    expect(w.emitted('confirm')).toBeUndefined()
    expect(w.text()).not.toContain('환산 용량')
    await field(w, '정격 전압').setValue('3.7')
    expect(w.text()).toContain('환산 용량 37 Wh')
    await submit(w)
    expect(w.emitted('confirm')).toEqual([[{ batteryMah: 10000, batteryVoltage: 3.7 }]])
  })

  it('저장된 mAh를 Wh로 고치면 앞 값을 함께 보내지 않는다', async () => {
    const w = open({ batteryMah: 10000, batteryVoltage: 3.7 })
    expect(field(w, '정격 용량').element.value).toBe('10000')
    await choose(w, 'Wh')
    expect(field(w, '정격 용량').element.value).toBe('')
    await field(w, '정격 용량').setValue('74')
    await submit(w)
    expect(w.emitted('confirm')).toEqual([[{ batteryWh: 74 }]])
  })

  it('잘 모르겠어요는 배터리 값만 비우고 묻지 않은 조건은 그대로 보낸다', async () => {
    const w = open({ batteryWh: 37, containerMl: 50 })
    await press(w, '잘 모르겠어요')
    expect(w.emitted('confirm')).toEqual([[{ containerMl: 50 }]])
  })

  it('범위를 벗어난 용량은 이유를 알리고 넘어가지 않는다', async () => {
    const w = open({ batteryWh: 37 })
    await field(w, '정격 용량').setValue('10.123')
    expect(w.text()).toContain('소수 둘째 자리 이내로 적어 주세요.')
    await submit(w)
    expect(w.emitted('confirm')).toBeUndefined()
  })

  it('취소하면 고친 값을 알리지 않고 저장된 값도 바꾸지 않는다', async () => {
    const initial = { batteryWh: 37 }
    const w = open(initial)
    await field(w, '정격 용량').setValue('100')
    await press(w, '취소')
    expect(w.emitted('cancel')).toHaveLength(1)
    expect(w.emitted('confirm')).toBeUndefined()
    expect(initial).toEqual({ batteryWh: 37 })
  })
})
