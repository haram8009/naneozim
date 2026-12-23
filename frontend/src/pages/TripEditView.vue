<script setup lang="ts">
import { computed, onBeforeUnmount, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ApiError, api, call } from '@/api/client'
import type { components } from '@/api/schema'
import { Button } from '@/components/atoms/button'
import PageHeader from '@/components/molecules/page-header/PageHeader.vue'
import TripCoverPicker from '@/components/organisms/trip-cover-picker/TripCoverPicker.vue'
import TripInfoFields from '@/components/organisms/trip-info-fields/TripInfoFields.vue'
import { useTripErrorHandler } from '@/composables/useTripErrorHandler'
import { useTripHome } from '@/composables/useTripHome'
import { useToastStore } from '@/stores/useToastStore'
import { tripNameTooLong, tripTitle } from '@/utils/format'
import { todayInSeoul } from '@/utils/calendar'

/**
 * 여행 정보 수정(Figma 1436:7606, 국내국제 변경 1436:7679, S1, #432). 방 정보의 연필로 연다.
 * 폼 화면이라 다시 불러오지 않는다(fe_log 12/13). 방장이 아니면 방 정보로 돌려보낸다.
 * 국내·국제를 바꾸면 저장할 때 모두의 확정이 풀리므로 미리 알린다. 짐 목록은 그대로다(log 12/22).
 */
type Trip = components['schemas']['TripSummary']

const route = useRoute()
const router = useRouter()
const toast = useToastStore()
const handleError = useTripErrorHandler()
const tripId = computed(() => String(route.params.tripId))
const { home } = useTripHome(tripId)
const info = computed(() => ({ name: 'trip-info', params: { tripId: tripId.value } }))

const form = reactive({
  tripName: '',
  destination: '',
  coverId: undefined as number | undefined,
  route: null as Trip['route'] | null,
  startDate: null as string | null,
  endDate: null as string | null,
})
watch(home, (current) => {
  if (!current) return
  if (!current.me.isHost) return void router.replace(info.value)
  const { destination, route: tripRoute, startDate, endDate } = current.trip
  Object.assign(form, {
    tripName: tripTitle(current.trip),
    destination,
    route: tripRoute,
    startDate,
    endDate,
    coverId: current.trip.coverId ?? undefined,
  })
})

const today = ref(todayInSeoul())
const saved = computed(() => home.value?.trip)
/** 이미 출발한 여행의 출발일. 그대로 두면 다른 것을 고칠 수 있다. */
const departed = computed(() =>
  saved.value && saved.value.startDate < today.value ? saved.value.startDate : undefined,
)
const pastStart = computed(
  () =>
    form.startDate !== null &&
    form.startDate < today.value &&
    form.startDate !== saved.value?.startDate,
)
const routeHint = computed(() =>
  form.route === saved.value?.route
    ? '반입 기준이 달라져요.'
    : '저장하면 반입 기준이 달라져서 모두의 확정이 풀려요.',
)

const choosingDates = ref(false)
const sending = ref(false)
/** 저장하는 사이 화면을 떠났다. 늦은 응답은 알리기만 하고 지금 화면을 옮기지 않는다. */
let left = false
onBeforeUnmount(() => (left = true))
async function save() {
  today.value = todayInSeoul()
  const { route: tripRoute, startDate, endDate } = form
  const tripName = form.tripName.trim()
  const destination = form.destination.trim()
  if (
    sending.value ||
    !tripName ||
    tripNameTooLong(tripName) ||
    !destination ||
    !tripRoute ||
    !startDate ||
    !endDate ||
    pastStart.value
  )
    return
  const now = saved.value
  const coverChanged = form.coverId !== (now?.coverId ?? undefined)
  const infoUnchanged =
    now?.destination === destination &&
    tripTitle(now) === tripName &&
    now.route === tripRoute &&
    now.startDate === startDate &&
    now.endDate === endDate
  if (infoUnchanged && !coverChanged) return void router.replace(info.value)
  sending.value = true
  try {
    await call(
      api.PUT('/trips/{tripId}', {
        params: { path: { tripId: tripId.value } },
        body: infoUnchanged
          ? { coverId: form.coverId ?? null }
          : {
              tripName,
              destination,
              route: tripRoute,
              startDate,
              endDate,
              coverId: coverChanged ? (form.coverId ?? null) : undefined,
            },
      }),
    )
  } catch (error) {
    sending.value = false
    if (left && error instanceof ApiError) return toast.show(error.message)
    if (!(error instanceof ApiError) || error.code !== 'FORBIDDEN') return handleError(error)
    // 그 사이 방장이 바뀌었다. 지금 권한의 방 정보를 보인다.
    toast.show(error.message)
    return void router.replace(info.value)
  }
  // 성공하면 방 정보로 옮길 때까지 버튼을 꺼 둔다.
  toast.show('여행 정보를 고쳤어요.')
  if (left) return
  await router.replace(info.value)
}
</script>

<template>
  <div class="flex min-h-dvh flex-col">
    <PageHeader title="여행 정보 수정" center :back="info" />
    <template v-if="home?.me.isHost">
      <main class="flex flex-1 flex-col gap-6 px-5 pt-2">
        <TripInfoFields
          v-model:trip-name="form.tripName"
          v-model:destination="form.destination"
          v-model:route="form.route"
          v-model:start-date="form.startDate"
          v-model:end-date="form.endDate"
          v-model:choosing-dates="choosingDates"
          :today="today"
          :departed="departed"
          :route-hint="routeHint"
          :date-error="pastStart ? '출발일은 오늘이나 이후여야 해요' : undefined"
        />
        <p class="text-14 text-muted">
          이미 만든 짐 목록은 그대로 유지돼요.
          <span v-if="form.destination.trim() !== saved?.destination"
            >여행지를 바꿔도 개인 짐을 다시 추천하지 않아요.</span
          >
        </p>
        <TripCoverPicker v-model="form.coverId" :disabled="sending" />
      </main>
      <footer class="sticky bottom-0 bg-paper px-5 pt-3 pb-safe-7">
        <Button
          class="w-full"
          :disabled="
            form.tripName.trim() === '' ||
            tripNameTooLong(form.tripName) ||
            form.destination.trim() === '' ||
            pastStart ||
            choosingDates ||
            sending
          "
          @click="save"
        >
          저장
        </Button>
      </footer>
    </template>
  </div>
</template>
