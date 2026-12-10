<script setup lang="ts">
import { computed } from 'vue'
import { RouterLink, useRoute } from 'vue-router'
import plus from '@/assets/icons/plus.svg'
import AppIcon from '@/components/AppIcon.vue'
import type { components } from '@/api/schema'
import MyItemRow from '@/components/MyItemRow.vue'
import { useMyItems } from '@/composables/useMyItems'

type Category = components['schemas']['ItemResponse']['category']

const groups: { category: Category; label: string }[] = [
  { category: 'SHARED', label: '공용' },
  { category: 'REQUIRED', label: '필수' },
  { category: 'PERSONAL', label: '개인' },
]

/**
 * 내 짐 · 종류별(Figma 1127:4922). 불러오는 동안은 비워 둔다(log 12/10).
 * '내 가방' 칸과 '확정 전' 칩은 다음 PR, 종류별/가방별 칩과 '목록 확정'은 S19.
 */
const route = useRoute()
const { myItems } = useMyItems(computed(() => Number(route.params.tripId)))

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
