<script setup lang="ts">
import { computed } from 'vue'
import { useRoute } from 'vue-router'
import calendarIcon from '@/assets/icons/calendar.svg'
import pinIcon from '@/assets/icons/pin.svg'
import artwork from '@/assets/trip-artwork.svg'
import MenuRow from '@/components/molecules/menu-row/MenuRow.vue'
import PageHeader from '@/components/molecules/page-header/PageHeader.vue'
import { useTripHome } from '@/composables/useTripHome'
import { formatTripPeriod } from '@/utils/format'

/**
 * 방 정보(Figma 방장 1399:7814, 멤버 1399:7864, #417). 메뉴의 '방 설정'으로 연다.
 * 방장의 수정 연필은 여행 정보 수정 API가 생길 때까지 숨긴다. 그동안 두 역할의 화면이 같다(log 12/22).
 */
const route = useRoute()
const tripId = computed(() => String(route.params.tripId))
const { home } = useTripHome(tripId, { poll: true })
</script>

<template>
  <div>
    <PageHeader title="방 정보" center :back="{ name: 'trip-menu', params: { tripId } }" />
    <main v-if="home" class="border-t border-line pb-6">
      <h2 class="px-5 py-2.5 text-26 font-bold break-keep wrap-break-word text-ink">
        {{ home.trip.destination }} 여행
      </h2>
      <img :src="artwork" alt="" class="h-56 w-full object-cover" />
      <MenuRow :icon="pinIcon">{{ home.trip.route === 'DOMESTIC' ? '국내' : '국제' }}</MenuRow>
      <MenuRow :icon="calendarIcon">
        {{ formatTripPeriod(home.trip.startDate, home.trip.endDate) }}
      </MenuRow>
    </main>
  </div>
</template>
