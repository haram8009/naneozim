<script setup lang="ts">
import { RouterView, useRoute } from 'vue-router'
import AppToast from '@/components/AppToast.vue'
import { useToastStore } from '@/stores/useToastStore'

const toast = useToastStore()
const route = useRoute()
</script>

<template>
  <RouterView />
  <AppToast :message="toast.message" :above-tab-bar="route.meta.tabBar === true" />
</template>
