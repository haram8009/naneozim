<script setup lang="ts">
import { computed } from 'vue'
import { RouterLink } from 'vue-router'
import type { components } from '@/api/schema'
import { formatItemWeight } from '@/utils/format'
import ItemCheckBox from './ItemCheckBox.vue'

type Item = components['schemas']['ItemResponse']

const locationLabel: Record<NonNullable<Item['location']>, string> = {
  CABIN: '기내',
  CHECKED: '위탁',
  ON_BODY: '몸에 지님',
}

/**
 * 내 짐 목록의 한 줄. 상자 · 이름 · '위치 · 무게'. 체크는 S8에서 붙인다.
 * 줄을 누르면 짐 수정이 열린다(log 12/03 '내 짐 짧게 누르기'). 공용 짐은 공용 짐 수정 PR에서 잇는다.
 */
const props = defineProps<{ item: Item; tripId: number }>()

/** 공용 짐은 아직 누를 수 없어 span으로 둔다. */
const link = computed(() =>
  props.item.category === 'SHARED'
    ? { is: 'span', to: undefined }
    : {
        is: RouterLink,
        to: { name: 'my-item-edit', params: { tripId: props.tripId, itemId: props.item.id } },
      },
)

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
    <component
      :is="link.is"
      :to="link.to"
      class="flex min-h-11 min-w-0 flex-1 flex-col justify-center"
    >
      <span
        class="text-16 font-bold wrap-break-word"
        :class="item.checked ? 'text-muted' : 'text-ink'"
      >
        {{ item.name }}
      </span>
      <span v-if="sub" class="text-14 text-muted">{{ sub }}</span>
      <!-- 상자는 모양으로만 보이므로 상태를 글자로 읽힌다. S8에서 checkbox로 바꾸면 지운다. -->
      <span class="sr-only">{{ item.checked ? '챙김' : '아직 안 챙김' }}</span>
    </component>
  </li>
</template>
