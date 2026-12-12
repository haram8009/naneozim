<script setup lang="ts">
import { computed } from 'vue'
import { RouterLink } from 'vue-router'
import type { components } from '@/api/schema'
import type { ItemIssue } from '@/utils/carriage'
import { formatItemWeight, LOCATION_LABELS } from '@/utils/format'
import ItemCheckBox from './ItemCheckBox.vue'

type Item = components['schemas']['ItemResponse']

const CATEGORY_LABELS = { SHARED: '공용', REQUIRED: '필수', PERSONAL: null } as const

/**
 * 내 짐 목록의 한 줄. 상자 · 이름 · 보조 글씨. 체크는 S8에서 붙인다.
 * 보조 글씨는 종류별 보기에서 '위치 · 무게', 가방별 보기(`by="bag"`)에서 '분류 · 무게'(개인 짐은 무게만,
 * Figma 1127:5098)이고, 반입 문제(`issue`)가 있으면 그 자리에 문제를 보인다(log 12/13).
 * 줄을 누르면 짐 수정이 열린다(log 12/03 '내 짐 짧게 누르기'). 공용 짐은 공용 짐 수정이 열리고
 * 내 짐으로 돌아온다(log 12/10 '내 짐의 공용 짐 줄').
 */
const props = withDefaults(
  defineProps<{ item: Item; tripId: number; issue?: ItemIssue | null; by?: 'category' | 'bag' }>(),
  { issue: null, by: 'category' },
)

const to = computed(() => {
  const params = { tripId: props.tripId, itemId: props.item.id }
  return props.item.category === 'SHARED'
    ? { name: 'shared-item-edit', params, query: { from: 'my-items' } }
    : { name: 'my-item-edit', params }
})

const sub = computed(() => {
  // 위치가 null이면 위험 품목의 위치를 아직 고르지 않은 것. 막혔으면 issue로 고르라고 보인다.
  const { location, category } = props.item
  const first =
    props.by === 'bag' ? CATEGORY_LABELS[category] : location && LOCATION_LABELS[location]
  return [first, formatItemWeight(props.item)].filter(Boolean).join(' · ')
})
</script>

<template>
  <li class="flex min-h-16 items-center gap-3 py-2">
    <ItemCheckBox :checked="item.checked" />
    <RouterLink :to="to" class="flex min-h-11 min-w-0 flex-1 flex-col justify-center">
      <span
        class="text-16 font-bold wrap-break-word"
        :class="item.checked ? 'text-muted' : 'text-ink'"
      >
        {{ item.name }}
      </span>
      <span
        v-if="issue"
        class="text-14"
        :class="issue.tone === 'danger' ? 'text-danger' : 'text-warn'"
      >
        {{ issue.text }}
      </span>
      <span v-else-if="sub" class="text-14 text-muted">{{ sub }}</span>
      <!-- 상자는 모양으로만 보이므로 상태를 글자로 읽힌다. S8에서 checkbox로 바꾸면 지운다. -->
      <span class="sr-only">{{ item.checked ? '챙김' : '아직 안 챙김' }}</span>
    </RouterLink>
  </li>
</template>
