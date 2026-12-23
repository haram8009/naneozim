<script setup lang="ts">
import { computed, ref, useTemplateRef, watch } from 'vue'
import { RouterLink, useRoute } from 'vue-router'
import calendarIcon from '@/assets/icons/calendar.svg'
import editIcon from '@/assets/icons/edit.svg'
import pinIcon from '@/assets/icons/pin.svg'
import { tripCover } from '@/utils/tripCovers'
import artwork from '@/assets/trip-artwork.svg'
import AppIcon from '@/components/atoms/app-icon/AppIcon.vue'
import MenuRow from '@/components/molecules/menu-row/MenuRow.vue'
import PageHeader from '@/components/molecules/page-header/PageHeader.vue'
import MemberManageSection from '@/components/organisms/member-manage-section/MemberManageSection.vue'
import { useReturnFocus } from '@/composables/useReturnFocus'
import { useTripHome } from '@/composables/useTripHome'
import { formatTripPeriod, tripTitle } from '@/utils/format'

/**
 * 방 정보(Figma 방장 1399:7814, 멤버 1399:7864, #417). 홈의 방 카드로 연다(#626).
 * 여행 정보 아래에 멤버 관리(멤버 목록, 방장 넘기기, 방 나가기)를 이어 보인다. 두 역할 모두 보인다.
 * 여행명 끝의 연필은 방장에게만 보이고 여행 정보 수정(#432)을 연다.
 */
const route = useRoute()
const tripId = computed(() => String(route.params.tripId))
const covered = ref(false)
const departing = ref(false)
// 나가는 동안 다른 방의 방 정보로 옮기면 이 화면을 그대로 쓴다. 앞 방의 막힘과 새로고침 멈춤을 푼다.
watch(tripId, () => {
  covered.value = false
  departing.value = false
})
const { home, reload } = useTripHome(tripId, { poll: true, paused: () => departing.value })
const edit = computed(() => ({ name: 'trip-edit', params: { tripId: tripId.value } }))
useReturnFocus(useTemplateRef<{ $el: HTMLElement }>('pencil'), edit.value)
</script>

<template>
  <div>
    <PageHeader
      title="방 정보"
      center
      :back="{ name: 'trip-home', params: { tripId } }"
      :inert="covered"
    />
    <main v-if="home" class="border-t border-line pb-6">
      <section :inert="covered">
        <div class="flex items-center gap-2 pr-2.5 pl-5">
          <h2 class="min-w-0 flex-1 py-2.5 text-26 font-bold break-keep wrap-break-word text-ink">
            {{ tripTitle(home.trip) }}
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
        <img
          :src="tripCover(home.trip.coverId)?.src ?? artwork"
          alt=""
          class="h-56 w-full object-cover"
        />
        <MenuRow :icon="pinIcon"
          ><span class="wrap-anywhere"
            >{{ home.trip.destination }} ·
            {{ home.trip.route === 'DOMESTIC' ? '국내' : '국제' }}</span
          ></MenuRow
        >
        <MenuRow :icon="calendarIcon">
          {{ formatTripPeriod(home.trip.startDate, home.trip.endDate) }}
        </MenuRow>
      </section>
      <div class="h-2 bg-surface" />
      <MemberManageSection
        v-model:covered="covered"
        v-model:departing="departing"
        :home="home"
        :reload="reload"
      />
    </main>
  </div>
</template>
