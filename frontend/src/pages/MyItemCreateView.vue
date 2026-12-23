<script setup lang="ts">
import { startItemTimer, trackBeta } from '@/utils/betaEvents'
import { computed, ref, useTemplateRef } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { api, call } from '@/api/client'
import type { components } from '@/api/schema'
import CarriageDetail from '@/components/organisms/carriage-detail/CarriageDetail.vue'
import CarriageFixSheet from '@/components/organisms/carriage-fix-sheet/CarriageFixSheet.vue'
import CarriageNotice from '@/components/organisms/carriage-notice/CarriageNotice.vue'
import ItemForm, { type ItemFormValue } from '@/components/organisms/item-form/ItemForm.vue'
import ItemNameCheck from '@/components/organisms/item-name-check/ItemNameCheck.vue'
import PageHeader from '@/components/molecules/page-header/PageHeader.vue'
import { Button } from '@/components/atoms/button'
import VisibilitySwitch from '@/components/organisms/visibility-switch/VisibilitySwitch.vue'
import { useCarriageDetail } from '@/composables/useCarriageDetail'
import { useCarriageFix } from '@/composables/useCarriageFix'
import { useItemFormCarriage } from '@/composables/useCarriagePreview'
import { useMyItems } from '@/composables/useMyItems'
import { useTripErrorHandler } from '@/composables/useTripErrorHandler'
import { emptyItemForm, isValidItemForm } from '@/utils/itemForm'
import { gramsFromInput } from '@/utils/format'

type CreateItemRequest = components['schemas']['CreateItemRequest']

/**
 * 내 짐 추가 · 개인/필수(Figma 1122:9111 · 1122:9181).
 * 무게와 위치를 비우면 보내지 않는다. 서버가 품목의 예상 무게와 멤버의 기본 위치를 채운다(api.md 짐).
 * 이름을 넣으면 예상 무게를 미리 채우고, 고른 위치의 반입 안내를 위치 칸 아래에 보인다(S19·S10).
 * 사전에 없는 이름이면 이름 칸 아래에서 비슷한 품목을 찾는다(N03, log 12/22). 고른 품목은 `catalogItemId`로 보낸다(N05).
 * 미리 채운 예상 무게는 보내지 않아 서버가 '예상'으로 남긴다.
 * 추가를 누를 때 금지된 위치나 수량 초과면 시트로 먼저 묻는다(R06).
 * 개인 짐은 '동행자에게 공개'를 고르고 처음은 비공개다. 켰을 때만 `visible`을 보낸다(S17).
 */
const recordAdded = startItemTimer()
const route = useRoute()
const router = useRouter()
const handleError = useTripErrorHandler()

const tripId = computed(() => String(route.params.tripId))
// 넣기 전에 멤버인지 확인한다. 아니면 토스트와 내 여행으로(log 12/22 '없는 여행방').
const { myItems } = useMyItems(tripId)
const form = ref<ItemFormValue>(emptyItemForm())
const { estimated, notice, checked, judged, chosen, nameCheck, choose, catalogItemId, catalogOff } =
  useItemFormCarriage(tripId, form)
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
const covered = computed(() => checkingName.value || detailOpen.value || fix.value !== null)
const personal = computed(() => form.value.category === 'PERSONAL')
const sending = ref(false)

const body = computed<CreateItemRequest>(() => {
  const { name, quantity, weightText, category, location } = form.value
  const weightG = gramsFromInput(weightText)
  return {
    category,
    name: name.trim(),
    quantity,
    ...(weightG !== null && !estimated.value && { weightG }),
    ...(location !== null && { location }),
    ...(personal.value && visible.value && { visible: true }),
    ...(catalogItemId.value !== undefined && { catalogItemId: catalogItemId.value }),
  }
})

const valid = computed(() => isValidItemForm(form.value))

// 멱등키가 없는 만들기라 보내는 동안 버튼을 잠근다(frontend/CLAUDE.md).
async function create() {
  if (!valid.value || sending.value) return
  const id = tripId.value
  const suggestItems = personal.value
  sending.value = true
  try {
    await call(
      api.POST('/trips/{tripId}/items', {
        params: { path: { tripId: tripId.value } },
        body: body.value,
      }),
    )
    recordAdded()
    if (catalogItemId.value !== undefined) trackBeta({ name: 'match_saved' })
    if (tripId.value === id && route.name === 'my-item-create')
      await router.replace({ name: 'my-items', params: { tripId: id }, state: { suggestItems } })
  } catch (error) {
    handleError(error)
  } finally {
    sending.value = false
  }
}
const {
  fix,
  submit,
  later,
  moveTo,
  changeQuantity,
  close: closeFix,
} = useCarriageFix({ form, judged, myItems, save: create, opener: useTemplateRef('save-button') })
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
    >
      <template #name>
        <!-- 결과 문구가 처음 뜰 때도 낭독기가 읽도록 상태 자리는 늘 두고 안쪽만 바꾼다(CarriageNotice와 같다). -->
        <div role="status" class="not-empty:mt-3">
          <ItemNameCheck
            v-if="nameCheck"
            v-model:open="checkingName"
            v-model:off="catalogOff"
            :trip-id="tripId"
            :name="form.name"
            :state="nameCheck"
            :chosen="chosen"
            sheet-to="#name-check-sheet"
            @choose="choose"
            @manual="itemForm?.focusWeight()"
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
      </template>
    </ItemForm>
    <VisibilitySwitch v-if="personal" v-model="visible" />
    <div class="flex flex-col gap-3">
      <Button ref="save-button" :disabled="!valid || sending" @click="submit">추가</Button>
      <p v-if="form.category === 'REQUIRED'" class="text-center text-12 text-muted">
        필수 짐은 모두의 목록에 생기고, 모두의 확정이 풀려요
      </p>
    </div>
  </main>
  <div id="name-check-sheet" />
  <CarriageFixSheet
    v-if="fix"
    :key="fix.kind"
    :fix="fix"
    :busy="sending"
    @later="later"
    @move="moveTo"
    @quantity="changeQuantity"
    @close="closeFix"
  />
  <CarriageDetail
    v-if="detailOpen && checked"
    v-bind="checked"
    :route="tripRoute"
    @close="closeDetail"
  />
</template>
