<script setup lang="ts">
import { computed, useTemplateRef } from 'vue'
import { RouterLink, useRoute } from 'vue-router'
import user from '@/assets/icons/user.svg'
import AppIcon from '@/components/atoms/app-icon/AppIcon.vue'
import { buttonVariants } from '@/components/atoms/button'
import PageHeader from '@/components/molecules/page-header/PageHeader.vue'
import TripHero from '@/components/organisms/trip-hero/TripHero.vue'
import { useMyTrips, type MyTrip } from '@/composables/useMyTrips'
import { useReturnFocus } from '@/composables/useReturnFocus'
import { todayInSeoul } from '@/utils/calendar'

/**
 * 내 여행(Figma 1394:7190, #417). 메뉴의 '내 여행'으로 연다. 방을 나가거나 내보내지면
 * `/trips`로 오고, 이때는 돌아갈 방이 없어 뒤로 대신 머리글에 '내 계정'을 둔다(#430,
 * 1441:8723). 카드를 누르면 그 여행방으로 간다.
 * 종료일 다음 날부터 지난 여행이다. 서버는 출발일이 빠른 순으로 주므로 지난 여행만 뒤집어 최근 것부터 보인다.
 * 배지는 홈과 달리 진행 중이면 'n일차', 지났으면 '종료'다.
 */
const route = useRoute()
const { trips } = useMyTrips()
const tripId = computed(() => route.params.tripId)
useReturnFocus(useTemplateRef<{ $el: HTMLElement }>('account'), { name: 'account' })

const sections = computed(() => {
  const today = todayInSeoul()
  const all = trips.value ?? []
  const isPast = ({ trip }: MyTrip) => trip.endDate < today
  return [
    {
      title: '진행 중인 여행',
      trips: all.filter((t) => !isPast(t) && t.trip.dDay <= 0),
      badge: ({ trip }: MyTrip) => `${1 - trip.dDay}일차`,
    },
    {
      title: '다가오는 여행',
      trips: all.filter((t) => !isPast(t) && t.trip.dDay > 0),
      badge: ({ trip }: MyTrip) => `D-${trip.dDay}`,
    },
    { title: '지난 여행', trips: all.filter(isPast).reverse(), badge: () => '종료' },
  ].filter((section) => section.trips.length > 0)
})
</script>

<template>
  <div class="flex min-h-dvh flex-col">
    <PageHeader
      v-if="tripId"
      title="내 여행"
      center
      :back="{ name: 'trip-menu', params: { tripId: String(tripId) } }"
    />
    <header
      v-else
      class="sticky top-0 z-10 flex h-14 shrink-0 items-center justify-between gap-3 bg-paper px-5"
    >
      <h1 class="text-20 font-bold text-ink">내 여행</h1>
      <RouterLink
        ref="account"
        :to="{ name: 'account' }"
        class="-mr-2 flex min-h-11 items-center gap-1.5 px-2 text-16 font-medium text-ink"
      >
        <AppIcon :src="user" class="size-5" />
        내 계정
      </RouterLink>
    </header>
    <main class="flex-1 pb-3">
      <template v-if="trips">
        <section v-for="section in sections" :key="section.title" class="px-5 pt-5">
          <h2 class="text-14 font-bold text-muted">
            {{ section.title }} <span class="ml-1">{{ section.trips.length }}</span>
          </h2>
          <ul class="mt-3 flex flex-col gap-3">
            <li v-for="item in section.trips" :key="item.trip.id">
              <RouterLink
                :to="{ name: 'trip-home', params: { tripId: item.trip.id } }"
                class="block rounded-md focus-visible:outline-2 focus-visible:outline-brand"
              >
                <TripHero
                  :trip="item.trip"
                  :member-count="item.memberCount"
                  :badge-text="section.badge(item)"
                />
              </RouterLink>
            </li>
          </ul>
        </section>
        <p v-if="trips.length === 0" class="px-5 pt-5 text-16 text-ink-2">
          참여 중인 여행이 없어요.
        </p>
      </template>
    </main>
    <footer class="sticky bottom-0 bg-paper px-5 pt-3 pb-safe-7">
      <RouterLink
        :to="{ name: 'trip-create' }"
        :class="buttonVariants()"
        class="flex items-center justify-center"
      >
        + 새 여행방 만들기
      </RouterLink>
    </footer>
  </div>
</template>
