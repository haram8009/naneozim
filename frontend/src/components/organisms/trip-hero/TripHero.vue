<script setup lang="ts">
import { computed } from 'vue'
import type { components } from '@/api/schema'
import chevronRight from '@/assets/icons/chevron-right.svg'
import artwork from '@/assets/trip-artwork.svg'
import thumbnail from '@/assets/trip-thumbnail.svg'
import { isDarkTripCover, tripCover } from '@/utils/tripCovers'
import AppIcon from '@/components/atoms/app-icon/AppIcon.vue'
import { todayInSeoul } from '@/utils/calendar'
import { formatTripDates, tripTitle } from '@/utils/format'

type TripSummary = components['schemas']['TripSummary']

/**
 * compact는 내 여행, banner는 여행방 홈, square는 초대 미리보기(1122:6316)에 쓴다.
 * 배지는 출발 전 'D-n', 당일 'D-DAY', 종료일까지 '여행 중', 그 뒤에는 숨긴다(log 12/11 '여행 카드 D-day 배지').
 * 남은 날은 받은 `dDay`를 그대로 쓴다. 자정을 넘겨도 다시 불러오기 전까지는 배지가 그대로다.
 * 내 여행은 `badgeText`로 배지 글을 직접 정한다('2일차'·'종료', 1394:7190).
 * 인원은 `memberCount`를 줄 때만 날짜 뒤에 붙인다(미리보기는 멤버를 보이지 않는다, S3).
 * `chevron`이면 여행명 옆에 ›를 단다. 홈에서 카드를 누르면 방 정보로 간다(#626).
 */
const {
  trip,
  memberCount,
  badgeText,
  shape = 'compact',
} = defineProps<{
  trip: Pick<TripSummary, 'coverId' | 'tripName' | 'destination' | 'startDate' | 'endDate' | 'dDay'>
  memberCount?: number
  badgeText?: string
  shape?: 'compact' | 'square' | 'banner'
  chevron?: boolean
}>()

const cover = computed(() => tripCover(trip.coverId))
const dark = computed(() => isDarkTripCover(trip.coverId))
const dates = computed(() => formatTripDates(trip.startDate, trip.endDate))
const badge = computed(() => {
  if (badgeText !== undefined) return badgeText
  const { dDay, endDate } = trip
  if (dDay > 0) return `D-${dDay}`
  if (dDay === 0) return 'D-DAY'
  return todayInSeoul() <= endDate ? '여행 중' : null
})
</script>

<template>
  <div
    v-if="shape === 'square'"
    class="relative aspect-square overflow-hidden rounded-lg bg-brand-ink text-paper"
  >
    <img :src="cover?.src ?? artwork" alt="" class="absolute inset-0 size-full object-cover" />
    <div
      v-if="cover"
      class="absolute inset-0 bg-linear-to-b from-ink/70 via-transparent to-ink/90"
    />
    <span v-if="badge" class="absolute top-3.5 right-4 text-20 font-bold">{{ badge }}</span>
    <div class="absolute right-4 bottom-4 left-4.5 flex flex-col gap-1">
      <p class="text-26 font-bold">{{ tripTitle(trip) }}</p>
      <p class="text-16 font-medium">
        {{ dates
        }}<span v-if="memberCount !== undefined" class="whitespace-nowrap">
          · {{ memberCount }}명</span
        >
      </p>
    </div>
  </div>
  <div
    v-else-if="shape === 'banner'"
    class="relative isolate flex min-h-[clamp(12.5rem,47vw,14rem)] flex-col justify-end gap-1 overflow-hidden px-5 pt-16 pb-10"
    :class="dark ? 'bg-brand-ink text-paper' : 'bg-brand-soft text-ink'"
  >
    <div class="absolute inset-0 -z-20">
      <img
        :src="`/trip-covers/wide/${cover?.id ?? 'default'}.webp`"
        alt=""
        class="size-full object-cover object-right-top"
      />
    </div>
    <div
      class="absolute inset-0 -z-10 bg-linear-to-tr"
      :class="
        dark ? 'from-ink/95 via-ink/40 to-transparent' : 'from-paper via-paper/50 to-transparent'
      "
    />
    <div
      class="absolute inset-x-0 top-0 -z-10 h-16 bg-linear-to-b to-transparent"
      :class="dark ? 'from-ink/75' : 'from-paper/70'"
    />
    <div class="flex items-center gap-2">
      <p class="min-w-0 text-26 font-bold wrap-anywhere">{{ tripTitle(trip) }}</p>
      <span
        v-if="badge"
        class="shrink-0 rounded-pill bg-brand-soft px-2.5 py-1 text-14 font-bold text-brand-ink"
      >
        {{ badge }}
      </span>
      <AppIcon v-if="chevron" :src="chevronRight" class="ml-auto size-5" />
    </div>
    <p class="text-14 tabular-nums">
      <time :datetime="trip.startDate" class="font-medium">{{ dates }}</time
      ><span v-if="memberCount !== undefined" class="whitespace-nowrap">
        · {{ memberCount }}명</span
      >
    </p>
  </div>
  <div
    v-else
    class="flex items-center gap-2 py-3.5"
    :class="chevron && 'rounded-md bg-surface px-4'"
  >
    <img :src="cover?.src ?? thumbnail" alt="" width="56" height="56" class="shrink-0 rounded-sm" />
    <div class="flex min-w-0 flex-1 flex-col gap-0.5">
      <div class="flex items-center gap-0.5">
        <p class="min-w-0 text-16 font-bold wrap-anywhere text-ink">{{ tripTitle(trip) }}</p>
        <AppIcon v-if="chevron" :src="chevronRight" class="size-5 shrink-0 text-muted" />
      </div>
      <p class="text-14 text-ink-2 tabular-nums">
        <time :datetime="trip.startDate" class="font-medium">{{ dates }}</time
        ><span v-if="memberCount !== undefined" class="whitespace-nowrap">
          · {{ memberCount }}명</span
        >
      </p>
    </div>
    <span
      v-if="badge"
      class="shrink-0 rounded-pill bg-brand-soft px-2.5 py-1 text-14 font-bold text-brand-ink"
    >
      {{ badge }}
    </span>
  </div>
</template>
