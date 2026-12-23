import { nextTick, onScopeDispose, ref, type Ref } from 'vue'
import type { ConditionField, ItemConditions } from '@/utils/itemConditions'
import type { ItemFormValue } from '@/utils/itemForm'
import type { ItemConditionsState } from './useItemConditions'

type Focusable = Readonly<Ref<{ focus: () => void } | null>>

/**
 * 추가 조건 시트를 여닫는다(S25, #443). 입력 버튼으로 열면(`edit`) 값만 바꾸고, 저장을 누를 때 열리면(`ask`)
 * 확인한 뒤 저장을 잇는다(`resume`). 취소하면 입력을 남기고 누른 버튼으로 포커스를 돌려준다.
 */
export function useConditionSheet({
  form,
  conditions,
  resume = async () => {},
  editButton,
  saveButton,
}: {
  form: Ref<ItemFormValue>
  conditions: ItemConditionsState
  resume?: () => Promise<unknown>
  editButton: Focusable
  saveButton?: Focusable
}) {
  /** 열린 시트가 물을 조건. 닫혀 있으면 null. 열린 동안 바뀌지 않게 열 때 정한다. */
  const sheet = ref<{ fields: ConditionField[]; saving: boolean } | null>(null)
  /** 저장을 이으려고 다시 확인하는 중 */
  const checking = ref(false)

  /** 확인하는 동안 화면을 떠나면 저장을 잇지 않는다. */
  let left = false
  onScopeDispose(() => (left = true))

  const open = (saving: boolean) => {
    sheet.value = { fields: [...conditions.fields.value], saving }
  }
  async function recheck() {
    checking.value = true
    try {
      await conditions.check()
    } finally {
      checking.value = false
    }
  }
  /** 저장을 멈춰야 하면 true. 물을 것이 있어 시트를 열었거나 이미 확인하는 중이다. */
  function ask(): boolean | Promise<boolean> {
    if (checking.value) return true
    // 기다릴 것이 없으면 바로 답한다. 저장 버튼과 짐 삭제가 잠기기 전에 틈이 생기지 않는다.
    if (conditions.settled()) return openIfUnasked()
    return recheck().then(() => left || openIfUnasked())
  }
  function openIfUnasked() {
    if (!conditions.unasked(form.value.location)) return false
    open(true)
    return true
  }
  function focus(saving: boolean) {
    return nextTick(() => (saving ? saveButton : editButton)?.value?.focus())
  }
  async function confirm(next: ItemConditions, quantity: number | undefined) {
    const saving = !!sheet.value?.saving
    conditions.answer(next)
    if (quantity !== undefined) form.value.quantity = quantity
    sheet.value = null
    if (!saving) return focus(false)
    await recheck()
    if (left) return
    await focus(true)
    await resume()
  }
  function cancel() {
    const saving = !!sheet.value?.saving
    if (saving) conditions.decline()
    sheet.value = null
    void focus(saving)
  }
  return { sheet, checking, ask, edit: () => open(false), confirm, cancel }
}
