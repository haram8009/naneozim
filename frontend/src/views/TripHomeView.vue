<script setup lang="ts">
import { computed } from 'vue'
import { useRoute } from 'vue-router'
import brandMark from '@/assets/brand-mark.svg'
import MemberCardsSection from '@/components/MemberCardsSection.vue'
import SharedItemsSection from '@/components/SharedItemsSection.vue'
import TripHero from '@/components/TripHero.vue'
import { useTripHome } from '@/composables/useTripHome'

/**
 * 여행방 홈(Figma 1127:6040). 불러오는 동안은 비워 둔다(log 12/10).
 * 초대(S2), 여행 금액은 아직 없다.
 */
const route = useRoute()
const { home } = useTripHome(computed(() => Number(route.params.tripId)))
</script>

<template>
  <header class="flex h-14 items-center px-5">
    <p class="flex items-center gap-2 text-20 font-bold text-ink">
      <img :src="brandMark" alt="" width="28" height="28" />
      나너짐
    </p>
  </header>
  <main class="flex flex-col gap-7 px-5 pb-6">
    <h1 class="sr-only">여행방 홈</h1>
    <template v-if="home">
      <TripHero :trip="home.trip" :member-count="home.members.length" />
      <SharedItemsSection
        :items="home.sharedItems"
        :progress="home.sharedProgress"
        :members="home.members"
        :my-member-id="home.me.memberId"
        :trip-id="home.trip.id"
      />
      <MemberCardsSection :members="home.members" :my-member-id="home.me.memberId" />
    </template>
  </main>
</template>
