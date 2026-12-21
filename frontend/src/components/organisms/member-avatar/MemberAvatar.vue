<script setup lang="ts">
import { computed } from 'vue'

/**
 * Figma Avatar {size=sm·md·lg}. sm은 짐 줄, md는 담당자 고르기 줄, lg는 여행방 관리의 멤버 줄(1304:5538)에 쓴다.
 * 멤버 색은 멤버 목록 순서로 member-1~6을 돌려 쓴다.
 */
const props = withDefaults(
  defineProps<{ name: string; colorIndex: number; size?: 'sm' | 'md' | 'lg' }>(),
  { size: 'sm' },
)

const COLORS = [
  'bg-member-1',
  'bg-member-2',
  'bg-member-3',
  'bg-member-4',
  'bg-member-5',
  'bg-member-6',
]
const color = computed(() => COLORS[props.colorIndex % COLORS.length])
const SIZES = { sm: 'size-6.5 text-12', md: 'size-8 text-14', lg: 'size-9 text-14' }
</script>

<template>
  <span
    aria-hidden="true"
    class="flex shrink-0 items-center justify-center rounded-pill font-bold text-on-member"
    :class="[color, SIZES[size]]"
  >
    {{ name.slice(0, 1) }}
  </span>
</template>
