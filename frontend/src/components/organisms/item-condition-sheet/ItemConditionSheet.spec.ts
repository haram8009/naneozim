import { mount, type VueWrapper } from '@vue/test-utils'
import { describe, expect, it } from 'vitest'
import { nextTick } from 'vue'
import type { ConditionField, ItemConditions } from '@/utils/itemConditions'
import ItemConditionSheet from './ItemConditionSheet.vue'

function open(fields: ConditionField[], initial: ItemConditions | null = null, quantity = 1) {
  return mount(ItemConditionSheet, { props: { fields, initial, quantity } })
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
    const w = open(['BATTERY_WH'])
    await choose(w, 'Wh')
    await field(w, '정격 용량').setValue(String(wh))
    await submit(w)
    expect(w.emitted('confirm')).toEqual([[{ batteryWh: wh }, 1]])
  })

  it('mAh와 전압을 모두 적어야 환산 용량을 보이고 두 값을 알린다', async () => {
    const w = open(['BATTERY_WH'])
    await field(w, '정격 용량').setValue('10000')
    await submit(w)
    expect(w.emitted('confirm')).toBeUndefined()
    expect(w.text()).not.toContain('환산 용량')
    await field(w, '정격 전압').setValue('3.7')
    expect(w.text()).toContain('환산 용량 37 Wh')
    await submit(w)
    expect(w.emitted('confirm')).toEqual([[{ batteryMah: 10000, batteryVoltage: 3.7 }, 1]])
  })

  it('저장된 mAh를 Wh로 고치면 앞 값을 함께 보내지 않는다', async () => {
    const w = open(['BATTERY_WH'], { batteryMah: 10000, batteryVoltage: 3.7 })
    expect(field(w, '정격 용량').element.value).toBe('10000')
    await choose(w, 'Wh')
    expect(field(w, '정격 용량').element.value).toBe('')
    await field(w, '정격 용량').setValue('74')
    await submit(w)
    expect(w.emitted('confirm')).toEqual([[{ batteryWh: 74 }, 1]])
  })

  it('용기 용량과 수량을 곱해 총 용량을 보이고 고친 수량도 알린다', async () => {
    const w = open(['CONTAINER_ML'], null, 2)
    await field(w, '용기 표시 용량').setValue('150')
    expect(w.text()).toContain('총 용량 300 mL')
    await field(w, '수량').setValue('3')
    expect(w.text()).toContain('총 용량 450 mL')
    await submit(w)
    expect(w.emitted('confirm')).toEqual([[{ containerMl: 150 }, 3]])
  })

  it.each(['0', '-1', '2g', '1e3', '1.5', '100001'])(
    '용기 용량 %s는 이유를 알리고 넘어가지 않는다',
    async (value) => {
      const w = open(['CONTAINER_ML'])
      await field(w, '용기 표시 용량').setValue(value)
      expect(w.text()).toContain('1부터 100,000까지 정수로 적어 주세요.')
      await submit(w)
      expect(w.emitted('confirm')).toBeUndefined()
    },
  )

  it('스프레이면 용량을 묻고, 아니면 묻지 않는다', async () => {
    const w = open(['AEROSOL'])
    expect(w.text()).not.toContain('용기 표시 용량')
    await choose(w, '예')
    expect(w.text()).toContain('용기 표시 용량')
    await field(w, '용기 표시 용량').setValue('200')
    await choose(w, '아니요')
    expect(w.text()).not.toContain('용기 표시 용량')
    await submit(w)
    expect(w.emitted('confirm')).toEqual([[{ aerosol: false }, 1]])
  })

  it('스프레이가 아니라고 바꾸면 용량 없이 넘어가고 사라진 수량 칸의 값은 쓰지 않는다', async () => {
    const saved = open(['AEROSOL', 'CONTAINER_ML'], { aerosol: true })
    await choose(saved, '아니요')
    await submit(saved)
    expect(saved.emitted('confirm')).toEqual([[{ aerosol: false }, 1]])

    const w = open(['AEROSOL'])
    await choose(w, '예')
    await field(w, '수량').setValue('3')
    await choose(w, '아니요')
    await submit(w)
    expect(w.emitted('confirm')).toEqual([[{ aerosol: false }, 1]])
  })

  it('저장된 스프레이를 아니라고 바꿔도 고쳐 적은 용량을 알린다', async () => {
    const w = open(['AEROSOL', 'CONTAINER_ML'], { aerosol: true, containerMl: 120 })
    await field(w, '용기 표시 용량').setValue('90')
    await choose(w, '아니요')
    await submit(w)
    expect(w.emitted('confirm')).toEqual([[{ aerosol: false, containerMl: 90 }, 1]])
  })

  it('용량을 묻지 않으면 저장된 용량을 지우지 않는다', async () => {
    const w = open(['AEROSOL'], { aerosol: false, containerMl: 90 })
    await submit(w)
    expect(w.emitted('confirm')).toEqual([[{ aerosol: false, containerMl: 90 }, 1]])
  })

  it('공용 짐처럼 수량이 없으면 수량 칸과 총 용량을 두지 않는다', async () => {
    const w = mount(ItemConditionSheet, { props: { fields: ['CONTAINER_ML'] } })
    expect(w.text()).not.toContain('수량')
    await field(w, '용기 표시 용량').setValue('90')
    expect(w.text()).not.toContain('총 용량')
    await submit(w)
    expect(w.emitted('confirm')).toEqual([[{ containerMl: 90 }, undefined]])
  })

  it('용량을 몰라 넘어가도 고친 수량은 남긴다', async () => {
    const w = open(['CONTAINER_ML'], { containerMl: 50 })
    await field(w, '수량').setValue('3')
    await press(w, '잘 모르겠어요')
    expect(w.emitted('confirm')).toEqual([[{}, 3]])
  })

  it('수량이 틀리면 잘 모르겠어요를 눌러도 넘어가지 않는다', async () => {
    const w = open(['CONTAINER_ML'])
    await field(w, '수량').setValue('0')
    await press(w, '잘 모르겠어요')
    expect(w.emitted('confirm')).toBeUndefined()
    expect(field(w, '수량').element.value).toBe('0')
  })

  it('열 때와 단계를 옮길 때 제목으로 포커스를 옮긴다', async () => {
    const w = mount(ItemConditionSheet, {
      props: { fields: ['BATTERY_WH', 'BLADE_LENGTH_CM'] },
      attachTo: document.body,
    })
    expect(document.activeElement?.textContent).toBe('배터리 정보 1 / 2')
    await press(w, '잘 모르겠어요')
    await nextTick()
    expect(document.activeElement?.textContent).toBe('날붙이 정보 2 / 2')
    w.unmount()
  })

  it('서버가 받을 수 없는 큰 수량은 이유를 알린다', async () => {
    const w = open(['CONTAINER_ML'], { containerMl: 50 })
    await field(w, '수량').setValue('3000000000')
    expect(w.text()).toContain('1부터 2,147,483,647까지 정수로 적어 주세요.')
  })

  it('스프레이인지 몰라도 용량을 적으면 넘어간다', async () => {
    const w = open(['AEROSOL', 'CONTAINER_ML'])
    await field(w, '용기 표시 용량').setValue('90')
    await submit(w)
    expect(w.emitted('confirm')).toEqual([[{ containerMl: 90 }, 1]])
  })

  it('공구는 종류에 따라 날 길이나 총길이 하나만 묻고 앞 값은 지운다', async () => {
    const w = open(['TOOL_TYPE', 'BLADE_LENGTH_CM'], { toolType: 'DRIVER', bladeLengthCm: 5 })
    expect(field(w, '날 길이 (손잡이 제외)').element.value).toBe('5')
    await choose(w, '그 밖의 공구')
    expect(w.text()).not.toContain('날 길이')
    await field(w, '총길이').setValue('9.55')
    await submit(w)
    expect(w.emitted('confirm')).toEqual([[{ toolType: 'OTHER', toolLengthCm: 9.55 }, 1]])
  })

  it('여러 조건은 한 시트에서 차례로 받고 이전으로 돌아가도 값이 남는다', async () => {
    const w = open(['BATTERY_WH', 'BLADE_LENGTH_CM'])
    expect(w.text()).toContain('배터리 정보 1 / 2')
    await choose(w, 'Wh')
    await field(w, '정격 용량').setValue('37')
    await submit(w)
    expect(w.emitted('confirm')).toBeUndefined()
    expect(w.text()).toContain('날붙이 정보 2 / 2')
    await press(w, '이전')
    expect(field(w, '정격 용량').element.value).toBe('37')
    await submit(w)
    await field(w, '날 길이 (손잡이 제외)').setValue('4')
    await submit(w)
    expect(w.emitted('confirm')).toEqual([[{ batteryWh: 37, bladeLengthCm: 4 }, 1]])
  })

  it('이전으로 돌아가 스프레이가 아니라고 바꾸면 앞서 적은 용량과 수량을 버린다', async () => {
    const w = open(['AEROSOL', 'BLADE_LENGTH_CM'])
    await choose(w, '예')
    await field(w, '용기 표시 용량').setValue('200')
    await field(w, '수량').setValue('3')
    await submit(w)
    await press(w, '이전')
    await choose(w, '아니요')
    await submit(w)
    await field(w, '날 길이 (손잡이 제외)').setValue('4')
    await submit(w)
    expect(w.emitted('confirm')).toEqual([[{ aerosol: false, bladeLengthCm: 4 }, 1]])
  })

  it('잘 모르겠어요는 그 단계의 숫자만 비우고 다음으로 넘어간다', async () => {
    const w = open(['BATTERY_WH', 'TOOL_TYPE'], { batteryWh: 37, toolType: 'DRIVER' })
    await press(w, '잘 모르겠어요')
    expect(w.text()).toContain('공구 정보 2 / 2')
    await press(w, '잘 모르겠어요')
    expect(w.emitted('confirm')).toEqual([[{ toolType: 'DRIVER' }, 1]])
  })

  it('묻지 않은 조건의 저장된 값은 그대로 보낸다', async () => {
    const w = open(['BLADE_LENGTH_CM'], { containerMl: 50 })
    await field(w, '날 길이 (손잡이 제외)').setValue('6')
    await submit(w)
    expect(w.emitted('confirm')).toEqual([[{ containerMl: 50, bladeLengthCm: 6 }, 1]])
  })

  it('취소하면 고친 값을 알리지 않고 저장된 값도 바꾸지 않는다', async () => {
    const initial = { containerMl: 50 }
    const w = open(['CONTAINER_ML'], initial)
    await field(w, '용기 표시 용량').setValue('125')
    await press(w, '취소')
    expect(w.emitted('cancel')).toHaveLength(1)
    expect(w.emitted('confirm')).toBeUndefined()
    expect(initial).toEqual({ containerMl: 50 })
  })
})
