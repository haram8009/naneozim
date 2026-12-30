<script setup lang="ts">
import { trackBeta } from '@/utils/betaEvents'
import { computed, nextTick, ref, useTemplateRef, watch } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'
import plus from '@/assets/icons/plus.svg'
import cameraIcon from '@/assets/icons/camera.svg'
import PhotoSheet from '@/components/organisms/photo-sheet/PhotoSheet.vue'
import { useAiPreferences } from '@/composables/useAiPreferences'
import AppIcon from '@/components/atoms/app-icon/AppIcon.vue'
import { ApiError, api, call, confirmationBlockers } from '@/api/client'
import type { components } from '@/api/schema'
import ConfirmIssuesSheet from '@/components/organisms/confirm-issues-sheet/ConfirmIssuesSheet.vue'
import RecommendationSheet from '@/components/organisms/recommendation-sheet/RecommendationSheet.vue'
import InitialItemsSheet from '@/components/organisms/initial-items-sheet/InitialItemsSheet.vue'
import DropDock from '@/components/organisms/drop-dock/DropDock.vue'
import MyBagCard from '@/components/organisms/my-bag-card/MyBagCard.vue'
import MyItemRow from '@/components/organisms/my-item-row/MyItemRow.vue'
import MyItemsViewSwitch from '@/components/organisms/my-items-view-switch/MyItemsViewSwitch.vue'
import ProgressBar from '@/components/atoms/progress-bar/ProgressBar.vue'
import { Button, buttonVariants } from '@/components/atoms/button'
import { useInitialItems } from '@/composables/useInitialItems'
import { useItemCheck } from '@/composables/useItemCheck'
import { useLongPressDrag } from '@/composables/useLongPressDrag'
import { useMyItems } from '@/composables/useMyItems'
import { useTabBarInert } from '@/composables/useTabBarInert'
import { useStayed } from '@/composables/useStayed'
import { useTripErrorHandler } from '@/composables/useTripErrorHandler'
import { useToastStore } from '@/stores/useToastStore'
import {
  bagGroupTitle,
  confirmWarningRows,
  dropTargets,
  groupByBag,
  itemIssue,
  type ItemIssue,
  type ConfirmWarningRow,
} from '@/utils/carriage'
import { floorPercent } from '@/utils/format'

type Item = components['schemas']['ItemResponse']
type ConfirmIssue = components['schemas']['ConfirmIssue']
type Category = Item['category']
type Location = NonNullable<Item['location']>

const groups: { category: Category; label: string }[] = [
  { category: 'SHARED', label: '공용' },
  { category: 'REQUIRED', label: '필수' },
  { category: 'PERSONAL', label: '개인' },
]

/**
 * 내 짐 · 종류별(Figma 1127:4922). 불러오는 동안은 비워 둔다(log 12/10).
 * 가방별 보기(1127:5098)는 기내 · 위탁 · 몸에 지님으로 묶고 위치 없는 짐은 따로 둔다(log 12/13).
 * 금지 줄의 '기내로'는 그 위치로 옮기고 다시 부른다. 목록 끝의 '목록 확정'은 확인할 짐이 있으면
 * 시트(1127:5452)로 한 번 묻고, 확정한 뒤에는 '확정 취소'가 된다(1127:5276, log 12/04 '목록 확정 결과 화면').
 * 줄을 꾹 눌러 들면 위쪽(제목·요약·내 가방 칸·보기 칩) 자리에 놓을 곳 세 칸이 뜨고, 칸에 놓으면 '기내로'와
 * 같게 옮긴다(Figma 1127:5648 · 1127:5845, #165). 가방별 보기에는 꾹 누르기 안내 줄을 두고, 한 번 끌어
 * 옮기면 이 기기에서는 다시 띄우지 않는다(log 12/07, fe_log 12/14). 상자를 누르면 체크한다(S8).
 */
const route = useRoute()
const tripId = computed(() => String(route.params.tripId))
const { myItems, reload } = useMyItems(tripId, { poll: true })
const { shown, toggle } = useItemCheck(tripId, reload)
const toast = useToastStore()
const handleError = useTripErrorHandler()
const trackStay = useStayed()
const photo = ref(false)
const trigger = useTemplateRef('camera')
const ai = useAiPreferences()
void ai.load()
watch(tripId, () => (photo.value = false))
function closePhoto() {
  photo.value = false
  void nextTick(() => trigger.value?.focus())
}

/** 개인 짐을 아직 고르지 않았으면 들어올 때마다(다른 방으로 옮길 때도) 고르는 시트를 띄운다(log 12/21, NT102). */
const initial = useInitialItems(tripId)
watch(tripId, () => void initial.check())
const { suggestions, busy, decide } = initial.recommendations
const router = useRouter()
const afterCreate = !!router.options.history.state.suggestItems
void initial.check(afterCreate)
if (afterCreate) {
  void router.replace({ path: route.fullPath, state: { suggestItems: false }, force: true })
}
const pageTitle = useTemplateRef('page-title')
/** 저절로 뜬 시트라 돌아갈 버튼이 없다. 닫히면(다른 방으로 옮겨 닫혀도) 화면 제목으로 포커스를 돌려준다. */
watch([initial.open, suggestions], ([open, items]) => {
  if (!open && !items.length) void nextTick(() => pageTitle.value?.focus())
})
function closeInitial() {
  initial.close()
}
async function chooseInitial(...args: Parameters<typeof initial.choose>) {
  if (await initial.choose(...args)) void reload()
}

/** 누른 값을 반영한 내 짐. 진행률과 목록은 이 값으로 그린다. */
const items = computed(() => (myItems.value?.items ?? []).map(({ item }) => shown(item)))
const view = ref<'category' | 'bag'>('category')

/** 챙긴 짐 수. 분모는 내 짐 전체(공용·필수·개인)다(S8). */
const progress = computed(() => {
  const checked = items.value.filter((item) => item.checked).length
  const total = items.value.length
  return { checked, total, percent: floorPercent(checked, total) }
})

/** 짐마다 줄에 보일 반입 문제. 두 보기에서 같다(log 12/04 '내 짐 보기 바꾸기'). */
const issues = computed(() => {
  const response = myItems.value
  if (!response) return new Map<number, ItemIssue | null>()
  return new Map<number, ItemIssue | null>(
    response.items.map((entry) => [
      entry.item.id,
      itemIssue(entry, response.confirmBlockers, response),
    ]),
  )
})

/** 요청 중인 일. 같은 요청을 겹쳐 보내지 않는다. */
const confirming = ref(false)
const movingId = ref<number | null>(null)
const reviewing = ref(false)
const resumed = ref(!!router.options.history.state.reviewResult)
const reviewRows = computed(() => {
  const response = myItems.value
  if (!response) return []
  const rows = new Map<string, ConfirmWarningRow>()
  for (const issue of response.confirmBlockers) {
    const entry = response.items.find(({ item }) => item.id === issue.itemId)
    if (!entry) continue
    const key = `item-${entry.item.id}`
    if (rows.has(key)) continue
    const verdict = entry.item.location && entry.carriage?.[entry.item.location]
    const reason = verdict?.reasons.some(({ code }) => code === 'CONDITION_REQUIRED')
      ? '추가 정보가 필요해요'
      : (issues.value.get(entry.item.id)?.text ?? '추가 정보가 필요해요')
    rows.set(key, { key, name: entry.item.name, reason, entry })
  }
  for (const row of confirmWarningRows(response)) {
    const entry = response.items.find(({ item }) => row.key === `item-${item.id}`)
    if (!rows.has(row.key)) rows.set(row.key, { ...row, entry })
  }
  return [...rows.values()]
})

function editIssue(item: Item) {
  const params = { tripId: tripId.value, itemId: item.id }
  const state = { reviewItem: true }
  void router.push(
    item.category === 'SHARED'
      ? { name: 'shared-item-edit', params, query: { from: 'my-items' }, state }
      : { name: 'my-item-edit', params, state },
  )
}
/** '목록 확정'과 '확정 취소'는 같은 버튼이라 바뀌어도 포커스가 남는다. */
const confirmButton = useTemplateRef('confirm-button')
const reviewButton = useTemplateRef('review-button')
useTabBarInert(
  () => photo.value || reviewing.value || initial.open.value || suggestions.value.length > 0,
)

/** 확정 뒤에는 '확인할 짐 보기'로, 확정 전에는 '목록 확정'으로 돌아간다. */
function closeReview() {
  resumed.value = false
  reviewing.value = false
  void nextTick(() => (reviewButton.value ?? confirmButton.value)?.focus())
}

// 수정 후에는 남은 문제를 다시 읽는다. 모두 해결해도 확정은 직접 누른다.
watch(myItems, (response) => {
  if (response && resumed.value && !reviewing.value) {
    reviewing.value = true
    void router.replace({ path: route.fullPath, state: { reviewResult: false }, force: true })
    return
  }
  if (!reviewing.value || confirming.value) return
  if (!response || (!resumed.value && !reviewRows.value.length)) closeReview()
})
watch(tripId, closeReview)

/** 막는 것으로 스크롤하고 그 링크에 포커스를 둔다. 짐이면 그 줄, 허용량 없음이면 '허용량 넣기'가 있는 내 가방 칸. */
function showBlocker(blocker: ConfirmIssue) {
  const target = blocker.itemId === null ? 'my-bag-title' : `my-item-${blocker.itemId}`
  const box = document.getElementById(target)?.closest('li, section')
  box?.scrollIntoView({ block: 'center' })
  box?.querySelector('a')?.focus({ preventScroll: true })
}

/** 막는 것이 있으면 보내지 않고 토스트와 첫 문제로 간다(log 12/13 '막는 것이 있을 때 목록 확정'). */
function startConfirm() {
  const response = myItems.value
  if (!response || confirming.value) return
  const blocker = response.confirmBlockers.find((issue) => issue.itemId === null)
  if (blocker) {
    toast.show('확정하기 전에 고칠 짐이 있어요.')
    return showBlocker(blocker)
  }
  if (response.confirmBlockers.length || response.confirmWarnings.length) reviewing.value = true
  else void confirm()
}

/**
 * 다시 부를 때까지 버튼을 잠근다. 409 `CONFIRMATION_BLOCKED`는 그사이 막는 것이 생긴 것이라
 * 문구를 띄우고 다시 불러 `latest`의 첫 문제로 간다. 그 밖의 오류는 화면을 떠날 수 있어 다시 부르지 않고
 * 포커스만 버튼으로 돌려준다(떠나면 버튼이 없어 아무 일도 없다).
 */
async function confirm() {
  const response = myItems.value
  if (!response || response.confirmedAt || confirming.value || response.confirmBlockers.length)
    return
  const warningVersion = response.confirmWarnings.length ? response.warningVersion : undefined
  confirming.value = true
  const id = tripId.value
  const stayed = trackStay()
  let blocker: ConfirmIssue | undefined
  try {
    await call(
      api.POST('/trips/{tripId}/me/confirmation', {
        body: warningVersion ? { warningVersion } : undefined,
        params: { path: { tripId: id } },
      }),
    )
    trackBeta({ name: 'list_confirmed', tripId: id })
  } catch (error) {
    if (!(error instanceof ApiError && error.code === 'CONFIRMATION_BLOCKED')) {
      confirming.value = false
      if (stayed()) closeReview() // 떠났으면 방이 바뀔 때 이미 닫았다.
      return handleError(error, stayed())
    }
    toast.show(error.message)
    blocker = confirmationBlockers(error)[0]
  }
  await reload()
  confirming.value = false
  resumed.value = false
  reviewing.value = false
  await nextTick()
  if (blocker) showBlocker(blocker)
  else confirmButton.value?.focus()
}

async function cancelConfirm() {
  const stayed = trackStay()
  confirming.value = true
  try {
    await call(
      api.DELETE('/trips/{tripId}/me/confirmation', { params: { path: { tripId: tripId.value } } }),
    )
    await reload()
  } catch (error) {
    handleError(error, stayed())
  } finally {
    confirming.value = false
  }
  if (!stayed()) return
  await nextTick()
  confirmButton.value?.focus()
}

/**
 * '기내로'. 짐이 먼저 바뀌었거나 사라졌으면 서버 문구를 띄우고 다시 불러 최신 줄을 보인다.
 * 그 밖의 오류는 로그인·내 여행으로 떠날 수 있어 다시 부르지 않는다. 다시 부를 때까지 버튼을 잠근다.
 */
async function move(item: Item, location: NonNullable<Item['location']>) {
  if (movingId.value !== null) return
  movingId.value = item.id
  const id = tripId.value
  const stayed = trackStay()
  try {
    await call(
      api.PATCH('/trips/{tripId}/items/{itemId}', {
        params: { path: { tripId: id, itemId: item.id } },
        body: { version: item.version, location },
      }),
    )
    trackBeta({ name: 'item_edited', tripId: id })
  } catch (error) {
    const stale =
      error instanceof ApiError &&
      (error.code === 'ITEM_VERSION_CONFLICT' || error.code === 'ITEM_NOT_FOUND')
    if (!stale) {
      movingId.value = null
      return handleError(error, stayed())
    }
    toast.show(error.message)
  }
  await reload()
  movingId.value = null
  await nextTick()
  // 문제가 사라지면 버튼도 없어지므로 포커스를 그 줄의 이름 링크로 옮긴다.
  document.querySelector<HTMLElement>(`#my-item-${item.id} a`)?.focus()
}

const HINT_KEY = 'naneozim:drag-hint-seen'
/** 이 기기에서 끌어 옮긴 적이 있는지. 사생활 보호 모드처럼 저장소가 막혀 있으면 매번 띄운다. */
const hintSeen = ref(readHintSeen())
function readHintSeen() {
  try {
    return localStorage.getItem(HINT_KEY) === '1'
  } catch {
    return false
  }
}
function rememberHintSeen() {
  hintSeen.value = true
  try {
    localStorage.setItem(HINT_KEY, '1')
  } catch {
    // 저장하지 못해도 이 화면에서는 숨긴다.
  }
}

/** 들 수 있는 짐의 응답 줄. 항공편 없음이면 위치가 필요 없어 끌지 않는다(log 12/14). */
function entryOf(id: number) {
  return myItems.value?.items.find(({ item }) => item.id === id)
}

const { dragging, over, press } = useLongPressDrag<number, Location>({
  canStart: (id) => {
    const entry = entryOf(id)
    return (
      movingId.value === null &&
      !confirming.value &&
      !!entry &&
      !!myItems.value &&
      !!dropTargets(entry, myItems.value)
    )
  },
  // 지금 칸에 놓으면 옮기지 않는다. 그사이 짐이 사라졌으면 놓지 않는다.
  onDrop: (id, location) => {
    const entry = entryOf(id)
    if (!entry || entry.item.location === location) return
    rememberHintSeen()
    void move(entry.item, location)
  },
})

/** 든 짐의 놓을 곳 세 칸. 든 사이 다시 불러도 최신 응답으로 다시 계산한다. */
const targets = computed(() => {
  const entry = dragging.value === null ? undefined : entryOf(dragging.value)
  return entry && myItems.value ? dropTargets(entry, myItems.value) : null
})

// 위쪽을 놓을 곳 칸으로 바꾸거나 되돌리면 목록이 위아래로 밀리므로, 든 줄이 손가락 아래에 남게 스크롤을 맞춘다.
watch(dragging, async (id, previous) => {
  const row = document.getElementById(`my-item-${id ?? previous}`)
  const before = row?.getBoundingClientRect().top
  await nextTick()
  const after = row?.getBoundingClientRect().top
  const scroller = document.scrollingElement
  if (scroller && before !== undefined && after !== undefined) scroller.scrollTop += after - before
})

/** 지금 보기의 묶음. 짐이 있는 묶음만 둔다. */
const sections = computed<
  { key: string; label: string; count: number; detail: string | null; items: Item[] }[]
>(() => {
  if (view.value === 'bag') {
    const noFlight = myItems.value?.baggage?.noFlight ?? false
    return groupByBag(items.value, { noFlight }).map((group) => ({
      key: group.location ?? 'UNSET',
      ...bagGroupTitle(group),
      items: group.items,
    }))
  }
  return groups
    .map(({ category, label }) => {
      const grouped = items.value.filter((item) => item.category === category)
      return { key: category, label, count: grouped.length, detail: null, items: grouped }
    })
    .filter((group) => group.items.length > 0)
})
</script>

<template>
  <main
    class="flex flex-col gap-6 px-5 pt-4 pb-6"
    :inert="photo || reviewing || initial.open.value || suggestions.length > 0"
  >
    <!-- 끄는 동안은 위쪽 대신 놓을 곳 세 칸. 목록을 내려 본 채로 들어도 보이게 위에 붙인다.
         든 사이 다시 불러 짐이 빠지면 칸이 없어지므로 위쪽도 targets 하나로 되돌린다. -->
    <div v-if="targets" class="sticky top-0 z-20 -mx-5 -mt-1 bg-paper px-5 pt-1 pb-2">
      <DropDock :targets="targets" :active="over" />
    </div>
    <header
      v-if="!targets"
      class="sticky top-0 z-10 -mx-5 -mt-4 flex h-14 shrink-0 items-center justify-between gap-3 bg-paper px-5"
    >
      <h1 ref="page-title" tabindex="-1" class="text-26 font-bold text-ink outline-none">내 짐</h1>
      <button
        v-if="myItems && ai.preferences.value?.available?.photo"
        ref="camera"
        class="ml-auto grid size-11 place-items-center text-ink"
        aria-label="사진으로 확인"
        @click="photo = true"
      >
        <AppIcon :src="cameraIcon" class="size-6" />
      </button>
      <RouterLink
        :to="{ name: 'my-item-create', params: { tripId: route.params.tripId } }"
        aria-label="짐 추가"
        class="flex min-h-11 items-center gap-1 px-2 text-16 font-bold text-ink"
      >
        <AppIcon :src="plus" class="size-5" />
        추가
      </RouterLink>
    </header>
    <div
      v-if="myItems && !targets && ai.failed.value"
      class="flex items-center justify-between gap-2 text-14 text-ink"
    >
      <p role="alert">사진 설정을 불러오지 못했어요.</p>
      <Button
        variant="secondary"
        size="md"
        class="shrink-0 px-3"
        :disabled="ai.loading.value"
        @click="ai.load()"
        >다시 불러오기</Button
      >
    </div>
    <template v-if="myItems && !targets">
      <section aria-labelledby="packing-progress" class="flex flex-col gap-2">
        <div class="flex items-center justify-between gap-3">
          <h2 id="packing-progress" class="text-20 font-bold text-ink tabular-nums">
            <span class="sr-only">챙긴 짐</span>
            <template v-if="progress.total"
              >{{ progress.total }}개 중 {{ progress.checked }}개 챙김</template
            >
            <template v-else>아직 짐이 없어요</template>
          </h2>
          <span class="shrink-0 rounded-pill bg-surface px-2.5 py-1 text-12 font-bold text-ink-2">
            {{ myItems.confirmedAt ? '확정함' : '확정 전' }}
          </span>
        </div>
        <ProgressBar v-if="progress.total" :value="progress.percent" label="챙긴 짐" />
      </section>
      <MyBagCard :trip-id="tripId" :baggage="myItems.baggage" :bag="myItems.bag" />
    </template>
    <!-- 짐이 없을 때(Figma 1639:9723). 허용량이 없으면 확정할 수 없으므로 확정해도 된다고 하지 않는다. -->
    <div v-if="myItems && !targets && !items.length" class="flex flex-col gap-4 break-keep">
      <p class="text-16 text-muted">
        옷·충전기처럼 내가 가져갈 짐을 넣어 주세요.
        <template v-if="myItems.baggage && !myItems.confirmedAt">
          <br />가져갈 짐이 없으면 이대로 확정해도 돼요.
        </template>
      </p>
      <RouterLink
        :to="{ name: 'my-item-create', params: { tripId: route.params.tripId } }"
        :class="[buttonVariants(), 'flex items-center justify-center']"
      >
        첫 짐 추가
      </RouterLink>
    </div>
    <!-- 목록 바로 위. 오른쪽에 종류별/가방별 칩(log 12/04 '내 짐 보기 바꾸는 자리'). -->
    <div v-if="myItems && !targets && items.length" class="flex flex-col gap-2">
      <div class="flex items-center justify-between gap-3">
        <p class="text-16 font-bold text-ink">짐 {{ myItems.items.length }}개</p>
        <MyItemsViewSwitch v-model="view" />
      </div>
      <!-- 가방별에만 있는 안내 줄(Figma 1127:5098). 닫기 버튼 없이 회색 글자 한 줄. 항공편 없음이면 끌지 않으므로 없다. -->
      <p
        v-if="view === 'bag' && !hintSeen && !myItems.baggage?.noFlight"
        class="text-14 text-muted"
      >
        짐을 꾹 눌러 다른 가방으로 옮길 수 있어요
      </p>
    </div>
    <section
      v-for="section in sections"
      :key="section.key"
      :aria-labelledby="`my-items-${section.key}`"
    >
      <h2 :id="`my-items-${section.key}`" class="text-14 font-bold text-ink-2">
        {{ section.label }} {{ section.count }}<span class="sr-only">개</span
        ><template v-if="section.detail"> · {{ section.detail }}</template>
      </h2>
      <ul>
        <MyItemRow
          v-for="item in section.items"
          :key="item.id"
          :item="item"
          :trip-id="tripId"
          :issue="issues.get(item.id)"
          :by="view"
          :moving="movingId !== null"
          :lifted="dragging === item.id"
          @pointerdown="press(item.id, $event)"
          @check="toggle(item, $event)"
          @move="(location) => move(item, location)"
        />
      </ul>
    </section>
    <Button
      v-if="myItems?.confirmedAt && reviewRows.length"
      ref="review-button"
      variant="secondary"
      :disabled="confirming"
      @click="startConfirm"
      >확인할 짐 보기</Button
    >
    <Button
      v-if="myItems"
      ref="confirm-button"
      :variant="myItems.confirmedAt || !items.length ? 'secondary' : 'primary'"
      :disabled="confirming"
      @click="myItems.confirmedAt ? cancelConfirm() : startConfirm()"
    >
      {{ myItems.confirmedAt ? '확정 취소' : '목록 확정' }}
    </Button>
  </main>
  <PhotoSheet
    v-if="photo"
    :trip-id="tripId"
    :items="items.filter((item) => item.category === 'PERSONAL')"
    :ai="ai"
    @applied="reload"
    @close="closePhoto"
  />
  <ConfirmIssuesSheet
    v-if="reviewing && myItems"
    :key="myItems.warningVersion"
    :rows="reviewRows"
    :blocked="!!myItems.confirmBlockers.length"
    :confirmed="!!myItems.confirmedAt"
    :result="resumed"
    @edit="editIssue"
    :busy="confirming"
    @confirm="confirm"
    @cancel="closeReview"
  />
  <RecommendationSheet
    v-if="suggestions.length && !reviewing && !initial.open.value"
    @vue:mounted="initial.recommendations.shown"
    :items="suggestions"
    :busy="busy"
    @decide="decide"
  />
  <InitialItemsSheet
    v-if="!reviewing && initial.open.value && initial.destination.value"
    :items="initial.items.value"
    :picker="initial.picker.value"
    :destination="initial.destination.value"
    :busy="initial.sending.value"
    @choose="chooseInitial"
    @close="closeInitial"
  />
</template>
