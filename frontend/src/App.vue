<script setup lang="ts">
import { computed, nextTick, useTemplateRef, watch } from 'vue'
import { RouterView, useRoute } from 'vue-router'
import AppToast from '@/components/molecules/app-toast/AppToast.vue'
import EntrySplash from '@/components/organisms/entry-splash/EntrySplash.vue'
import TripOffline from '@/components/organisms/trip-offline/TripOffline.vue'
import { useRouteLoadFailure } from '@/composables/useRouteLoadFailure'
import { useToastStore } from '@/stores/useToastStore'

const toast = useToastStore()
const route = useRoute()
const { offline, retry, close } = useRouteLoadFailure()
/** 안내가 닫히면 누른 곳으로 포커스를 돌려준다. Safari는 누른 링크에 포커스를 주지 않아 화면으로 옮긴다. */
const screen = useTemplateRef('screen')
let pressed: HTMLElement | null = null
watch(offline, (now) => {
  if (now) pressed = document.activeElement as HTMLElement | null
  else void nextTick(() => (screen.value?.contains(pressed) ? pressed : screen.value)?.focus())
})
const viewKey = computed(() =>
  route.meta.itemEditor
    ? JSON.stringify([route.name, route.params.tripId, route.params.itemId])
    : undefined,
)
</script>

<template>
  <!-- 안내가 떠도 보던 화면은 내리지 않는다. 내리면 뒤로 왔을 때 다시 불러오지 못한다(#730). -->
  <div ref="screen" tabindex="-1" class="outline-none" :inert="offline || undefined">
    <!-- 첫 이동이 끝나기 전에는 맞는 라우트가 없다. 그동안 흰 화면 대신 입구 화면을 둔다(#213). -->
    <EntrySplash v-if="route.matched.length === 0" />
    <RouterView v-else v-slot="{ Component }">
      <component :is="Component" :key="viewKey" />
    </RouterView>
  </div>
  <!-- 이동하지 못해 라우트는 보던 화면 그대로다. 그 화면의 고정 요소(z-20까지)를 덮는다. -->
  <div v-if="offline" class="fixed inset-0 z-20 overflow-y-auto bg-paper">
    <TripOffline :leave="route.matched.length ? close : undefined" @retry="retry" />
  </div>
  <AppToast
    :message="toast.message"
    :above-tab-bar="Boolean(offline || route.meta.tabBar || route.meta.toastAboveAction)"
  />
</template>
