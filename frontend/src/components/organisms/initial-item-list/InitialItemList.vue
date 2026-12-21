<script setup lang="ts">
import type { components } from '@/api/schema'
import Checkbox from '@/components/atoms/checkbox/Checkbox.vue'

type SuggestedItem = components['schemas']['SuggestedItem']

/** 칸 하나. `items`가 null이면 불러오는 중이라 `skeleton` 너비대로 빈 줄을 보인다. 빈 칸은 숨긴다. */
export interface InitialItemSection {
  id: string
  title: string
  items: SuggestedItem[] | null
  skeleton?: string[]
}

/**
 * 처음 짐 고르기의 체크 목록(Figma 초기 짐 고르기 1314:5111·1314:5713, `List/Suggest check row`).
 * 칸마다 'N/M 선택'을 달고, 받은 순서대로 보인다. 추천 이유는 보이지 않는다(log 12/21).
 */
defineProps<{ sections: InitialItemSection[]; checkedIds: ReadonlySet<number> }>()
const emit = defineEmits<{ toggle: [catalogItemId: number, checked: boolean] }>()
</script>

<template>
  <div class="flex flex-col gap-6">
    <template v-for="section in sections" :key="section.id">
      <section
        v-if="section.items === null || section.items.length > 0"
        :aria-labelledby="`initial-items-${section.id}`"
        :aria-busy="section.items === null || undefined"
      >
        <div class="flex items-center justify-between gap-3 pb-1">
          <h3
            :id="`initial-items-${section.id}`"
            class="min-w-0 text-14 font-medium wrap-break-word text-ink"
          >
            {{ section.title }}
          </h3>
          <span v-if="section.items" class="shrink-0 text-14 text-muted">
            {{ section.items.filter((i) => checkedIds.has(i.catalogItemId)).length }}/{{
              section.items.length
            }}
            선택
          </span>
        </div>
        <ul v-if="section.items">
          <li
            v-for="item in section.items"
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
            <span v-if="item.carriageCaution" class="shrink-0 text-14 text-warn-ink">
              반입 주의
            </span>
          </li>
        </ul>
        <div v-else aria-hidden="true">
          <div
            v-for="width in section.skeleton ?? []"
            :key="width"
            class="flex h-14 items-center gap-3"
          >
            <span class="size-7 rounded-sm bg-surface" />
            <span class="h-3.5 rounded-pill bg-surface" :class="width" />
          </div>
        </div>
      </section>
    </template>
  </div>
</template>
