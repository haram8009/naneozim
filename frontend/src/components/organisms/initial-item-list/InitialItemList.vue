<script setup lang="ts">
import { computed } from 'vue'
import type { components } from '@/api/schema'
import Checkbox from '@/components/atoms/checkbox/Checkbox.vue'

type SuggestedItem = components['schemas']['SuggestedItem']
/** 방 만들기의 공용·필수 칸. 개인 짐 시트는 칸 이름이 달라 여기서 다루지 않는다(T13). */
type Category = Exclude<SuggestedItem['category'], 'PERSONAL'>

/**
 * 처음 짐 고르기의 체크 목록(Figma 초기 짐 고르기 · 방 만들기 1314:5111, `List/Suggest check row`).
 * 분류 칸마다 'N/M 선택'을 달고, 받은 순서(기본 짐, 추천 짐)대로 보인다. 추천 이유는 보이지 않는다(log 12/21).
 * `items`가 null이면 불러오는 중이라 칸마다 빈 줄을 보인다(1314:5216).
 */
const props = defineProps<{
  items: SuggestedItem[] | null
  checkedIds: ReadonlySet<number>
  categories: Category[]
}>()
const emit = defineEmits<{ toggle: [catalogItemId: number, checked: boolean] }>()

const LABELS: Record<Category, string> = {
  SHARED: '공용 짐',
  REQUIRED: '필수 짐',
}
/** 불러오는 중 빈 줄의 이름 자리 너비(Figma 그대로). */
const SKELETON: Record<Category, string[]> = {
  SHARED: ['w-30', 'w-24', 'w-35', 'w-27.5'],
  REQUIRED: ['w-22.5', 'w-32.5'],
}

const groups = computed(() =>
  props.categories
    .map((category) => {
      const items = props.items?.filter((item) => item.category === category) ?? null
      const checked = items?.filter((item) => props.checkedIds.has(item.catalogItemId)).length ?? 0
      return { category, items, checked }
    })
    .filter((group) => group.items === null || group.items.length > 0),
)
</script>

<template>
  <div class="flex flex-col gap-6">
    <section
      v-for="group in groups"
      :key="group.category"
      :aria-labelledby="`initial-items-${group.category}`"
      :aria-busy="group.items === null || undefined"
    >
      <div class="flex items-center justify-between pb-1">
        <h3 :id="`initial-items-${group.category}`" class="text-14 font-medium text-ink">
          {{ LABELS[group.category] }}
        </h3>
        <span v-if="group.items" class="text-14 text-muted">
          {{ group.checked }}/{{ group.items.length }} 선택
        </span>
      </div>
      <ul v-if="group.items">
        <li
          v-for="item in group.items"
          :key="item.catalogItemId"
          class="flex min-h-14 items-center gap-3 py-2.5"
        >
          <Checkbox
            :checked="checkedIds.has(item.catalogItemId)"
            :label="item.name"
            @change="emit('toggle', item.catalogItemId, $event)"
          />
          <span class="flex min-w-0 flex-1 items-baseline gap-1.5">
            <span class="text-16 wrap-break-word text-ink">{{ item.name }}</span>
            <span class="shrink-0 text-14 text-muted">{{ item.quantity }}개</span>
          </span>
          <span v-if="item.carriageCaution" class="shrink-0 text-14 text-warn-ink">반입 주의</span>
        </li>
      </ul>
      <div v-else aria-hidden="true">
        <div
          v-for="width in SKELETON[group.category]"
          :key="width"
          class="flex h-14 items-center gap-3"
        >
          <span class="size-7 rounded-sm bg-surface" />
          <span class="h-3.5 rounded-pill bg-surface" :class="width" />
        </div>
      </div>
    </section>
  </div>
</template>
