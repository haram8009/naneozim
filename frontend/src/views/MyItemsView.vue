<script setup lang="ts">
import { computed, nextTick, ref } from 'vue'
import { RouterLink, useRoute } from 'vue-router'
import plus from '@/assets/icons/plus.svg'
import AppIcon from '@/components/AppIcon.vue'
import { ApiError, api, call } from '@/api/client'
import type { components } from '@/api/schema'
import MyBagCard from '@/components/MyBagCard.vue'
import MyItemRow from '@/components/MyItemRow.vue'
import MyItemsViewSwitch from '@/components/MyItemsViewSwitch.vue'
import ProgressBar from '@/components/ProgressBar.vue'
import { useItemCheck } from '@/composables/useItemCheck'
import { useMyItems } from '@/composables/useMyItems'
import { useTripErrorHandler } from '@/composables/useTripErrorHandler'
import { useToastStore } from '@/stores/useToastStore'
import { bagGroupTitle, groupByBag, itemIssue, type ItemIssue } from '@/utils/carriage'
import { floorPercent } from '@/utils/format'

type Item = components['schemas']['ItemResponse']
type Category = Item['category']

const groups: { category: Category; label: string }[] = [
  { category: 'SHARED', label: '공용' },
  { category: 'REQUIRED', label: '필수' },
  { category: 'PERSONAL', label: '개인' },
]

/**
 * 내 짐 · 종류별(Figma 1127:4922). 불러오는 동안은 비워 둔다(log 12/10).
 * 가방별 보기(1127:5098)는 기내 · 위탁 · 몸에 지님으로 묶고 위치 없는 짐은 따로 둔다(log 12/13).
 * 금지 줄의 '기내로'는 그 위치로 옮기고 다시 부른다. '목록 확정'은 S19 다음 PR.
 * 꾹 누르기 안내 줄과 끌어 옮기기는 #165(log 12/10). 상자를 누르면 체크한다(S8).
 */
const route = useRoute()
const tripId = computed(() => Number(route.params.tripId))
const { myItems, reload } = useMyItems(tripId, { poll: true })
const { shown, toggle } = useItemCheck(tripId, reload)
const toast = useToastStore()
const handleError = useTripErrorHandler()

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
    response.items.map((entry) => [entry.item.id, itemIssue(entry, response.confirmBlockers)]),
  )
})

/** '기내로'를 누르는 중인 짐. 요청을 겹쳐 보내지 않는다. */
const movingId = ref<number | null>(null)

/**
 * '기내로'. 짐이 먼저 바뀌었거나 사라졌으면 서버 문구를 띄우고 다시 불러 최신 줄을 보인다.
 * 그 밖의 오류는 로그인·입구로 떠날 수 있어 다시 부르지 않는다. 다시 부를 때까지 버튼을 잠근다.
 */
async function move(item: Item, location: NonNullable<Item['location']>) {
  if (movingId.value !== null) return
  movingId.value = item.id
  try {
    await call(
      api.PATCH('/trips/{tripId}/items/{itemId}', {
        params: { path: { tripId: tripId.value, itemId: item.id } },
        body: { version: item.version, location },
      }),
    )
  } catch (error) {
    const stale =
      error instanceof ApiError &&
      (error.code === 'ITEM_VERSION_CONFLICT' || error.code === 'ITEM_NOT_FOUND')
    if (!stale) {
      movingId.value = null
      return handleError(error)
    }
    toast.show(error.message)
  }
  await reload()
  movingId.value = null
  await nextTick()
  // 문제가 사라지면 버튼도 없어지므로 포커스를 그 줄의 이름 링크로 옮긴다.
  document.querySelector<HTMLElement>(`#my-item-${item.id} a`)?.focus()
}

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
  <main class="flex flex-col gap-6 px-5 pt-4 pb-6">
    <div class="flex items-center justify-between gap-3">
      <h1 class="text-26 font-bold text-ink">내 짐</h1>
      <RouterLink
        :to="{ name: 'my-item-create', params: { tripId: route.params.tripId } }"
        aria-label="짐 추가"
        class="flex min-h-11 items-center gap-1 px-2 text-16 font-bold text-ink"
      >
        <AppIcon :src="plus" class="size-5" />
        추가
      </RouterLink>
    </div>
    <template v-if="myItems">
      <section aria-labelledby="packing-progress" class="flex flex-col gap-2">
        <p id="packing-progress" class="text-14 text-muted">
          챙긴 짐<template v-if="progress.total > 0"> · {{ progress.percent }}%</template>
        </p>
        <div class="flex items-end justify-between gap-3">
          <p class="text-20 text-muted">
            <span class="text-40 font-bold text-ink">{{ progress.checked }}</span>
            / {{ progress.total }}
          </p>
          <span class="rounded-pill bg-surface px-2.5 py-1 text-12 font-bold text-ink-2">
            {{ myItems.confirmedAt ? '확정함' : '확정 전' }}
          </span>
        </div>
        <ProgressBar :value="progress.percent" label="챙긴 짐" />
      </section>
      <MyBagCard :trip-id="tripId" :baggage="myItems.baggage" :bag="myItems.bag" />
    </template>
    <!-- 목록 바로 위. 오른쪽에 종류별/가방별 칩(log 12/04 '내 짐 보기 바꾸는 자리'). -->
    <div v-if="myItems" class="flex items-center justify-between gap-3">
      <p class="text-16 font-bold text-ink">짐 {{ myItems.items.length }}개</p>
      <MyItemsViewSwitch v-model="view" />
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
          @check="toggle(item, $event)"
          @move="(location) => move(item, location)"
        />
      </ul>
    </section>
  </main>
</template>
