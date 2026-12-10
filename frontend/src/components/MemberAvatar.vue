<script setup lang="ts">
import { computed } from 'vue'

/** Figma Avatar {size=sm}. 멤버 색은 멤버 목록 순서로 member-1~6을 돌려 쓴다. */
const props = defineProps<{ name: string; colorIndex: number }>()

const COLORS = [
  'bg-member-1',
  'bg-member-2',
  'bg-member-3',
  'bg-member-4',
  'bg-member-5',
  'bg-member-6',
]
const color = computed(() => COLORS[props.colorIndex % COLORS.length])
</script>

<template>
  <span
    aria-hidden="true"
    class="flex size-6.5 shrink-0 items-center justify-center rounded-pill text-12 font-bold text-on-member"
    :class="color"
  >
    {{ name.slice(0, 1) }}
  </span>
</template>
