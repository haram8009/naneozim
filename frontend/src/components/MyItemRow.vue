<script setup lang="ts">
import { computed } from 'vue'
import type { components } from '@/api/schema'
import { formatItemWeight } from '@/utils/format'
import ItemCheckBox from './ItemCheckBox.vue'

type Item = components['schemas']['ItemResponse']

const locationLabel: Record<NonNullable<Item['location']>, string> = {
  CABIN: '기내',
  CHECKED: '위탁',
  ON_BODY: '몸에 지님',
}

/** 내 짐 목록의 한 줄. 상자 · 이름 · '위치 · 무게'. 체크는 S8, 눌러서 수정하기는 내 짐 수정 PR에서 붙인다. */
const props = defineProps<{ item: Item }>()

const sub = computed(() => {
  // 위치가 null이면 위험 품목의 위치를 아직 고르지 않은 것. 고르라는 표시는 확정(S19)에서 붙인다.
  const { location } = props.item
  return [location && locationLabel[location], formatItemWeight(props.item)]
    .filter(Boolean)
    .join(' · ')
})
</script>

<template>
  <li class="flex min-h-16 items-center gap-3 py-2">
    <ItemCheckBox :checked="item.checked" />
    <span class="flex min-w-0 flex-1 flex-col">
      <span
        class="text-16 font-bold wrap-break-word"
        :class="item.checked ? 'text-muted' : 'text-ink'"
      >
        {{ item.name }}
      </span>
      <span v-if="sub" class="text-14 text-muted">{{ sub }}</span>
      <!-- 상자는 모양으로만 보이므로 상태를 글자로 읽힌다. S8에서 checkbox로 바꾸면 지운다. -->
      <span class="sr-only">{{ item.checked ? '챙김' : '아직 안 챙김' }}</span>
    </span>
  </li>
</template>
