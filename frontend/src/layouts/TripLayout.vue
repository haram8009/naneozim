<script setup lang="ts">
import { computed } from 'vue'
import { RouterView, useRoute } from 'vue-router'
import TripTabBar from '@/components/TripTabBar.vue'

/** 아래 탭이 있는 여행방 화면들(홈, 내 짐, 경비). */
const route = useRoute()
const tripId = computed(() => Number(route.params.tripId))
</script>

<template>
  <div class="pb-safe-22">
    <RouterView />
  </div>
  <TripTabBar :trip-id="tripId" />
</template>
