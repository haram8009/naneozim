<script setup lang="ts">
import { startItemTimer, trackBeta } from '@/utils/betaEvents'
import { computed, nextTick, ref, useTemplateRef, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import type { components } from '@/api/schema'
import CarriageBlockSheet from '@/components/organisms/carriage-block-sheet/CarriageBlockSheet.vue'
import CarriageDetail from '@/components/organisms/carriage-detail/CarriageDetail.vue'
import CarriageFixSheet from '@/components/organisms/carriage-fix-sheet/CarriageFixSheet.vue'
import CarriageNotice from '@/components/organisms/carriage-notice/CarriageNotice.vue'
import ItemConditionField from '@/components/organisms/item-condition-field/ItemConditionField.vue'
import ItemConditionSheet from '@/components/organisms/item-condition-sheet/ItemConditionSheet.vue'
import ItemForm from '@/components/organisms/item-form/ItemForm.vue'
import ItemAnalysisStatus from '@/components/organisms/item-analysis-status/ItemAnalysisStatus.vue'
import PageHeader from '@/components/molecules/page-header/PageHeader.vue'
import { Button } from '@/components/atoms/button'
import VisibilitySwitch from '@/components/organisms/visibility-switch/VisibilitySwitch.vue'
import { useCarriageBlock } from '@/composables/useCarriageBlock'
import { useCarriageDetail } from '@/composables/useCarriageDetail'
import { useCarriageFix } from '@/composables/useCarriageFix'
import { useItemFormCarriage } from '@/composables/useCarriagePreview'
import { useConditionSheet } from '@/composables/useConditionSheet'
import { useCreateItem, useLeftItemCreate, useNewItemForm } from '@/composables/useCreateItem'
import { useItemAnalysis } from '@/composables/useItemAnalysis'
import { useMyItems } from '@/composables/useMyItems'
import { useTripErrorHandler } from '@/composables/useTripErrorHandler'
import { useSaveAfterAnalysis } from '@/composables/useSaveAfterAnalysis'
import { useStayed } from '@/composables/useStayed'
import { useToastStore } from '@/stores/useToastStore'
import { isValidItemForm } from '@/utils/itemForm'

type CreateItemRequest = components['schemas']['CreateItemRequest']

/**
 * 내 짐 추가 · 개인/필수(Figma 1122:9111 · 1122:9181).
 * 무게를 비우면 서버가 품목의 예상 무게를 채운다(api.md 짐).
 * 이름을 넣으면 예상 무게를 미리 채우고, 고른 위치의 반입 안내를 위치 칸 아래에 보인다(S19·S10).
 * 이름 입력을 마치면 자동으로 분석해 사전에 없는 이름의 예상 무게와 후보를 받는다(S24). 고른 품목은 `catalogItemId`로 보낸다(N05).
 * 분석하는 동안 추가는 기다리고, 취소하거나 실패하면 바로 추가할 수 있다.
 * 추가를 누를 때 금지된 위치나 수량 초과면 시트로 먼저 묻는다(R06).
 * 개인 짐은 '동행자에게 공개'를 고르고 처음은 비공개다. 켰을 때만 `visible`을 보낸다(S17).
 */
const recordAdded = startItemTimer()
const route = useRoute()
const router = useRouter()
const handleError = useTripErrorHandler()
const toast = useToastStore()

const tripId = computed(() => String(route.params.tripId))
// 넣기 전에 멤버인지 확인한다. 아니면 토스트와 내 여행으로(log 12/22 '없는 여행방').
const { myItems } = useMyItems(tripId)
const { form, selected, suggested } = useNewItemForm('PERSONAL', myItems)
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
} = useItemAnalysis(tripId, () => ({ name: form.value.name, quantity: form.value.quantity }))
const {
  suggestedLocation,
  locationNeeded,
  previewing,
  estimated,
  weightBody,
  notice,
  checked,
  judged,
  chosen,
  nameCheck,
  choose,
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
  analysis: () => analysis.value,
  aiWeightG: () => (analysis.value?.weightSource === 'AI' ? analysis.value.unitWeightG : null),
})
watch(suggestedLocation, (location) => (suggested.value = location))
const weightMissing = computed(() => form.value.weightText.trim() === '')
const analyzing = computed(() => phase.value === 'ANALYZING')
/** 사전에 있거나 고른 품목이 있으면 분석이 실패해도 미확인이 아니다. */
const failed = computed(
  () => (phase.value === 'FAILED' || phase.value === 'LIMITED') && !matched.value,
)
/** 전송을 거절해 자동 분석이 꺼져 있는지 */
const declined = computed(
  () => phase.value === 'CONSENT_REQUIRED' && consent.value === false && !matched.value,
)
const submitLabel = computed(() =>
  waiting.value
    ? '추가'
    : failed.value
      ? '미확인으로 저장'
      : declined.value
        ? '직접 등록하기'
        : '추가',
)
const noticeRef = useTemplateRef('carriage-notice')
const {
  open: detailOpen,
  route: tripRoute,
  show: showDetail,
  close: closeDetail,
} = useCarriageDetail(tripId, () => notice.value !== null, noticeRef)
const visible = ref(false)
/** 이름 확인 시트나 반입 규정 상세, 반입 시트가 열린 동안 머리글과 본문을 막는다(`covered`). */
const checkingName = ref(false)
const itemForm = useTemplateRef('item-form')
const { block, showBlock, closeBlock } = useCarriageBlock({ saved: false })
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
const covered = computed(
  () =>
    checkingName.value ||
    detailOpen.value ||
    fix.value !== null ||
    block.value !== null ||
    conditionSheet.value !== null,
)
const personal = computed(() => form.value.category === 'PERSONAL')
const sending = ref(false)

const body = computed<CreateItemRequest>(() => {
  const { name, quantity, category } = form.value
  return {
    category,
    name: name.trim(),
    quantity,
    ...weightBody.value,
    ...(selected.value && { location: selected.value }),
    ...(personal.value && visible.value && { visible: true }),
    ...(typeof catalogItemId.value === 'number' && { catalogItemId: catalogItemId.value }),
    ...conditions.body.value,
  }
})

const valid = computed(() => isValidItemForm(form.value))

const createItem = useCreateItem(tripId)
const notifyFailure = useLeftItemCreate()
const trackStay = useStayed()
// 보내는 동안 버튼을 잠그고, 답을 받지 못해 다시 누르면 같은 멱등키로 보낸다.
async function create() {
  if (!valid.value || analyzing.value || sending.value) return
  const id = tripId.value
  const sent = body.value
  const suggestItems = personal.value
  const stayed = trackStay()
  sending.value = true
  try {
    const { findings } = await createItem(sent)
    recordAdded(id)
    if (typeof catalogItemId.value === 'number' && !caution.value)
      trackBeta({ name: 'match_saved', tripId: id })
    if (stayed()) {
      if (hasNewFindings(findings))
        toast.show('저장하는 동안 반입 조건이 바뀌었어요. 내 짐에서 확인해 주세요.')
      await router.replace({ name: 'my-items', params: { tripId: id }, state: { suggestItems } })
    }
  } catch (error) {
    if (!stayed()) notifyFailure(error, sent.name)
    else if (!showBlock(error, form.value)) handleError(error)
  } finally {
    sending.value = false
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
} = useCarriageFix({ form, judged, myItems, ask, save: create, opener: saveButton })
const {
  waiting,
  press,
  stop: stopWaiting,
} = useSaveAfterAnalysis({
  name: () => `${tripId.value}\n${form.value.name.trim()}`,
  phase,
  previewing,
  // 위험 품목의 빈 위치, 주의 품목, 분석 실패, 저절로 뜬 안내는 보고 나서 다시 누르게 한다.
  stopped: () => locationNeeded.value || !!caution.value || failed.value || covered.value,
  save: () => submit(),
  button: saveButton,
})
function keepLocation() {
  selected.value = form.value.location
  return later()
}
</script>

<template>
  <PageHeader
    title="짐 추가"
    :back="{ name: 'my-items', params: { tripId } }"
    :inert="covered || undefined"
  />
  <main class="flex flex-col gap-6 px-5 pt-4 pb-safe-6" :inert="covered || undefined">
    <ItemForm
      ref="item-form"
      v-model="form"
      :categories="['PERSONAL', 'REQUIRED']"
      :weight-estimated="estimated"
      :analyzing="analyzing || waiting"
      :name-invalid="failed && !waiting"
      :blocked-locations="blockedLocations"
      :location-needed="locationNeeded && !notice"
      :quantity-hint="quantityHint"
      @name-done="!checkingName && catalogItemId == null && finishName()"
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
        :disabled="!valid || analyzing || waiting || sending || checking"
        @mousedown.prevent
        @click="press"
        >{{ submitLabel }}</Button
      >
      <p v-if="form.category === 'REQUIRED'" class="text-center text-12 text-muted">
        필수 짐은 모두의 목록에 생기고, 모두의 확정이 풀려요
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
    :busy="sending || checking"
    @later="keepLocation"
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
    @leave="router.replace({ name: 'my-items', params: { tripId } })"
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
</template>
