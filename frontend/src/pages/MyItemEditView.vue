<script setup lang="ts">
import { trackBeta } from '@/utils/betaEvents'
import { computed, nextTick, ref, useTemplateRef, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ApiError, api, call, itemConflictLatest } from '@/api/client'
import type { components } from '@/api/schema'
import CarriageBlockSheet from '@/components/organisms/carriage-block-sheet/CarriageBlockSheet.vue'
import CarriageDetail from '@/components/organisms/carriage-detail/CarriageDetail.vue'
import CarriageFixSheet from '@/components/organisms/carriage-fix-sheet/CarriageFixSheet.vue'
import CarriageNotice from '@/components/organisms/carriage-notice/CarriageNotice.vue'
import ConfirmSheet from '@/components/molecules/confirm-sheet/ConfirmSheet.vue'
import ItemConditionField from '@/components/organisms/item-condition-field/ItemConditionField.vue'
import ItemConditionSheet from '@/components/organisms/item-condition-sheet/ItemConditionSheet.vue'
import ItemForm, { type ItemFormValue } from '@/components/organisms/item-form/ItemForm.vue'
import ItemAnalysisStatus from '@/components/organisms/item-analysis-status/ItemAnalysisStatus.vue'
import PageHeader from '@/components/molecules/page-header/PageHeader.vue'
import { Button } from '@/components/atoms/button'
import VisibilitySwitch from '@/components/organisms/visibility-switch/VisibilitySwitch.vue'
import { useCarriageBlock } from '@/composables/useCarriageBlock'
import { useCarriageDetail } from '@/composables/useCarriageDetail'
import { useCarriageFix } from '@/composables/useCarriageFix'
import { useItemFormCarriage } from '@/composables/useCarriagePreview'
import { useConditionSheet } from '@/composables/useConditionSheet'
import { useItemAnalysis } from '@/composables/useItemAnalysis'
import { useItemEditTarget } from '@/composables/useItemEditTarget'
import { useMyItems } from '@/composables/useMyItems'
import { useSaveAfterAnalysis } from '@/composables/useSaveAfterAnalysis'
import { useTripErrorHandler } from '@/composables/useTripErrorHandler'
import { useToastStore } from '@/stores/useToastStore'
import { emptyItemForm, isValidItemForm } from '@/utils/itemForm'
import { gInput } from '@/utils/format'
import { withObjectParticle } from '@/utils/josa'

type Item = components['schemas']['ItemResponse']
type UpdateItemRequest = components['schemas']['UpdateItemRequest']

/**
 * 내 짐 수정 · 개인/필수(Figma 1386:7143 · 1386:7218)와 삭제 확인(1122:8561 · 1122:9019).
 * 짐 하나를 주는 API가 없어 내 짐 응답에서 찾는다. 공용 짐은 공용 짐 수정에서 고친다.
 * 미리보기로 예상 무게와 고른 위치의 반입 안내를 보인다. 개수 제한 합계에서는 이 짐을 뺀다(S19·S10).
 * 이름을 고치면 짐 추가와 같은 규칙으로 자동 분석한다(S24). 저장된 이름 그대로면 저절로 분석하지 않는다.
 * 개인 짐만 '동행자에게 공개'를 고친다(S17).
 */
const router = useRouter()
const toast = useToastStore()
const handleError = useTripErrorHandler()

const { target, tripId, isCurrent } = useItemEditTarget()
const { myItems } = useMyItems(tripId)

const item = ref<Item | null>(null)
const form = ref<ItemFormValue>(emptyItemForm())
const visible = ref(false)
const saving = ref(false)
const deleting = ref(false)
const confirmingDelete = ref(false)
/** 이름 확인 시트와 반입 규정 상세가 열린 동안에도 머리글과 본문을 막는다. */
const checkingName = ref(false)
const itemForm = useTemplateRef('item-form')
const deleteButton = useTemplateRef('delete-button')
const {
  phase,
  result: analysis,
  off,
  consent,
  deciding,
  decide,
  run,
  finishName,
  cancel,
} = useItemAnalysis(
  tripId,
  () => ({
    name: form.value.name,
    quantity: form.value.quantity,
    excludeItemId: item.value?.id,
  }),
  { savedName: () => item.value?.name },
)
const {
  previewing,
  loadWeight,
  weightBody,
  estimated,
  notice,
  checked,
  judged,
  chosen,
  nameCheck,
  choose,
  restore,
  catalogItemId,
  verified,
  matched,
  blockedLocations,
  caution,
  dismissCaution,
  quantityHint,
  hasNewFindings,
  conditions,
} = useItemFormCarriage(tripId, form, {
  excludeItemId: () => item.value?.id,
  fillEmpty: () => item.value?.weightG === null || item.value?.weightEstimated === true,
  analysis: () => analysis.value,
  aiWeightG: () => (analysis.value?.weightSource === 'AI' ? analysis.value.unitWeightG : null),
})
/** 저장하면 무게가 비는지. 직접 넣은 무게가 있던 짐은 칸을 비워도 서버가 그 무게를 둔다. */
const weightMissing = computed(
  () =>
    form.value.weightText.trim() === '' &&
    (item.value?.weightG == null || item.value.weightEstimated),
)
const analyzing = computed(() => phase.value === 'ANALYZING')
/** 사전에 있거나 고른 품목이 있으면 분석이 실패해도 미확인이 아니다. */
const failed = computed(
  () => (phase.value === 'FAILED' || phase.value === 'LIMITED') && !matched.value,
)
const declined = computed(
  () => phase.value === 'CONSENT_REQUIRED' && consent.value === false && !matched.value,
)

const noticeRef = useTemplateRef('carriage-notice')
const {
  open: detailOpen,
  route: tripRoute,
  show: showDetail,
  close: closeDetail,
} = useCarriageDetail(tripId, () => notice.value !== null, noticeRef)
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
const sheetOpen = computed(
  () =>
    confirmingDelete.value ||
    checkingName.value ||
    detailOpen.value ||
    fix.value !== null ||
    block.value !== null ||
    conditionSheet.value !== null,
)

// 시트가 닫히면 포커스를 짐 삭제 버튼으로 돌려준다.
watch(confirmingDelete, (open) => {
  if (!open) void nextTick(() => deleteButton.value?.focus())
})

function fill(next: Item) {
  item.value = next
  // 충돌로 최신 값을 다시 채우면 고른 품목도 잊는다. 이름이 같으면 이름 칸 감시가 잊지 않는다(log 12/22 N05).
  choose(null, false)
  loadWeight(next)
  conditions.restore(next)
  form.value = {
    name: next.name,
    quantity: next.quantity,
    weightText: gInput(next.weightG),
    category: next.category,
    location: next.location,
  }
  visible.value = next.visible ?? false
  // 고른 품목으로 저장한 짐이면 그 품목으로 다시 연다(log 12/22 N05).
  restore(next.name, next.catalogItem)
}

function backToList(message?: string) {
  if (!isCurrent()) return
  if (message) toast.show(message)
  return router.replace({
    state: { reviewResult: !!router.options.history.state.reviewItem },
    name: 'my-items',
    params: { tripId: tripId.value },
  })
}

// 처음 한 번만 채운다. 새로고침(S8)이 붙어도 고치던 칸을 덮지 않는다(ADR 0005).
watch(myItems, (response) => {
  if (!response || item.value) return
  const found = response.items.find(
    ({ item: i }) => i.id === target.itemId && i.category !== 'SHARED',
  )
  if (found) fill(found.item)
  else void backToList('짐을 찾을 수 없어요.')
})

/**
 * 바꾼 칸만. 무게 칸이 비면 보내지 않는다(log 12/10 '짐 수정의 빈 무게 칸').
 * 예상 무게 그대로면 보내지 않는다. 이름을 바꾸면 서버가 새 품목의 예상 무게로 바꾼다(log 12/10 '짐 이름 바꾸기').
 */
const changes = computed<Omit<UpdateItemRequest, 'version'>>(() => {
  const before = item.value
  if (!before) return {}
  const { name, quantity, location } = form.value
  // 이름이나 품목을 바꾸면 서버가 예상 무게를 새로 정하거나 비운다. 숫자가 같아도 지금 무게를 함께 보낸다.
  const replaced =
    before.weightEstimated && (name.trim() !== before.name || catalogItemId.value !== undefined)
  return {
    ...(name.trim() !== before.name && { name: name.trim() }),
    ...(quantity !== before.quantity && { quantity }),
    ...((weightBody.value.weightG !== before.weightG || replaced) && weightBody.value),
    ...(location !== before.location && location !== null && { location }),
    ...(before.category === 'PERSONAL' &&
      visible.value !== (before.visible ?? false) && { visible: visible.value }),
    // 이름 확인에서 고른 품목. 서버가 이름으로 다시 찾지 않고 이 품목으로 정한다(log 12/22 N05). null이면 옛 품목을 비운다.
    ...(catalogItemId.value !== undefined && { catalogItemId: catalogItemId.value }),
    ...conditions.body.value,
  }
})

const valid = computed(() => isValidItemForm(form.value))

function handleItemError(error: unknown) {
  if (!isCurrent() || showBlock(error, form.value)) return
  const latest = itemConflictLatest(error)
  if (error instanceof ApiError && latest) {
    toast.show(error.message)
    fill(latest)
  } else if (error instanceof ApiError && error.code === 'ITEM_NOT_FOUND') {
    void backToList(error.message)
  } else {
    handleError(error)
  }
}

async function save() {
  if (!isCurrent() || !item.value || !valid.value || analyzing.value || saving.value) return
  if (Object.keys(changes.value).length === 0) return backToList()
  saving.value = true
  try {
    const { findings } = await call(
      api.PATCH('/trips/{tripId}/items/{itemId}', {
        params: { path: target },
        body: { version: item.value.version, ...changes.value },
      }),
    )
    trackBeta({ name: 'item_edited', tripId: target.tripId })
    if (typeof catalogItemId.value === 'number' && !caution.value)
      trackBeta({ name: 'match_saved', tripId: target.tripId })
    await backToList(
      hasNewFindings(findings)
        ? '저장하는 동안 반입 조건이 바뀌었어요. 내 짐에서 확인해 주세요.'
        : undefined,
    )
  } catch (error) {
    handleItemError(error)
  } finally {
    saving.value = false
  }
}

const saveButton = useTemplateRef('save-button')
const { conditions: itemConditions, fields: conditionFields } = conditions
const conditionStatus = computed(() => conditions.status(form.value.location))
const {
  sheet: conditionSheet,
  checking,
  ask,
  edit: editConditions,
  confirm: confirmConditions,
  cancel: cancelConditions,
} = useConditionSheet({
  form,
  conditions,
  resume: () => submit(),
  editButton: useTemplateRef('condition-field'),
  saveButton,
})
/** 규정 상세의 입력 버튼. 상세가 닫히며 포커스를 돌려준 다음 시트를 연다. */
async function editFromDetail() {
  closeDetail()
  await nextTick()
  await nextTick()
  editConditions()
}
const {
  fix,
  submit,
  later,
  moveTo,
  changeQuantity,
  close: closeFix,
} = useCarriageFix({
  form,
  judged,
  myItems,
  saved: () => item.value,
  ask,
  save,
  opener: saveButton,
})
/** 바꾼 것이 없으면 반입 문제를 묻지 않고 돌아간다. */
const trySave = () => (Object.keys(changes.value).length === 0 ? save() : submit())
const {
  waiting,
  press,
  stop: stopWaiting,
} = useSaveAfterAnalysis({
  name: () => `${tripId.value}\n${form.value.name.trim()}`,
  phase,
  previewing,
  // 주의 품목, 분석 실패, 저절로 뜬 안내는 보고 나서 다시 누르게 한다.
  stopped: () => !!caution.value || failed.value || sheetOpen.value,
  save: trySave,
  button: saveButton,
})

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
    handleItemError(error)
  } finally {
    deleting.value = false
  }
}

const required = computed(() => item.value?.category === 'REQUIRED')
const personal = computed(() => item.value?.category === 'PERSONAL')
const deleteBody = computed(() =>
  required.value
    ? ['모두의 필수 목록에서 사라져요.', '다른 멤버가 이미 체크했어도 함께 사라져요.']
    : ['내 짐에서 사라져요. 목록을 확정했다면 확정이 풀려요.'],
)
</script>

<template>
  <PageHeader
    title="짐 수정"
    :back="{ name: 'my-items', params: { tripId } }"
    :inert="sheetOpen || undefined"
  />
  <main v-if="item" class="flex flex-col gap-6 px-5 pt-4 pb-safe-6" :inert="sheetOpen || undefined">
    <ItemForm
      ref="item-form"
      v-model="form"
      :categories="[]"
      :weight-estimated="estimated"
      :analyzing="analyzing || waiting"
      :name-invalid="failed && !waiting"
      :blocked-locations="blockedLocations"
      :quantity-hint="quantityHint"
      @name-done="!checkingName && catalogItemId == null && finishName()"
      :name-hint="
        required
          ? ['이름을 바꾸면 모두의 목록에서 바뀌어요.', '수량과 무게는 내 것만 바뀌어요.']
          : undefined
      "
    >
      <template #name>
        <!-- 결과 문구가 처음 뜰 때도 낭독기가 읽도록 상태 자리는 늘 두고 안쪽만 바꾼다(CarriageNotice와 같다). -->
        <div role="status">
          <ItemAnalysisStatus
            v-model:open="checkingName"
            :trip-id="tripId"
            :name="form.name"
            :phase="phase"
            :waiting="waiting"
            :result="analysis"
            :name-check="nameCheck"
            :chosen="chosen"
            :caution="caution"
            @dismiss-caution="dismissCaution"
            :matched="matched"
            :consent="consent"
            :deciding="deciding"
            :decide="decide"
            :declined="declined"
            :off="off"
            :weight-missing="weightMissing"
            :verified="verified"
            catalog-to="#catalog-entry"
            sheet-to="#name-check-sheet"
            @run="run"
            @cancel="analyzing ? cancel() : stopWaiting()"
            @choose="choose"
            @direct="itemForm?.focusWeight()"
          />
        </div>
      </template>
      <template #location>
        <CarriageNotice
          ref="carriage-notice"
          :notice="notice"
          class="not-empty:mt-3"
          @detail="showDetail"
        />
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
    <div id="catalog-entry" class="empty:hidden" />
    <VisibilitySwitch v-if="personal" v-model="visible" />
    <div class="flex flex-col gap-3">
      <Button
        ref="save-button"
        :disabled="!valid || analyzing || waiting || saving || checking"
        @mousedown.prevent
        @click="press"
        >{{ failed && !waiting ? '미확인으로 저장' : '저장' }}</Button
      >
      <Button
        ref="delete-button"
        variant="ghost"
        size="md"
        :disabled="saving || checking"
        @click="confirmingDelete = true"
      >
        짐 삭제
      </Button>
      <p v-if="personal" class="text-center text-12 text-muted">
        공개 여부만 바꾸면 확정은 유지돼요
      </p>
    </div>
  </main>
  <div id="name-check-sheet" />
  <ItemConditionSheet
    v-if="conditionSheet"
    :fields="conditionSheet.fields"
    :quantity="form.quantity"
    :initial="itemConditions"
    @confirm="confirmConditions"
    @cancel="cancelConditions"
  />
  <CarriageFixSheet
    v-if="fix"
    :key="fix.kind"
    :fix="fix"
    :busy="saving || checking"
    @later="later"
    @move="moveTo"
    @quantity="changeQuantity"
    @close="closeFix"
  />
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
  <CarriageDetail
    v-if="detailOpen && checked"
    v-bind="checked"
    :route="tripRoute"
    :fields="conditionFields"
    :conditions="itemConditions"
    @close="closeDetail"
    @edit="editFromDetail"
  />
  <ConfirmSheet
    v-if="item && confirmingDelete"
    :title="`${withObjectParticle(item.name)} 지울까요?`"
    :body="deleteBody"
    confirm-label="지우기"
    :busy="deleting"
    @confirm="remove"
    @cancel="confirmingDelete = false"
  />
</template>
