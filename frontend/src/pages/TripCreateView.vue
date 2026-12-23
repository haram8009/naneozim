<script setup lang="ts">
import { tripNameTooLong } from '@/utils/format'
import { tripCover } from '@/utils/tripCovers'
import { newIdempotencyKey } from '@/utils/expense'
import { useLoginHelp } from '@/composables/useLoginHelp'
import LoginHelp from '@/components/organisms/login-help/LoginHelp.vue'
import { trackBeta } from '@/utils/betaEvents'
import {
  computed,
  nextTick,
  onScopeDispose,
  reactive,
  ref,
  useId,
  useTemplateRef,
  watch,
} from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { api, ApiError, call } from '@/api/client'
import type { components } from '@/api/schema'
import { Field, FieldInput, FieldLabel } from '@/components/molecules/field'
import { useTripErrorHandler } from '@/composables/useTripErrorHandler'
import { todayInSeoul } from '@/utils/calendar'
import { endDemo, inDemo } from '@/utils/betaDemo'
import { Button } from '@/components/atoms/button'
import TripCoverPicker from '@/components/organisms/trip-cover-picker/TripCoverPicker.vue'
import TripInfoFields from '@/components/organisms/trip-info-fields/TripInfoFields.vue'
import PageHeader from '@/components/molecules/page-header/PageHeader.vue'
import InitialItemList, {
  type InitialItemSection,
} from '@/components/organisms/initial-item-list/InitialItemList.vue'

type Route = components['schemas']['Route']
type TripDraft = Omit<components['schemas']['CreateTripRequest'], 'initialItems'> & {
  tripName: string
}
type SuggestedItem = components['schemas']['SuggestedItem']
type SuggestionStatus = components['schemas']['SuggestionStatus']
type ErrorCode = components['schemas']['ErrorCode']

/**
 * 여행방 만들기 · 처음 진입 / 기본(Figma 1122:5481 · 1122:5542). 여행 유형은 12/18에 받지 않는다(log 12/07).
 * '뒤로'는 내 여행에서 열었을 때만 그린다(log 12/22). 다른 곳에서 열면 돌아갈 화면이 없다. 빈 칸이 있으면 버튼을 잠근다.
 * 보내는 동안 버튼을 잠그고, 만든 뒤에는 다시 보내지 않는다. 답을 받지 못해 다시 보내면 같은 멱등키를 쓴다(#758).
 */
const guest = useLoginHelp()
const route = useRoute()
const router = useRouter()
const handleError = useTripErrorHandler()

/** 내 여행에서 열었으면 그 주소. 짐 고르기 단계로 가면 기록의 앞 주소가 바뀌므로 처음 열 때 한 번 읽는다. */
function openedFromTrips() {
  const { back } = router.options.history.state
  if (typeof back !== 'string') return undefined
  return ['my-trips', 'trips'].includes(String(router.resolve(back).name)) ? back : undefined
}
const backTo = openedFromTrips()
const id = useId()

const NAME_MAX = 10
const DRAFT_KEY = 'naneozim:trip-create-draft'
const ISO_DATE = /^\d{4}-\d{2}-\d{2}$/
const UUID = /^[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}$/

function readDraft(): { draft: TripDraft; key: string | undefined } | null {
  try {
    const draft: (Partial<TripDraft> & { key?: unknown }) | null = JSON.parse(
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
    return {
      draft: {
        tripName: typeof draft.tripName === 'string' ? draft.tripName : '',
        destination,
        route,
        startDate,
        endDate,
        hostName,
        coverId: tripCover(draft.coverId)?.id,
      },
      key: typeof draft.key === 'string' && UUID.test(draft.key) ? draft.key : undefined,
    }
  } catch {
    return null
  }
}

function storeDraft(draft: TripDraft | null) {
  try {
    if (draft) window.sessionStorage.setItem(DRAFT_KEY, JSON.stringify({ ...draft, key }))
    else window.sessionStorage.removeItem(DRAFT_KEY)
  } catch {
    // 브라우저가 탭 저장소를 막아도 로그인과 방 만들기는 이어 간다.
  }
}

const restored = readDraft()
/**
 * 이 화면에서 만들 방의 멱등키. 답을 받지 못했으면 방이 이미 생겼을 수 있어, 폼을 고쳐 다시 눌러도 같은 키를 쓴다.
 * 그때 서버는 처음 만든 방을 주고 고친 내용은 방에서 고친다(#744와 같다).
 */
let key = newIdempotencyKey()
let keyUsed = false
const draft = restored?.draft
/** `form`이 `draft`를 그대로 고치므로 처음 내용을 따로 남긴다. */
const restoredContent = JSON.stringify(draft)
const form = reactive(
  draft ?? {
    tripName: '',
    destination: '',
    route: null as Route | null,
    startDate: null as string | null,
    endDate: null as string | null,
    hostName: '',
    coverId: undefined as number | undefined,
  },
)
// 보내기 직전에 다시 센다. 고른 뒤 자정이 지나면 출발일이 어제가 될 수 있다(NT54).
const today = ref(todayInSeoul())
const sending = ref(false)
const choosingDates = ref(false)

const pastStart = computed(() => form.startDate !== null && form.startDate < today.value)
const valid = computed(
  () =>
    form.tripName.trim() !== '' &&
    !tripNameTooLong(form.tripName) &&
    form.destination.trim() !== '' &&
    form.route !== null &&
    form.startDate !== null &&
    form.endDate !== null &&
    form.hostName.trim() !== '' &&
    !pastStart.value,
)

/**
 * 처음 짐 고르기(Figma 초기 짐 고르기 · 방 만들기 1314:5110, log 12/21). '다음'을 누르면 같은 화면의
 * `?step=items`로 가서 공용·필수 짐 제안을 부르고, 고른 짐으로 방을 만든다. 제안은 화면에만 있으므로
 * 새로고침으로 제안 없이 이 단계에 들어오면 폼으로 돌린다.
 */
type Phase = 'loading' | 'list' | 'failed' | 'retrying' | 'failedAgain'
const picking = computed(() => route.query.step === 'items')
const phase = ref<Phase>('loading')
const shown = ref<{ status: SuggestionStatus; items: SuggestedItem[] } | null>(null)
/** 추천을 못 만들었을 때 받은 기본 짐. 요청이 아예 실패했으면 null이고 기본 목록 전부로 만든다. */
const fallback = ref<SuggestedItem[] | null>(null)
const checkedIds = ref<Set<number>>(new Set())
let submitted: TripDraft | null = null
/** 응답이 늦게 와도 지금 보이는 단계의 요청만 쓴다. 기본 짐으로 가거나 폼으로 돌아가거나 화면을 떠나면 올린다. */
let requestSeq = 0
/** 지금 불러오는 제안 요청. 화면을 떠나면 끊는다. */
let inflight: AbortController | undefined
onScopeDispose(() => {
  requestSeq += 1
  inflight?.abort()
})

/** '다음'으로 들어올 때만 true. 기기 뒤로·앞으로로 들어오면 고친 폼과 어긋날 수 있어 폼으로 돌린다. */
let entering = false
if (picking.value) void router.replace({ name: 'trip-create' })
watch(picking, (now) => {
  if (!now) requestSeq += 1
  else if (!entering) void router.replace({ name: 'trip-create' })
  entering = false
})

/** 단계가 바뀌면 제목으로 포커스를 옮겨 화면 낭독기가 새 상태를 읽게 한다. */
const heading = useTemplateRef('heading')
watch([picking, phase], () => void nextTick(() => heading.value?.focus()))

const suggestionInput = (d: TripDraft) => ({
  destination: d.destination.trim(),
  route: d.route,
  startDate: d.startDate,
  endDate: d.endDate,
})

/** 여행지를 알아봐도(READY) 맞는 추천 짐이 없을 수 있다. 제목과 버튼은 상태가 아니라 목록으로 정한다(#773). */
const hasRecommended = computed(() => !!shown.value?.items.some((item) => item.recommended))
const title = computed(() => {
  if (phase.value === 'failed' || phase.value === 'retrying') return '추천 짐을 불러오지 못했어요'
  if (phase.value === 'failedAgain') return '이번에도 불러오지 못했어요'
  if (phase.value === 'list' && !hasRecommended.value) return '기본 짐으로 시작할까요?'
  return '추천 짐으로 시작할까요?'
})
const subtitle = computed(() => {
  if (phase.value === 'loading' && submitted) {
    const month = Number(submitted.startDate.slice(5, 7))
    return `${month}월 ${submitted.destination.trim()}에 맞는 짐을 찾는 중이에요…`
  }
  if (phase.value === 'list' && shown.value?.status === 'NONE')
    return '여행지 정보를 찾지 못해 기본 짐만 보여드려요'
  return null
})

async function next() {
  if (created.value) return goHome(created.value)
  today.value = todayInSeoul()
  if (!valid.value || sending.value) return
  submitted = {
    tripName: form.tripName,
    destination: form.destination,
    route: form.route!,
    startDate: form.startDate!,
    endDate: form.endDate!,
    hostName: form.hostName,
    coverId: form.coverId,
  }
  // 로그인하고 돌아왔으면 임시 저장의 키를 잇는다. 다른 여행으로 고쳤으면 새 방이다(#758).
  if (!keyUsed && restored?.key && JSON.stringify(submitted) === restoredContent) key = restored.key
  if (draft) storeDraft(submitted)
  entering = true
  await router.push({ name: 'trip-create', query: { step: 'items' } })
  void load(false)
}

/**
 * 폼으로 돌려 서버 문구를 보일 오류. 401은 입력을 남기고 로그인으로, 400은 입력을 고치게,
 * 403(CSRF)은 새로 고치게 한다. 그 밖의 오류(끊김, 404, 5xx)는 추천을 못 만든 것과 같이 다룬다.
 */
const BACK_TO_FORM = new Set<ErrorCode>(['UNAUTHENTICATED', 'INVALID_INPUT', 'FORBIDDEN'])
/** 서버가 4초·8초 안에 FAILED로 답한다. 응답이 아예 멈추면 여유를 더해 브라우저가 끊는다. */
const CLIENT_TIMEOUT_MS = { first: 8_000, retry: 12_000 }

async function backToForm(error: ApiError) {
  if (error.code === 'UNAUTHENTICATED' && submitted) storeDraft(submitted)
  await router.replace({ name: 'trip-create' })
  handleError(error)
}

async function load(retry: boolean) {
  if (!submitted) return
  const seq = ++requestSeq
  phase.value = retry ? 'retrying' : 'loading'
  if (!retry) fallback.value = null
  const failed = retry ? 'failedAgain' : 'failed'
  try {
    const controller = new AbortController()
    inflight = controller
    const timer = setTimeout(
      () => controller.abort(),
      retry ? CLIENT_TIMEOUT_MS.retry : CLIENT_TIMEOUT_MS.first,
    )
    const result = await call(
      api.POST('/packing-suggestions', {
        body: { ...suggestionInput(submitted), retry },
        signal: controller.signal,
      }),
    ).finally(() => clearTimeout(timer))
    if (seq !== requestSeq) return
    if (result.status === 'FAILED') {
      fallback.value = result.items
      phase.value = failed
      return
    }
    show(result.status, result.items)
  } catch (error) {
    if (seq !== requestSeq) return
    // 끊김·서버 오류도 추천을 못 만든 것과 같다. 어느 경우에도 방은 만들 수 있다(S5).
    if (error instanceof ApiError && BACK_TO_FORM.has(error.code)) return backToForm(error)
    phase.value = failed
  }
}

/** 만드는 방의 분류. 일반 방은 서버가 REAL로 둔다(log 12/22 '여행방 실제·모의 분류'). */
const newCohort = () => (inDemo() ? 'DEMO' : 'REAL')

function show(status: SuggestionStatus, items: SuggestedItem[]) {
  if (items.some((item) => item.recommended))
    trackBeta({ name: 'suggestion_shown', cohort: newCohort() })
  shown.value = { status, items }
  checkedIds.value = new Set(items.filter((i) => !i.recommended).map((i) => i.catalogItemId))
  phase.value = 'list'
}

function proceedWithDefaults() {
  requestSeq += 1
  if (fallback.value) show('FAILED', fallback.value)
  else void create(null)
}

function toggle(catalogItemId: number, checked: boolean) {
  const ids = new Set(checkedIds.value)
  if (checked) ids.add(catalogItemId)
  else ids.delete(catalogItemId)
  checkedIds.value = ids
}

/** 공용·필수 칸. 불러오는 동안은 Figma(1314:5216)의 빈 줄 너비로 보인다. */
const sections = computed<InitialItemSection[]>(() => {
  const items = phase.value === 'list' ? (shown.value?.items ?? []) : null
  const of = (category: SuggestedItem['category']) =>
    items && items.filter((i) => i.category === category)
  return [
    {
      id: 'shared',
      title: '공용 짐',
      items: of('SHARED'),
      skeleton: ['w-30', 'w-24', 'w-35', 'w-27.5'],
    },
    { id: 'required', title: '필수 짐', items: of('REQUIRED'), skeleton: ['w-22.5', 'w-32.5'] },
  ]
})

const chosenIds = () =>
  (shown.value?.items ?? []).map((i) => i.catalogItemId).filter((id) => checkedIds.value.has(id))
const defaultIds = () =>
  (shown.value?.items ?? []).filter((i) => !i.recommended).map((i) => i.catalogItemId)

/** 이미 만든 방. 여행방 홈을 열지 못하면(끊김·새 배포) 이 화면에 남으므로, 다시 눌러도 만들지 않고 그 방으로 간다(#744). */
const created = ref<string | null>(null)
/** 방장도 방을 만든 직후 홈에서 개인 짐을 고른다(log 12/21). 열지 못한 것은 App이 알린다(#730). */
const goHome = (tripId: string) =>
  router
    .replace({ name: 'trip-home', params: { tripId }, state: { pickInitialItems: true } })
    .catch(() => undefined)

/** 고른 짐으로 만든다. null이면 `initialItems` 없이 기본 목록 전부다(제안을 하나도 받지 못한 경우). */
async function create(catalogItemIds: number[] | null) {
  if (created.value) return goHome(created.value)
  if (!submitted || sending.value) return
  const cohort = newCohort()
  sending.value = true
  keyUsed = true
  try {
    const { tripId } = await call(
      api.POST('/trips', {
        params: { header: { 'Idempotency-Key': key } },
        body: {
          ...suggestionInput(submitted),
          tripName: submitted.tripName.trim(),
          hostName: submitted.hostName.trim(),
          coverId: submitted.coverId,
          ...(catalogItemIds && { initialItems: { catalogItemIds } }),
          // 모의 시작 경로로 온 방만 DEMO다. 일반 방은 보내지 않고 서버가 REAL로 둔다(log 12/22)
          ...(cohort === 'DEMO' && { betaCohort: cohort }),
        },
      }),
    )
    created.value = tripId
    trackBeta({ name: 'trip_saved', cohort })
    if (
      shown.value?.items.some(
        (item) => item.recommended && catalogItemIds?.includes(item.catalogItemId),
      )
    )
      trackBeta({ name: 'suggestion_saved', cohort })
    storeDraft(null)
    endDemo()
    await goHome(tripId)
  } catch (error) {
    // 고른 짐을 거절하면(저장된 제안이 바뀜) 폼에서 '다음'으로 제안을 다시 부르게 한다(NT104).
    if (error instanceof ApiError && BACK_TO_FORM.has(error.code)) await backToForm(error)
    else handleError(error)
  } finally {
    sending.value = false
  }
}
</script>

<template>
  <div v-if="picking" class="flex min-h-dvh flex-col">
    <PageHeader title="새 여행방" center @back="router.back()" />
    <main class="flex flex-1 flex-col px-5 pt-2 pb-6">
      <h2
        ref="heading"
        tabindex="-1"
        class="text-20 font-bold text-ink outline-none"
        :aria-describedby="subtitle ? `${id}-subtitle` : undefined"
      >
        {{ title }}
      </h2>
      <p v-if="subtitle" :id="`${id}-subtitle`" class="pt-1.5 text-14 text-brand-ink">
        {{ subtitle }}
      </p>
      <InitialItemList
        v-if="phase === 'loading' || phase === 'list'"
        class="pt-6"
        :sections="sections"
        :checked-ids="checkedIds"
        @toggle="toggle"
      />
    </main>
    <footer class="sticky bottom-0 bg-paper px-5 pt-3 pb-safe-7">
      <div v-if="phase === 'failed' || phase === 'retrying'" class="flex flex-col gap-2">
        <Button :disabled="phase === 'retrying'" @click="load(true)">
          {{ phase === 'retrying' ? '불러오는 중…' : '다시 불러오기' }}
        </Button>
        <Button variant="secondary" :disabled="sending" @click="proceedWithDefaults">
          기본 짐 목록으로 진행하기
        </Button>
      </div>
      <Button
        v-else-if="phase === 'failedAgain'"
        class="w-full"
        :disabled="sending"
        @click="proceedWithDefaults"
      >
        기본 짐 목록으로 진행하기
      </Button>
      <div v-else class="flex gap-2.5">
        <Button
          v-if="phase === 'list' && hasRecommended"
          class="flex-1"
          variant="secondary"
          :disabled="sending"
          @click="create(defaultIds())"
        >
          기본 짐만 쓰기
        </Button>
        <Button class="flex-1" :disabled="phase !== 'list' || sending" @click="create(chosenIds())">
          선택한 짐으로 설정
        </Button>
      </div>
    </footer>
  </div>
  <div v-else class="flex min-h-dvh flex-col">
    <PageHeader v-if="backTo" title="새 여행방" center :back="backTo" />
    <header
      v-else
      class="sticky top-0 z-10 flex h-14 shrink-0 items-center bg-paper justify-center"
    >
      <h1 class="text-20 font-bold text-ink">새 여행방</h1>
    </header>
    <main class="flex flex-1 flex-col gap-6 px-5 pt-2">
      <TripInfoFields
        creating
        v-model:trip-name="form.tripName"
        v-model:destination="form.destination"
        v-model:route="form.route"
        v-model:start-date="form.startDate"
        v-model:end-date="form.endDate"
        v-model:choosing-dates="choosingDates"
        :today="today"
        route-hint="짐 목록과 반입 기준이 달라져요."
        :date-error="pastStart ? '출발일은 오늘이나 이후여야 해요' : undefined"
      />

      <Field>
        <FieldLabel>여행방에서 쓸 내 이름</FieldLabel>
        <FieldInput
          v-model="form.hostName"
          :maxlength="NAME_MAX"
          autocomplete="off"
          placeholder="예: 시온"
          :unit="`${form.hostName.trim().length}/${NAME_MAX}`"
        />
      </Field>
      <TripCoverPicker v-model="form.coverId" />
    </main>
    <footer class="sticky bottom-0 bg-paper px-5 pt-3 pb-safe-7">
      <Button
        class="w-full"
        :disabled="!created && (!valid || choosingDates || sending)"
        @click="next"
      >
        다음
      </Button>
      <LoginHelp v-if="guest" />
    </footer>
  </div>
</template>
