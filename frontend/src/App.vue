<script setup lang="ts">
import { computed } from 'vue'
import { RouterView, useRoute } from 'vue-router'
import AppToast from '@/components/AppToast.vue'
import { useToastStore } from '@/stores/useToastStore'

const toast = useToastStore()
const route = useRoute()
const viewKey = computed(() =>
  route.meta.itemEditor
    ? JSON.stringify([route.name, route.params.tripId, route.params.itemId])
    : undefined,
)
</script>

<template>
  <RouterView v-slot="{ Component }">
    <component :is="Component" :key="viewKey" />
  </RouterView>
  <AppToast :message="toast.message" :above-tab-bar="route.meta.tabBar === true" />
</template>
