<script setup lang="ts">
import { startItemTimer, trackBeta } from '@/utils/betaEvents'
import { computed, nextTick, ref, useTemplateRef, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import type { components } from '@/api/schema'
import AssigneeField from '@/components/organisms/assignee-field/AssigneeField.vue'
import CarriageBlockSheet from '@/components/organisms/carriage-block-sheet/CarriageBlockSheet.vue'
import ItemConditionField from '@/components/organisms/item-condition-field/ItemConditionField.vue'
import ItemConditionSheet from '@/components/organisms/item-condition-sheet/ItemConditionSheet.vue'
import ItemForm from '@/components/organisms/item-form/ItemForm.vue'
import NeedsPurchaseField from '@/components/organisms/needs-purchase-field/NeedsPurchaseField.vue'
import PageHeader from '@/components/molecules/page-header/PageHeader.vue'
import { useCarriageBlock } from '@/composables/useCarriageBlock'
import { useConditionSheet } from '@/composables/useConditionSheet'
import { useCreateItem, useLeftItemCreate, useNewItemForm } from '@/composables/useCreateItem'
import { useItemFormCarriage } from '@/composables/useCarriagePreview'
import { useStayed } from '@/composables/useStayed'
import { useTripHome } from '@/composables/useTripHome'
import { useTripErrorHandler } from '@/composables/useTripErrorHandler'
import { assigneeOptions } from '@/utils/assignee'
import { isValidItemForm } from '@/utils/itemForm'
import { gramsFromInput } from '@/utils/format'
import { Button } from '@/components/atoms/button'

type CreateItemRequest = components['schemas']['CreateItemRequest']

/**
 * 공용 짐 추가(Figma 1114:14377). 수량은 보내지 않아 1이 된다(log 12/10 '공용 짐 수량').
 * 위치는 위탁으로 시작하고, 위험 품목이면 비운다(S10, #803). 이름을 넣으면 예상 무게를 채워 '예상'을 붙이고, 예상 무게는 보내지 않는다. 준비 방법은 '이미 있어요'로 열고, '새로 사야 해요'일 때만 표시를 보낸다(S21).
 * 가져갈 사람은 '아직 미정'을 고른 채 열고, 그대로 추가하면 담당자 없이 만든다(log 12/11 '공용 짐 추가 · 처음 고른 담당자').
 */
const recordAdded = startItemTimer()
const route = useRoute()
const router = useRouter()
const handleError = useTripErrorHandler()

const tripId = computed(() => String(route.params.tripId))
// 넣기 전에 멤버인지 확인한다. 아니면 토스트와 내 여행으로(log 12/22 '없는 여행방').
// 멤버와 맡은 공용 짐 수도 이 응답으로 센다.
const { home } = useTripHome(tripId)
const { form, selected, suggested } = useNewItemForm('SHARED')
// 공용 짐에는 반입 안내를 두지 않아(Figma 1114:14377) 예상 무게만 쓴다.
const { estimated, conditions, suggestedLocation, locationNeeded } = useItemFormCarriage(
  tripId,
  form,
)
// 미리보기의 위치는 내 개인 짐 기준이라, 공용 짐에도 똑같은 '위험 품목이면 비움'만 따른다.
watch(suggestedLocation, (location) => (suggested.value = location === null ? null : undefined))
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
const sending = ref(false)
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
const covered = computed(() => conditionSheet.value !== null || block.value !== null)

const options = computed(() => {
  if (!home.value) return []
  const { members, sharedItems, me } = home.value
  return assigneeOptions(members, sharedItems, me.memberId, null)
})

const body = computed<CreateItemRequest>(() => {
  const { name, weightText } = form.value
  const weightG = gramsFromInput(weightText)
  return {
    category: 'SHARED',
    name: name.trim(),
    ...(weightG !== null && !estimated.value && { weightG }),
    ...(selected.value && { location: selected.value }),
    ...(needsPurchase.value && { needsPurchase: true }),
    ...(assigneeId.value !== null && { assigneeMemberId: assigneeId.value }),
    ...conditions.body.value,
  }
})

const valid = computed(() => isValidItemForm(form.value))

const createItem = useCreateItem(tripId)
const notifyFailure = useLeftItemCreate()
const trackStay = useStayed()
// 보내는 동안 버튼을 잠그고, 답을 받지 못해 다시 누르면 같은 멱등키로 보낸다.
async function create() {
  if (!valid.value || sending.value) return
  const id = tripId.value
  // 응답을 기다리는 동안 칸이나 방이 바뀔 수 있어 보내기 전에 정한다.
  const sent = body.value
  const selfAssigned = assigneeId.value !== null && assigneeId.value === home.value?.me.memberId
  const stayed = trackStay()
  sending.value = true
  try {
    await createItem(sent)
    recordAdded(id)
    if (selfAssigned) trackBeta({ name: 'self_assigned', tripId: id })
    // 응답 전에 떠났으면 지금 화면을 옮기지 않는다.
    if (stayed()) await router.replace({ name: 'trip-home', params: { tripId: id } })
  } catch (error) {
    if (!stayed()) notifyFailure(error, sent.name)
    else if (!showBlock(error, form.value)) handleError(error)
  } finally {
    sending.value = false
  }
}
</script>

<template>
  <PageHeader
    title="공용 짐 추가"
    :back="{ name: 'trip-home', params: { tripId } }"
    :inert="covered || undefined"
  />
  <main class="flex flex-col gap-6 px-5 pt-4 pb-safe-6" :inert="covered || undefined">
    <ItemForm
      ref="item-form"
      v-model="form"
      :categories="[]"
      shared
      :weight-estimated="estimated"
      :location-needed="locationNeeded"
    >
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
    <NeedsPurchaseField v-model="needsPurchase" />
    <AssigneeField v-if="home" v-model="assigneeId" :options="options" />
    <Button :disabled="!valid || sending" @click="create">공용 짐 추가</Button>
  </main>
  <CarriageBlockSheet
    v-if="block"
    :trip-id="tripId"
    :block="block"
    :fields="conditionFields"
    :conditions="itemConditions"
    @conditions="editConditionsBlocked"
    @edit="editBlocked"
    @leave="router.replace({ name: 'trip-home', params: { tripId } })"
  />
  <ItemConditionSheet
    v-if="conditionSheet"
    :fields="conditionSheet.fields"
    :initial="itemConditions"
    @confirm="confirmConditions"
    @cancel="cancelConditions"
  />
</template>
