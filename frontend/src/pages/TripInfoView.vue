<script setup lang="ts">
import { computed, useTemplateRef } from 'vue'
import { RouterLink, useRoute } from 'vue-router'
import calendarIcon from '@/assets/icons/calendar.svg'
import editIcon from '@/assets/icons/edit.svg'
import pinIcon from '@/assets/icons/pin.svg'
import usersIcon from '@/assets/icons/users.svg'
import artwork from '@/assets/trip-artwork.svg'
import AppIcon from '@/components/atoms/app-icon/AppIcon.vue'
import MenuRow from '@/components/molecules/menu-row/MenuRow.vue'
import PageHeader from '@/components/molecules/page-header/PageHeader.vue'
import { useReturnFocus } from '@/composables/useReturnFocus'
import { useTripHome } from '@/composables/useTripHome'
import { formatTripPeriod } from '@/utils/format'

/**
 * 방 정보(Figma 방장 1399:7814, 멤버 1399:7864, #417). 메뉴의 '방 설정'으로 연다.
 * 멤버 관리와 방 나가기는 맨 아래 '멤버 관리'로 간다. 두 역할 모두 보인다(#496).
 * 여행명 끝의 연필은 방장에게만 보이고 여행 정보 수정(#432)을 연다.
 */
const route = useRoute()
const tripId = computed(() => String(route.params.tripId))
const { home } = useTripHome(tripId, { poll: true })
const edit = computed(() => ({ name: 'trip-edit', params: { tripId: tripId.value } }))
const members = computed(() => ({ name: 'member-manage', params: { tripId: tripId.value } }))
useReturnFocus(useTemplateRef<{ $el: HTMLElement }>('pencil'), edit.value)
useReturnFocus(useTemplateRef<{ $el: HTMLElement }>('members'), members.value)
</script>

<template>
  <div>
    <PageHeader title="방 정보" center :back="{ name: 'trip-home', params: { tripId } }" />
    <main v-if="home" class="border-t border-line pb-6">
      <div class="flex items-center gap-2 pr-2.5 pl-5">
        <h2 class="min-w-0 flex-1 py-2.5 text-26 font-bold break-keep wrap-break-word text-ink">
          {{ home.trip.destination }} 여행
        </h2>
        <RouterLink
          v-if="home.me.isHost"
          ref="pencil"
          :to="edit"
          aria-label="여행 정보 수정"
          class="flex size-11 shrink-0 items-center justify-center text-ink"
        >
          <AppIcon :src="editIcon" class="size-5" />
        </RouterLink>
      </div>
      <img :src="artwork" alt="" class="h-56 w-full object-cover" />
      <MenuRow :icon="pinIcon">{{ home.trip.route === 'DOMESTIC' ? '국내' : '국제' }}</MenuRow>
      <MenuRow :icon="calendarIcon">
        {{ formatTripPeriod(home.trip.startDate, home.trip.endDate) }}
      </MenuRow>
      <div class="h-2 bg-surface" />
      <MenuRow ref="members" :icon="usersIcon" :to="members" chevron>멤버 관리</MenuRow>
    </main>
  </div>
</template>
