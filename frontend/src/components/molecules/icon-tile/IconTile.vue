<script setup lang="ts">
import alertBadge from '@/assets/icons/alert-badge.svg'
import AppIcon from '@/components/atoms/app-icon/AppIcon.vue'

/**
 * 줄 앞의 아이콘 타일(Figma `Icon tile` 21:63). surface 바탕 44px에 아이콘 24px.
 * `alert`면 오른쪽 위에 빨간 느낌표를 붙인다(다른 멤버의 짐 · 안 챙긴 필수 짐, 1122:9241).
 * 아이콘과 느낌표는 꾸밈이다. 뜻은 줄의 글자로 알린다.
 */
defineProps<{ src: string; alert?: boolean }>()
</script>

<template>
  <span class="relative flex size-11 shrink-0 items-center justify-center rounded-md bg-surface">
    <AppIcon :src="src" class="size-6 text-ink" />
    <img
      v-if="alert"
      :src="alertBadge"
      alt=""
      width="14"
      height="14"
      class="absolute -top-1 -right-1"
    />
  </span>
</template>
