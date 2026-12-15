<script setup lang="ts">
import { computed, reactive, ref, useId } from 'vue'
import { useRouter } from 'vue-router'
import { api, ApiError, call } from '@/api/client'
import type { components } from '@/api/schema'
import DateRangeField from '@/components/molecules/date-range-field/DateRangeField.vue'
import { useTripErrorHandler } from '@/composables/useTripErrorHandler'
import { todayInSeoul } from '@/utils/calendar'

type Route = components['schemas']['Route']
type TripDraft = components['schemas']['CreateTripRequest']

/**
 * 여행방 만들기 · 처음 진입 / 기본(Figma 1122:5481 · 1122:5542). 여행 유형은 12/18에 받지 않는다(log 12/07).
 * '뒤로'는 돌아갈 화면이 없어 그리지 않는다(log 12/11). 빈 칸이 있으면 버튼을 잠근다.
 * 멱등키가 없는 만들기라 보내는 동안 버튼을 잠근다(log '여행방 만들기 중복 요청').
 */
const router = useRouter()
const handleError = useTripErrorHandler()
const id = useId()

const NAME_MAX = 10
const DRAFT_KEY = 'naneozim:trip-create-draft'
const ISO_DATE = /^\d{4}-\d{2}-\d{2}$/
const routes: { value: Route; label: string }[] = [
  { value: 'DOMESTIC', label: '국내' },
  { value: 'INTERNATIONAL', label: '국제' },
]

function readDraft(): TripDraft | null {
  try {
    const draft: Partial<TripDraft> | null = JSON.parse(
      window.sessionStorage.getItem(DRAFT_KEY) ?? 'null',
    )
    if (!draft) return null
    const { destination, route, startDate, endDate, hostName } = draft
    if (
      typeof destination !== 'string' ||
      (route !== 'DOMESTIC' && route !== 'INTERNATIONAL') ||
      typeof startDate !== 'string' ||
      !ISO_DATE.test(startDate) ||
      typeof endDate !== 'string' ||
      !ISO_DATE.test(endDate) ||
      endDate < startDate ||
      typeof hostName !== 'string'
    )
      return null
    return { destination, route, startDate, endDate, hostName }
  } catch {
    return null
  }
}

function storeDraft(draft: TripDraft | null) {
  try {
    if (draft) window.sessionStorage.setItem(DRAFT_KEY, JSON.stringify(draft))
    else window.sessionStorage.removeItem(DRAFT_KEY)
  } catch {
    // 브라우저가 탭 저장소를 막아도 로그인과 방 만들기는 이어 간다.
  }
}

const draft = readDraft()
const form = reactive(
  draft ?? {
    destination: '',
    route: null as Route | null,
    startDate: null as string | null,
    endDate: null as string | null,
    hostName: '',
  },
)
// 보내기 직전에 다시 센다. 고른 뒤 자정이 지나면 출발일이 어제가 될 수 있다(NT54).
const today = ref(todayInSeoul())
const sending = ref(false)

const pastStart = computed(() => form.startDate !== null && form.startDate < today.value)
const valid = computed(
  () =>
    form.destination.trim() !== '' &&
    form.route !== null &&
    form.startDate !== null &&
    form.endDate !== null &&
    form.hostName.trim() !== '' &&
    !pastStart.value,
)

async function create() {
  today.value = todayInSeoul()
  if (!valid.value || sending.value) return
  const submitted: TripDraft = {
    destination: form.destination,
    route: form.route!,
    startDate: form.startDate!,
    endDate: form.endDate!,
    hostName: form.hostName,
  }
  sending.value = true
  if (draft) storeDraft(submitted)
  try {
    const { tripId } = await call(
      api.POST('/trips', {
        body: {
          ...submitted,
          destination: submitted.destination.trim(),
          hostName: submitted.hostName.trim(),
        },
      }),
    )
    storeDraft(null)
    await router.replace({ name: 'trip-home', params: { tripId } })
  } catch (error) {
    if (error instanceof ApiError && error.code === 'UNAUTHENTICATED') storeDraft(submitted)
    handleError(error)
  } finally {
    sending.value = false
  }
}

const field =
  'h-13.5 w-full rounded-md border border-line-control px-4 text-16 text-ink placeholder:text-muted focus:border-brand focus:outline-none'
</script>

<template>
  <div class="flex min-h-dvh flex-col">
    <header class="flex h-14 items-center justify-center">
      <h1 class="text-20 font-bold text-ink">새 여행방</h1>
    </header>
    <main class="flex flex-1 flex-col gap-6 px-5 pt-2">
      <div class="flex flex-col gap-1.5">
        <label :for="`${id}-destination`" class="text-14 font-bold text-ink">어디로 가나요?</label>
        <input
          :id="`${id}-destination`"
          v-model="form.destination"
          maxlength="20"
          autocomplete="off"
          placeholder="예: 도쿄, 제주"
          :class="field"
        />
      </div>

      <fieldset class="flex flex-col gap-1.5">
        <legend class="pb-1.5 text-14 font-bold text-ink">국내와 국제 중 어디인가요?</legend>
        <div class="flex h-13 rounded-md bg-surface p-0.75">
          <label
            v-for="option in routes"
            :key="option.value"
            class="flex flex-1 cursor-pointer items-center justify-center rounded-sm text-16 font-medium text-muted has-checked:bg-paper has-checked:font-bold has-checked:text-ink has-focus-visible:outline-2 has-focus-visible:outline-brand"
          >
            <input
              v-model="form.route"
              type="radio"
              :name="`${id}-route`"
              :value="option.value"
              class="sr-only"
            />{{ option.label }}
          </label>
        </div>
        <p class="text-14 text-muted">짐 목록과 반입 기준이 달라져요.</p>
      </fieldset>

      <DateRangeField
        v-model:start-date="form.startDate"
        v-model:end-date="form.endDate"
        :today="today"
        :error="pastStart ? '출발일은 오늘이나 이후여야 해요' : undefined"
      />

      <div class="flex flex-col gap-1.5">
        <label :for="`${id}-name`" class="text-14 font-bold text-ink">여행방에서 쓸 내 이름</label>
        <div class="relative">
          <input
            :id="`${id}-name`"
            v-model="form.hostName"
            :maxlength="NAME_MAX"
            autocomplete="off"
            placeholder="예: 시온"
            :aria-describedby="`${id}-count`"
            :class="field"
            class="pr-16"
          />
          <span
            :id="`${id}-count`"
            class="absolute top-1/2 right-4 -translate-y-1/2 text-14 text-muted"
          >
            {{ form.hostName.trim().length }}/{{ NAME_MAX }}
          </span>
        </div>
      </div>
    </main>
    <footer class="sticky bottom-0 bg-paper px-5 pt-3 pb-safe-7">
      <button
        type="button"
        class="h-13.5 w-full rounded-md bg-brand text-16 font-bold text-on-brand disabled:opacity-50"
        :disabled="!valid || sending"
        @click="create"
      >
        여행방 만들기
      </button>
    </footer>
  </div>
</template>
