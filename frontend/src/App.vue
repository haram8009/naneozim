<script setup lang="ts">
import { RouterView } from 'vue-router'
import AppToast from '@/components/AppToast.vue'
import { useToastStore } from '@/stores/useToastStore'

const toast = useToastStore()
</script>

<template>
  <RouterView />
  <AppToast :message="toast.message" />
</template>
