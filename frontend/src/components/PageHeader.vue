<script setup lang="ts">
import { RouterLink, type RouteLocationRaw } from 'vue-router'
import chevronRight from '@/assets/icons/chevron-right.svg'
import AppIcon from './AppIcon.vue'

/** 아래 탭이 없는 화면(짐 추가·수정)의 앱 바. 뒤로 + 제목. */
defineProps<{ title: string; back: RouteLocationRaw }>()
</script>

<template>
  <header class="flex h-14 items-center gap-1 px-2">
    <RouterLink
      :to="back"
      aria-label="뒤로"
      class="flex size-11 items-center justify-center text-ink"
    >
      <AppIcon :src="chevronRight" class="size-6 rotate-180" />
    </RouterLink>
    <h1 class="text-20 font-bold text-ink">{{ title }}</h1>
  </header>
</template>
