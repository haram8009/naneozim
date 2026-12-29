import { nextTick, ref, type Ref } from 'vue'
import type { components } from '@/api/schema'
import { LOCATIONS, type Location } from '@/utils/carriage'
import { blocked, carriageFix, type CarriageFix } from '@/utils/carriageFix'
import { gramsFromInput } from '@/utils/format'
import type { ItemFormValue } from '@/utils/itemForm'
import type { MyItems } from './useMyItems'

type Schemas = components['schemas']

/**
 * 내 짐 추가·수정에서 저장을 누를 때 반입 문제를 먼저 묻는다(R06, log 12/23).
 * 지금 입력으로 받은 판정(`judged`)이 없으면 기다리지 않고 저장한다. 문제는 내 짐 줄이 알린다.
 * 시트는 저장이 끝날 때까지 열어 두고, 닫히면 저장 버튼(`opener`)으로 포커스를 돌려준다.
 * `saved`는 수정하는 짐의 저장된 값이다. 가방 합계에서 빼고 셈한다.
 */
export function useCarriageFix({
  form,
  judged,
  myItems,
  saved = () => null,
  ask,
  save,
  opener,
}: {
  form: Ref<ItemFormValue>
  judged: Readonly<Ref<{ name: string; carriage: Schemas['CarriageByLocation'] } | null>>
  myItems: Readonly<Ref<MyItems | null>>
  saved?: () => Schemas['ItemResponse'] | null
  /** 먼저 물을 추가 조건이 있으면 그 시트를 열고 true를 준다(S25). 확인하면 `submit`부터 다시 한다. */
  ask: () => boolean | Promise<boolean>
  save: () => Promise<unknown>
  opener: Readonly<Ref<{ focus: () => void } | null>>
}) {
  const fix = ref<CarriageFix | null>(null)

  function bagsWithoutItem() {
    if (!myItems.value) return null
    const { bag, baggage } = myItems.value
    const item = saved()
    const own = item?.location === 'CABIN' ? (item.weightG ?? 0) * item.quantity : 0
    return { bag: { ...bag, cabinTotalG: bag.cabinTotalG - own }, baggage }
  }
  function find() {
    const { quantity, weightText } = form.value
    if (!judged.value) return null
    // 개수 한도는 세 위치에 똑같이 걸린다. 위치를 고르지 않았으면 넣을 수 있는 위치로 수량만 본다(#803).
    const { carriage } = judged.value
    const location = form.value.location ?? LOCATIONS.find((value) => !blocked(carriage[value]))
    if (!location) return null
    const weightG = gramsFromInput(weightText)
    return carriageFix({ ...judged.value, location, quantity, weightG, bags: bagsWithoutItem() })
  }

  function close() {
    fix.value = null
    void nextTick(() => opener.value?.focus())
  }
  async function submit() {
    const asked = ask()
    if (typeof asked === 'boolean' ? asked : await asked) return
    fix.value = find()
    if (!fix.value) await save()
  }
  /** [나중에 수정]은 바꾸지 않고, 변경은 값을 바꾼 뒤 저장한다. */
  async function saveAndClose() {
    await save()
    close()
  }
  async function moveTo(location: Location) {
    form.value.location = location
    if (await ask()) {
      fix.value = null
      return
    }
    const next = find()
    if (next?.kind === 'quantity') fix.value = next
    else await saveAndClose()
  }
  async function changeQuantity(quantity: number) {
    form.value.quantity = quantity
    await saveAndClose()
  }
  return { fix, submit, later: saveAndClose, moveTo, changeQuantity, close }
}
