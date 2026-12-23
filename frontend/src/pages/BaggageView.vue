<script setup lang="ts">
import { trackBeta } from '@/utils/betaEvents'
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { api, call } from '@/api/client'
import PageHeader from '@/components/molecules/page-header/PageHeader.vue'
import { Button } from '@/components/atoms/button'
import { Field, FieldInput, FieldLabel } from '@/components/molecules/field'
import { Segment, SegmentOption } from '@/components/molecules/segment'
import { useMyItems } from '@/composables/useMyItems'
import { useStayed } from '@/composables/useStayed'
import { useTripErrorHandler } from '@/composables/useTripErrorHandler'
import { baggageForm, baggageRequest, type BaggageFormValue } from '@/utils/baggageForm'

/**
 * 수하물 허용량 · 직접 입력(Figma 1122:7825)과 바꾸면 확정 풀림(1122:7804).
 * 허용량을 주는 API가 따로 없어 내 짐 응답의 `baggage`·`confirmedAt`으로 채운다.
 */
const route = useRoute()
const router = useRouter()
const handleError = useTripErrorHandler()
const trackStay = useStayed()

const tripId = computed(() => String(route.params.tripId))
const { myItems } = useMyItems(tripId)

const form = ref<BaggageFormValue | null>(null)
const saving = ref(false)

// 다른 방의 허용량으로 바로 옮기면 이 화면이 다시 쓰인다. 앞 방의 값과 저장 중 상태를 남기지 않는다.
watch(tripId, () => {
  form.value = null
  saving.value = false
})

// 방마다 처음 한 번만 채운다. 새로고침(S8)이 붙어도 고치던 칸을 덮지 않는다(ADR 0005).
watch(myItems, (response) => {
  if (response && !form.value) form.value = baggageForm(response.baggage)
})

const confirmed = computed(() => myItems.value?.confirmedAt != null)
const request = computed(() => (form.value ? baggageRequest(form.value) : null))

async function save() {
  if (!request.value) return
  const id = tripId.value
  // 응답 전에 떠났으면 지금 화면을 옮기거나 바꾸지 않는다.
  const stayed = trackStay()
  saving.value = true
  try {
    await call(
      api.PUT('/trips/{tripId}/me/baggage', {
        params: { path: { tripId: id } },
        body: request.value,
      }),
    )
    trackBeta({ name: 'baggage_saved', tripId: id })
    if (stayed()) await router.replace({ name: 'my-items', params: { tripId: id } })
  } catch (error) {
    handleError(error)
  } finally {
    if (stayed()) saving.value = false
  }
}
</script>

<template>
  <PageHeader title="수하물 허용량" close :back="{ name: 'my-items', params: { tripId } }" />
  <main v-if="form" class="flex flex-col gap-6 px-5 pt-1 pb-safe-6">
    <Segment v-model="form.noFlight" legend="비행기를 타요?">
      <SegmentOption :value="true">항공편 없음</SegmentOption>
      <SegmentOption :value="false">비행기 타요</SegmentOption>
    </Segment>
    <template v-if="!form.noFlight">
      <Field>
        <FieldLabel>기내 허용 무게</FieldLabel>
        <FieldInput v-model="form.cabinKg" unit="kg" inputmode="decimal" placeholder="예: 7" />
      </Field>
      <Field>
        <FieldLabel>위탁 허용 무게</FieldLabel>
        <FieldInput v-model="form.checkedKg" unit="kg" inputmode="decimal" placeholder="예: 15" />
      </Field>
      <Field>
        <FieldLabel>위탁 가방 무게 (선택)</FieldLabel>
        <FieldInput v-model="form.bagWeightKg" unit="kg" inputmode="decimal" placeholder="0" />
      </Field>
    </template>
    <p class="text-14 text-muted break-keep">
      <template v-if="form.noFlight">
        허용량을 넣지 않아도 목록을 확정할 수 있어요.<br />
        반입 검사와 가방 막대는 보이지 않아요.
      </template>
      <template v-else>
        가는 편 기준이에요. 운임마다 다르니 항공권을 확인하세요.<br />
        위탁 수하물이 없으면 0을 넣어요.<br />
        멤버 모두에게 보여요.
      </template>
      <template v-if="confirmed"><br />바꿔서 저장하면 목록 확정이 풀려요.</template>
    </p>
    <Button :disabled="!request || saving" @click="save">저장하기</Button>
  </main>
</template>
