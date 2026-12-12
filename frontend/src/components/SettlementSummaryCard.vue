<script setup lang="ts">
import { computed } from 'vue'
import { balanceText } from '@/utils/settlement'

/** 경비 화면의 내 정산 카드(Figma 경비 · 정산 접힘 1122:9361 '내 정산', 지출 없음 1122:9316). */
const props = defineProps<{ name: string; balanceWon: number }>()

const balance = computed(() => balanceText(props.balanceWon))
</script>

<template>
  <section aria-label="내 정산" class="rounded-md bg-brand-soft p-4 text-brand-ink">
    <p class="text-14 font-medium">{{ name }} 님은</p>
    <p class="text-20 font-bold">{{ balance.text }}</p>
  </section>
</template>
