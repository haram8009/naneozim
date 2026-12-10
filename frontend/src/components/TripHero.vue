<script setup lang="ts">
import { computed } from 'vue'
import type { components } from '@/api/schema'
import thumbnail from '@/assets/trip-thumbnail.svg'
import { todayInSeoul } from '@/utils/calendar'
import { formatTripDates } from '@/utils/format'

/**
 * Figma TripHero {shape=compact}. 배지는 출발 전 'D-n', 당일 'D-DAY', 종료일까지 '여행 중',
 * 그 뒤에는 숨긴다(log 12/11 '여행 카드 D-day 배지'). 남은 날은 서버 `dDay`를 그대로 쓴다.
 * 자정을 넘겨도 다시 불러오기 전까지는 배지가 그대로다. 서버 `dDay`도 같이 멈춰 있으니 폴링(S8·S9)이 맞춘다.
 */
const props = defineProps<{ trip: components['schemas']['TripSummary']; memberCount: number }>()

const meta = computed(
  () => `${formatTripDates(props.trip.startDate, props.trip.endDate)} · ${props.memberCount}명`,
)
const badge = computed(() => {
  const { dDay, endDate } = props.trip
  if (dDay > 0) return `D-${dDay}`
  if (dDay === 0) return 'D-DAY'
  return todayInSeoul() <= endDate ? '여행 중' : null
})
</script>

<template>
  <div class="flex items-center gap-3 rounded-md bg-surface py-2 pr-4 pl-2">
    <img :src="thumbnail" alt="" width="56" height="56" class="shrink-0 rounded-sm" />
    <div class="flex min-w-0 flex-1 flex-col gap-0.5">
      <p class="text-16 font-bold text-ink">{{ trip.destination }} 여행</p>
      <p class="text-14 text-muted">{{ meta }}</p>
    </div>
    <span
      v-if="badge"
      class="shrink-0 rounded-pill bg-brand-soft px-2.5 py-1 text-14 font-bold text-brand-ink"
    >
      {{ badge }}
    </span>
  </div>
</template>
