<script setup lang="ts">
import { computed } from 'vue'
import type { components } from '@/api/schema'
import thumbnail from '@/assets/trip-thumbnail.svg'
import { formatTripDates } from '@/utils/format'

/** Figma TripHero {shape=compact}. D-day가 0 이하일 때의 표시는 S1(#18)에서 정한다. */
const props = defineProps<{ trip: components['schemas']['TripSummary']; memberCount: number }>()

const meta = computed(
  () => `${formatTripDates(props.trip.startDate, props.trip.endDate)} · ${props.memberCount}명`,
)
</script>

<template>
  <div class="flex items-center gap-3 rounded-md bg-surface py-2 pr-4 pl-2">
    <img :src="thumbnail" alt="" width="56" height="56" class="shrink-0 rounded-sm" />
    <div class="flex min-w-0 flex-1 flex-col gap-0.5">
      <p class="text-16 font-bold text-ink">{{ trip.destination }} 여행</p>
      <p class="text-14 text-muted">{{ meta }}</p>
    </div>
    <span
      v-if="trip.dDay > 0"
      class="shrink-0 rounded-pill bg-brand-soft px-2.5 py-1 text-14 font-bold text-brand-ink"
    >
      D-{{ trip.dDay }}
    </span>
  </div>
</template>
