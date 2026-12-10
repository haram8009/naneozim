<script setup lang="ts">
import { computed } from 'vue'
import { RouterLink, useRoute } from 'vue-router'
import plus from '@/assets/icons/plus.svg'
import AppIcon from '@/components/AppIcon.vue'
import type { components } from '@/api/schema'
import MyBagCard from '@/components/MyBagCard.vue'
import MyItemRow from '@/components/MyItemRow.vue'
import { useMyItems } from '@/composables/useMyItems'
import { floorPercent } from '@/utils/format'

type Category = components['schemas']['ItemResponse']['category']

const groups: { category: Category; label: string }[] = [
  { category: 'SHARED', label: '공용' },
  { category: 'REQUIRED', label: '필수' },
  { category: 'PERSONAL', label: '개인' },
]

/**
 * 내 짐 · 종류별(Figma 1127:4922). 불러오는 동안은 비워 둔다(log 12/10).
 * 종류별/가방별 칩과 '목록 확정'은 S19, 체크를 누르는 동작은 S8(log 12/10).
 */
const route = useRoute()
const { myItems } = useMyItems(computed(() => Number(route.params.tripId)))

/** 챙긴 짐 수. 분모는 내 짐 전체(공용·필수·개인)다(S8). */
const progress = computed(() => {
  const items = myItems.value?.items ?? []
  const checked = items.filter(({ item }) => item.checked).length
  return { checked, total: items.length, percent: floorPercent(checked, items.length) }
})

/** 짐이 있는 묶음만 공용 · 필수 · 개인 차례로. */
const sections = computed(() => {
  const items = myItems.value?.items ?? []
  return groups
    .map((group) => ({
      ...group,
      items: items.filter(({ item }) => item.category === group.category).map(({ item }) => item),
    }))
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
        class="flex min-h-11 items-center gap-1 px-2 text-16 font-bold text-brand"
      >
        <AppIcon :src="plus" class="size-5" />
        추가
      </RouterLink>
    </div>
    <template v-if="myItems">
      <section aria-labelledby="my-items-progress" class="flex flex-col gap-2">
        <p id="my-items-progress" class="text-14 text-muted">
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
        <div
          role="progressbar"
          aria-label="챙긴 짐"
          aria-valuemin="0"
          aria-valuemax="100"
          :aria-valuenow="progress.percent"
          class="h-1.5 overflow-hidden rounded-pill bg-line"
        >
          <div class="h-full rounded-pill bg-brand" :style="{ width: `${progress.percent}%` }" />
        </div>
      </section>
      <MyBagCard :baggage="myItems.baggage" :bag="myItems.bag" />
    </template>
    <!-- 목록 바로 위. 오른쪽의 종류별/가방별 칩은 S19에서 붙인다. -->
    <p v-if="myItems" class="text-16 font-bold text-ink">짐 {{ myItems.items.length }}개</p>
    <section
      v-for="section in sections"
      :key="section.category"
      :aria-labelledby="`my-items-${section.category}`"
    >
      <h2 :id="`my-items-${section.category}`" class="text-14 font-bold text-ink-2">
        {{ section.label }} {{ section.items.length }}<span class="sr-only">개</span>
      </h2>
      <ul>
        <MyItemRow
          v-for="item in section.items"
          :key="item.id"
          :item="item"
          :trip-id="Number(route.params.tripId)"
        />
      </ul>
    </section>
  </main>
</template>
