<script setup lang="ts">
import { trackBeta, onReassignment } from '@/utils/betaEvents'
import { computed, nextTick, ref, useId, useTemplateRef, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ApiError, api, call, itemConflictLatest } from '@/api/client'
import type { components } from '@/api/schema'
import AssigneeField from '@/components/organisms/assignee-field/AssigneeField.vue'
import ConfirmSheet from '@/components/molecules/confirm-sheet/ConfirmSheet.vue'
import ExpenseAddSheet from '@/components/organisms/expense-add-sheet/ExpenseAddSheet.vue'
import CarriageBlockSheet from '@/components/organisms/carriage-block-sheet/CarriageBlockSheet.vue'
import ItemConditionField from '@/components/organisms/item-condition-field/ItemConditionField.vue'
import ItemConditionSheet from '@/components/organisms/item-condition-sheet/ItemConditionSheet.vue'
import ItemForm, { type ItemFormValue } from '@/components/organisms/item-form/ItemForm.vue'
import NeedsPurchaseField from '@/components/organisms/needs-purchase-field/NeedsPurchaseField.vue'
import PageHeader from '@/components/molecules/page-header/PageHeader.vue'
import { useCarriageBlock } from '@/composables/useCarriageBlock'
import { useConditionSheet } from '@/composables/useConditionSheet'
import { useItemFormCarriage } from '@/composables/useCarriagePreview'
import { useItemEditTarget } from '@/composables/useItemEditTarget'
import { useTripHome, type TripHome } from '@/composables/useTripHome'
import { useTripErrorHandler } from '@/composables/useTripErrorHandler'
import { useToastStore } from '@/stores/useToastStore'
import { assigneeOptions } from '@/utils/assignee'
import { isValidItemForm } from '@/utils/itemForm'
import { gramsFromInput, gInput } from '@/utils/format'
import { newIdempotencyKey, type ExpenseFields } from '@/utils/expense'
import { withCopula, withObjectParticle } from '@/utils/josa'
import { formatWon } from '@/utils/settlement'
import { Button } from '@/components/atoms/button'

type Item = components['schemas']['ItemResponse']
type UpdateItemRequest = components['schemas']['UpdateItemRequest']

/**
 * 공용 짐 수정 · 지출 없음(Figma 1122:7344)과 삭제 확인(1122:7605).
 * 짐 하나를 주는 API가 없어 홈 응답에서 찾는다. 준비 방법은 다른 칸과 함께 저장한다(S21).
 * 구매 지출이 있으면(1122:7430 · 1122:7517) 준비 방법을 잠근다. 그 지출을 지울 수 있는 사람(등록자·방장)은
 * 빨간 확인(1122:7704)을 거쳐 짐과 지출을 함께 지우고, 다른 멤버에게는 삭제를 잠그고 이유를 보인다(S21).
 * 등록한 사람은 홈 응답에 없어 지출을 한 번 더 불러 찾는다(log 12/14 '구매 지출 등록자 이름').
 * 가져갈 사람은 다른 칸과 함께 PATCH 한 번으로 저장한다. '아직 미정'도 저장하기가 확인이다
 * (log 12/11 '공용 짐 수정 · 담당 비우기', 12/12 '공용 짐 수정의 담당자').
 */
const route = useRoute()
const router = useRouter()
const toast = useToastStore()
const handleError = useTripErrorHandler()

const { target, tripId, isCurrent } = useItemEditTarget()
const { home } = useTripHome(tripId)
/** 연 목록. 내 짐에서 열었으면 내 짐으로, 아니면 홈으로 돌아간다(log 12/10 '내 짐의 공용 짐 줄'). */
const list = computed(() => ({
  state: { reviewResult: !!router.options.history.state.reviewItem },
  name: route.query.from === 'my-items' ? 'my-items' : 'trip-home',
  params: { tripId: tripId.value },
}))

const item = ref<Item | null>(null)
const form = ref<ItemFormValue>({
  name: '',
  quantity: 1,
  weightText: '',
  category: 'SHARED',
  location: null,
})
// 예상 무게는 내 짐 수정과 같은 규칙이다. 공용 짐에는 반입 안내를 두지 않는다(Figma 1122:7344).
const { loadWeight, estimated, conditions } = useItemFormCarriage(tripId, form, {
  excludeItemId: () => item.value?.id,
  fillEmpty: () => item.value?.weightEstimated === true,
})
const { conditions: itemConditions, fields: conditionFields } = conditions
const conditionStatus = computed(() => conditions.status(form.value.location))
const {
  sheet: conditionSheet,
  edit: editConditions,
  confirm: confirmConditions,
  cancel: cancelConditions,
} = useConditionSheet({
  form,
  conditions,
  editButton: useTemplateRef('condition-field'),
})
const needsPurchase = ref(false)
const assigneeId = ref<number | null>(null)
const saving = ref(false)
/** 열린 구매 금액 입력의 멱등키. 닫혀 있으면 null. 실패한 뒤 다시 보내도 같은 값을 쓴다(NT49). */
const purchasing = ref<string | null>(null)
const sendingPurchase = ref(false)
const itemForm = useTemplateRef('item-form')
const { block, showBlock, closeBlock } = useCarriageBlock({ saved: true })
/** 막힌 까닭의 규정 상세에서 용량을 고친다. */
function editConditionsBlocked() {
  closeBlock()
  void nextTick(() => editConditions())
}
/** [물품 수정]. 입력을 남기고 이름 칸으로 돌아간다. */
function editBlocked() {
  closeBlock()
  void nextTick(() => itemForm.value?.focusName())
}
/** 시트가 열려 있으면 뒤 화면을 inert로 막는다. */
const sheetOpen = computed(
  () =>
    confirmingDelete.value ||
    purchasing.value !== null ||
    conditionSheet.value !== null ||
    block.value !== null,
)
const deleting = ref(false)
const confirmingDelete = ref(false)
const deleteButton = useTemplateRef('delete-button')
const needsPurchaseField = useTemplateRef('needs-purchase')
const purchase = computed(() => item.value?.purchaseExpense ?? null)
/** 구매 지출이 있고 지울 수 없는 멤버면 삭제를 잠근다(NT49). 서버도 거부한다. */
const deleteLocked = computed(() => !!purchase.value && !purchase.value.canDelete)
/** 잠금 이유는 등록한 사람을 불러온 뒤(못 불렀으면 이름 없이) 보인다. */
const showLockedReason = computed(() => deleteLocked.value && !registrantLoading.value)
/** 구매 지출을 등록한 사람의 이름. 불러오기 전이나 못 불렀으면 null. */
const registrantName = ref<string | null>(null)
/** 등록한 사람이 탈퇴했는지. 말할 수 없으니 방장만 안내한다(Figma 1447:9347). */
const registrantWithdrawn = ref(false)
/** 등록한 사람을 불러오는 중. 그동안은 이름 없는 문장을 보였다 바꾸지 않게 안내를 비우고 삭제를 잠근다. */
const registrantLoading = ref(false)

watch(
  () => purchase.value?.expenseId,
  async (expenseId) => {
    registrantName.value = null
    registrantWithdrawn.value = false
    registrantLoading.value = expenseId !== undefined
    if (expenseId === undefined) return
    try {
      const expense = await call(
        api.GET('/trips/{tripId}/expenses/{expenseId}', {
          params: { path: { tripId: target.tripId, expenseId } },
        }),
      )
      if (!isCurrent() || purchase.value?.expenseId !== expenseId) return
      const id = expense.registeredByMemberId
      const name = home.value?.members.find((m) => m.memberId === id)?.name ?? null
      if (name === null) {
        // 홈에는 나가지 않은 멤버만 있다. 탈퇴했는지는 경비의 멤버로 안다. 거기에도 없으면(등록만 하고 방을 떠남)
        // 나갔는지 탈퇴했는지 알 수 없어, 언제나 맞는 방장만 안내한다.
        registrantWithdrawn.value = true
        const { members } = await call(
          api.GET('/trips/{tripId}/expenses', { params: { path: { tripId: target.tripId } } }),
        )
        if (!isCurrent() || purchase.value?.expenseId !== expenseId) return
        registrantWithdrawn.value = members.find((m) => m.memberId === id)?.withdrawn ?? true
      }
      registrantName.value = name
    } catch (error) {
      // 지출이 없거나 서버가 답하지 못하면 이름 없이 '등록한 사람'으로 알린다(log 12/14).
      // 로그인 끊김 같은 다른 오류는 공통 처리로 넘긴다.
      const quiet =
        !(error instanceof ApiError) ||
        error.code === 'EXPENSE_NOT_FOUND' ||
        error.code === 'INTERNAL_ERROR'
      if (!quiet && isCurrent()) handleError(error)
    } finally {
      if (purchase.value?.expenseId === expenseId) registrantLoading.value = false
    }
  },
)

// 시트가 닫히면 포커스를 공용 짐 삭제 버튼으로 돌려준다.
watch(confirmingDelete, (open) => {
  if (!open) void nextTick(() => deleteButton.value?.focus())
})

function fill(next: Item) {
  item.value = next
  loadWeight(next)
  conditions.restore(next)
  form.value = {
    name: next.name,
    quantity: next.quantity,
    weightText: gInput(next.weightG),
    category: 'SHARED',
    location: next.location,
  }
  needsPurchase.value = next.needsPurchase ?? false
  assigneeId.value = next.assigneeMemberId
}

/** 칸에는 지금 담당자를 고른 채 두고 '지금 가져가는 사람'은 붙이지 않는다(Figma 1122:7344). */
const options = computed(() => {
  if (!home.value) return []
  const { members, sharedItems, me } = home.value
  return assigneeOptions(members, sharedItems, me.memberId, null)
})

function backToList(message?: string) {
  if (!isCurrent()) return
  if (message) toast.show(message)
  return router.replace(list.value)
}

// 처음 한 번만 채운다. 새로고침(S8)이 붙어도 고치던 칸을 덮지 않는다(ADR 0005).
watch(home, (response) => {
  if (!response || item.value) return
  const found = response.sharedItems.find(({ id }) => id === target.itemId)
  if (found) fill(found)
  else void backToList('짐을 찾을 수 없어요.')
})

/**
 * 바꾼 칸만. 수량은 보내지 않고(log 12/10 '공용 짐 수량'), 무게 칸이 비면 보내지 않는다.
 * 담당자가 바뀌면 서버가 체크를 풀고 위치를 새 담당자의 기본값으로 둔다(보낸 위치보다 앞선다).
 */
const changes = computed<Omit<UpdateItemRequest, 'version'>>(() => {
  const before = item.value
  if (!before) return {}
  const { name, weightText, location } = form.value
  const weightG = gramsFromInput(weightText)
  return {
    ...(name.trim() !== before.name && { name: name.trim() }),
    ...(weightG !== null && weightG !== before.weightG && !estimated.value && { weightG }),
    ...(location !== before.location && location !== null && { location }),
    ...(assigneeId.value !== before.assigneeMemberId && { assigneeMemberId: assigneeId.value }),
    ...conditions.body.value,
    ...(!before.purchaseExpense &&
      needsPurchase.value !== (before.needsPurchase ?? false) && {
        needsPurchase: needsPurchase.value,
      }),
  }
})

const valid = computed(() => isValidItemForm(form.value))

async function handleItemError(error: unknown) {
  if (!isCurrent() || showBlock(error, form.value)) return
  const latest = itemConflictLatest(error)
  if (error instanceof ApiError && latest) {
    toast.show(error.message)
    fill(latest)
  } else if (error instanceof ApiError && error.code === 'ITEM_NOT_FOUND') {
    void backToList(error.message)
  } else if (error instanceof ApiError && error.code === 'PURCHASE_EXPENSE_EXISTS') {
    // 그사이 구매 지출이 생겼다(NT63). 응답에 latest가 없어 다시 불러 지출 있음으로 바꾼다.
    toast.show(error.message)
    await reloadItem()
  } else {
    handleError(error)
  }
}

/**
 * 최신 짐으로 다시 채운다. 저장 충돌(409)이면 폼 전체를(log 12/12 '짐 편집 대상 전환'),
 * keepForm이면(구매 지출 등록 뒤, 삭제가 막혔을 때) 사용자가 고친 칸은 남긴다(refill).
 * version만 바꾸면 그사이 남이 고친 칸을 옛 값으로 덮어쓰게 된다. 짐이 없어졌으면 목록으로.
 * 다시 부르지 못하면 옛 응답으로 되돌리지 않고 폼을 그대로 둔다. 다시 저장하면 서버가 다시 막는다.
 */
async function reloadItem({ keepForm = false } = {}): Promise<boolean> {
  let fresh: TripHome
  try {
    fresh = await call(api.GET('/trips/{tripId}', { params: { path: { tripId: target.tripId } } }))
  } catch {
    return false
  }
  if (!isCurrent()) return false
  home.value = fresh
  const found = fresh.sharedItems.find(({ id }) => id === target.itemId)
  if (!found) void backToList('짐을 찾을 수 없어요.')
  else if (keepForm) refill(found)
  else fill(found)
  return !!found
}

/**
 * 최신 짐으로 다시 채우되 사용자가 고친 칸만 남긴다(log 12/14 '샀어요로 등록한 뒤').
 * 고치지 않은 칸을 옛 값으로 두면 다음 저장이 남이 고친 값을 최신 version으로 덮어쓴다.
 */
function refill(next: Item) {
  const edited = changes.value
  const { name, weightText, location } = form.value
  const chosen = assigneeId.value
  fill(next)
  if ('name' in edited) form.value.name = name
  if ('weightG' in edited) form.value.weightText = weightText
  if ('location' in edited) form.value.location = location
  if ('assigneeMemberId' in edited) assigneeId.value = chosen
  if (edited.conditions) conditions.answer(edited.conditions)
}

/**
 * 구매 금액 입력(Figma 1122:9483). 구매 지출이 없으면 준비 방법과 관계없이 열 수 있다(log 12/13).
 * 결제자는 나, 나눌 사람은 전원으로 연다(S21). 등록하면 이 화면에 남아 지출 있음으로 바꾼다(log 12/14).
 */
function openPurchase() {
  if (!home.value || !item.value || item.value.purchaseExpense) return
  purchasing.value = newIdempotencyKey()
}

/** 취소하면 연 '샀어요'로, 등록돼 지출 있음으로 바뀌었으면 산 사람 안내로 포커스를 돌려준다. */
async function closePurchase() {
  purchasing.value = null
  await nextTick()
  if (item.value?.purchaseExpense) needsPurchaseField.value?.focusFact()
  else needsPurchaseField.value?.focusPurchase()
}

/** 항목은 시트의 글자가 아니라 지금 짐 이름으로 보낸다. 충돌로 다시 채우면 이름이 바뀔 수 있다. */
async function submitPurchase(fields: ExpenseFields) {
  const key = purchasing.value
  if (!isCurrent() || key === null || !item.value || sendingPurchase.value) return
  sendingPurchase.value = true
  try {
    const created = await call(
      api.POST('/trips/{tripId}/expenses', {
        params: { path: { tripId: target.tripId }, header: { 'Idempotency-Key': key } },
        body: {
          ...fields,
          title: item.value.name,
          itemId: item.value.id,
          itemVersion: item.value.version,
        },
      }),
    )
    trackBeta({ name: 'expense_saved', tripId: target.tripId }, key)
    if (!isCurrent()) return
    if (!(await reloadItem({ keepForm: true })) && isCurrent() && item.value) {
      // 다시 부르지 못했으면 등록 응답으로 지출 있음을 보인다. version은 옛 값이라 다음 저장은 서버가 확인한다.
      const payer = home.value?.members.find((m) => m.memberId === created.payerMemberId)
      item.value = {
        ...item.value,
        needsPurchase: true,
        purchaseExpense: {
          expenseId: created.id,
          payerName: payer?.name ?? '',
          // 홈 멤버에는 나가지 않은 멤버만 있다
          payerLeft: false,
          payerWithdrawn: false,
          amountWon: created.amountWon,
          canDelete: created.canEdit,
        },
      }
      needsPurchase.value = true
    }
    await closePurchase()
  } catch (error) {
    if (!isCurrent()) return
    const latest = itemConflictLatest(error)
    if (error instanceof ApiError && latest) {
      // 짐이 바뀌어 보내지 않았다(NT64). 최신 짐으로 채우되 보내지 않은 내 수정은 남긴다.
      toast.show(error.message)
      refill(latest)
      if (home.value) {
        const items = home.value.sharedItems.map((it) => (it.id === latest.id ? latest : it))
        home.value = { ...home.value, sharedItems: items }
      }
      // 그사이 누가 먼저 샀으면 시트를 닫는다. 아니면 다른 요청이라 새 멱등키로 다시 보낸다.
      if (latest.purchaseExpense) await closePurchase()
      else purchasing.value = newIdempotencyKey()
    } else if (error instanceof ApiError && error.code === 'PURCHASE_EXPENSE_EXISTS') {
      // 그사이 다른 사람이 먼저 샀다(NT49). 다시 불러 지출 있음으로 바꾼다.
      toast.show(error.message)
      await reloadItem({ keepForm: true })
      await closePurchase()
    } else if (error instanceof ApiError && error.code === 'ITEM_NOT_FOUND') {
      void backToList(error.message)
    } else {
      handleError(error)
    }
  } finally {
    sendingPurchase.value = false
  }
}

async function save() {
  if (!isCurrent() || !item.value || !valid.value || saving.value) return
  if (Object.keys(changes.value).length === 0) return backToList()
  const reassigned = onReassignment(home.value?.trip, item.value, changes.value.assigneeMemberId)
  // 담당자가 바뀔 때만 changes에 담긴다. 응답을 기다리는 동안 칸이 바뀔 수 있어 보내기 전에 정한다.
  const selfAssigned = changes.value.assigneeMemberId === home.value?.me.memberId
  saving.value = true
  try {
    await call(
      api.PATCH('/trips/{tripId}/items/{itemId}', {
        params: { path: target },
        body: { version: item.value.version, ...changes.value },
      }),
    )
    reassigned?.()
    if (selfAssigned) trackBeta({ name: 'self_assigned', tripId: target.tripId })
    trackBeta({ name: 'item_edited', tripId: target.tripId })
    await backToList()
  } catch (error) {
    // 다시 불러오는 동안에도 저장하기를 잠가 둔다.
    await handleItemError(error)
  } finally {
    saving.value = false
  }
}

async function remove() {
  if (!isCurrent() || !item.value || deleting.value) return
  deleting.value = true
  try {
    await call(
      api.DELETE('/trips/{tripId}/items/{itemId}', {
        params: { path: target },
      }),
    )
    trackBeta({ name: 'item_deleted', tripId: target.tripId })
    await backToList()
  } catch (error) {
    confirmingDelete.value = false
    if (isCurrent() && error instanceof ApiError && error.code === 'FORBIDDEN') {
      // 그사이 권한이 바뀌었으면(방장이 바뀜 등) 다시 불러 지출 있음 · 다른 멤버로 잠근다.
      // 같은 code의 다른 거부(CSRF 등)면 다시 불러도 그대로라 서버 문구만 남는다.
      toast.show(error.message)
      // 저장 충돌이 아니라 삭제가 막힌 것이라 고치던 칸은 남긴다.
      await reloadItem({ keepForm: true })
      // 잠긴 버튼은 포커스를 받지 못해 이유 문단으로 옮긴다.
      if (deleteLocked.value) {
        await nextTick()
        document.getElementById(deleteLockedId)?.focus()
      }
    } else {
      await handleItemError(error)
    }
  } finally {
    deleting.value = false
  }
}

/**
 * 담당자가 있으면 이름을 알린다(S5). 구매 지출이 있으면 지출도 함께 지워진다고 알린다(Figma 1122:7704).
 */
const deleteBody = computed(() => {
  const assignee = home.value?.members.find((m) => m.memberId === item.value?.assigneeMemberId)
  const who = assignee && `담당자는 ${withCopula(assignee.name)}.`
  if (purchase.value) {
    const by = registrantName.value ? `${registrantName.value} 님이 등록한 ` : ''
    const gone = `모두의 목록에서 사라지고, ${by}구매 지출 ${formatWon(purchase.value.amountWon)}원도 함께 지워져요.`
    return who ? [gone, who] : [gone]
  }
  const gone = '모두의 목록에서 사라져요.'
  return [who ? `${gone} ${who}` : gone]
})

/** 지울 수 없는 멤버에게 보이는 이유(Figma 1122:7517). */
const deleteLockedReason = computed(() => {
  const who = registrantName.value ? `${registrantName.value} 님` : '등록한 사람'
  const to = registrantWithdrawn.value ? '방장' : `${who}이나 방장`
  return ['구매 지출이 있어서 이 짐은 지울 수 없어요.', `지우려면 ${to}에게 말해 주세요.`]
})
const deleteLockedId = useId()
</script>

<template>
  <PageHeader title="공용 짐 수정" :back="list" :inert="sheetOpen" />
  <main v-if="item" class="flex flex-col gap-6 px-5 pt-4 pb-safe-6" :inert="sheetOpen">
    <ItemForm ref="item-form" v-model="form" :categories="[]" shared :weight-estimated="estimated">
      <template #location>
        <ItemConditionField
          ref="condition-field"
          :fields="conditionFields"
          :conditions="itemConditions"
          :status="conditionStatus"
          @edit="editConditions"
          @retry="conditions.check"
        />
      </template>
    </ItemForm>
    <NeedsPurchaseField
      ref="needs-purchase"
      v-model="needsPurchase"
      purchasable
      @purchase="openPurchase"
      :purchase-expense="item.purchaseExpense"
      :expense-to="
        purchase
          ? { name: 'expenses', params: { tripId }, query: { expense: purchase.expenseId } }
          : undefined
      "
    />
    <AssigneeField v-model="assigneeId" :options="options" />
    <div class="flex flex-col gap-3">
      <div class="flex gap-3">
        <Button
          ref="delete-button"
          variant="secondary"
          class="flex-1"
          :disabled="saving || deleteLocked || registrantLoading"
          :aria-describedby="showLockedReason ? deleteLockedId : undefined"
          @click="confirmingDelete = true"
        >
          공용 짐 삭제
        </Button>
        <Button class="flex-1" :disabled="!valid || saving" @click="save">저장하기</Button>
      </div>
      <p
        v-if="showLockedReason"
        :id="deleteLockedId"
        tabindex="-1"
        class="text-center text-14 break-keep text-muted"
      >
        {{ deleteLockedReason[0] }}<br />{{ deleteLockedReason[1] }}
      </p>
    </div>
  </main>
  <CarriageBlockSheet
    v-if="block"
    :trip-id="tripId"
    :block="block"
    :fields="conditionFields"
    :conditions="itemConditions"
    @conditions="editConditionsBlocked"
    @edit="editBlocked"
    @leave="backToList()"
  />
  <ItemConditionSheet
    v-if="conditionSheet"
    :fields="conditionSheet.fields"
    :initial="itemConditions"
    @confirm="confirmConditions"
    @cancel="cancelConditions"
  />
  <ExpenseAddSheet
    v-if="item && home && purchasing !== null"
    :members="home.members"
    :payer-member-id="home.me.memberId"
    :item-name="item.name"
    :busy="sendingPurchase"
    @submit="submitPurchase"
    @close="closePurchase"
  />
  <ConfirmSheet
    v-if="item && confirmingDelete"
    :title="`${withObjectParticle(item.name)} 지울까요?`"
    :body="deleteBody"
    :confirm-label="purchase ? '짐과 지출 지우기' : '지우기'"
    :danger="!!purchase"
    :busy="deleting"
    @confirm="remove"
    @cancel="confirmingDelete = false"
  />
</template>
