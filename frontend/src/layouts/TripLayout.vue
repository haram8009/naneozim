<script setup lang="ts">
import { computed } from 'vue'
import { RouterView, useRoute } from 'vue-router'
import TripOffline from '@/components/organisms/trip-offline/TripOffline.vue'
import TripTabBar from '@/components/organisms/trip-tab-bar/TripTabBar.vue'
import { provideTabBarInert } from '@/composables/useTabBarInert'
import { provideTripOffline } from '@/composables/useTripOffline'

/** 아래 탭이 있는 여행방 화면들(홈, 내 짐, 경비). */
const route = useRoute()
const tripId = computed(() => String(route.params.tripId))
/** 화면이 시트를 연 동안 아래 탭으로 포커스가 빠지지 않게 막는다. */
const tabBarInert = provideTabBarInert()
const { offline, retry } = provideTripOffline()
</script>

<template>
  <TripOffline v-if="offline" @retry="retry" />
  <template v-else>
    <div class="pb-safe-17">
      <RouterView />
    </div>
    <TripTabBar :trip-id="tripId" :inert="tabBarInert || undefined" />
  </template>
</template>
