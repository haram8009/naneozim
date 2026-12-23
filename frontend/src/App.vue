<script setup lang="ts">
import { computed } from 'vue'
import { RouterView, useRoute } from 'vue-router'
import AppToast from '@/components/molecules/app-toast/AppToast.vue'
import EntrySplash from '@/components/organisms/entry-splash/EntrySplash.vue'
import TripOffline from '@/components/organisms/trip-offline/TripOffline.vue'
import { useRouteLoadFailure } from '@/composables/useRouteLoadFailure'
import { useToastStore } from '@/stores/useToastStore'

const toast = useToastStore()
const route = useRoute()
const { offline, retry, close } = useRouteLoadFailure()
const viewKey = computed(() =>
  route.meta.itemEditor
    ? JSON.stringify([route.name, route.params.tripId, route.params.itemId])
    : undefined,
)
</script>

<template>
  <!-- 이동하지 못해 주소와 라우트는 보던 화면 그대로다. 뒤로는 그 화면을 다시 그린다(#730). -->
  <TripOffline v-if="offline" :leave="route.matched.length ? close : undefined" @retry="retry" />
  <!-- 첫 이동이 끝나기 전에는 맞는 라우트가 없다. 그동안 흰 화면 대신 입구 화면을 둔다(#213). -->
  <EntrySplash v-else-if="route.matched.length === 0" />
  <RouterView v-else v-slot="{ Component }">
    <component :is="Component" :key="viewKey" />
  </RouterView>
  <AppToast
    :message="toast.message"
    :above-tab-bar="Boolean(route.meta.tabBar || route.meta.toastAboveAction)"
  />
</template>
