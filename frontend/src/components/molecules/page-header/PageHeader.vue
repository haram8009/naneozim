<script setup lang="ts">
import { RouterLink, type RouteLocationRaw } from 'vue-router'
import chevronRight from '@/assets/icons/chevron-right.svg'
import x from '@/assets/icons/x.svg'
import AppIcon from '@/components/atoms/app-icon/AppIcon.vue'

/**
 * 아래 탭이 없는 화면의 앱 바. 기본은 뒤로 + 제목(짐 추가·수정).
 * `close`면 닫기(X) + 가운데 제목이다(수하물 허용량 1122:7825).
 * `center`면 뒤로 + 가운데 제목이다(초기 짐 고르기 · 방 만들기 1314:5111).
 * `back`이 없으면 링크 대신 버튼이고 `back` 이벤트로 알린다(기록을 되돌릴 때).
 */
defineProps<{ title: string; back?: RouteLocationRaw; close?: boolean; center?: boolean }>()
const emit = defineEmits<{ back: [] }>()
</script>

<template>
  <header class="sticky top-0 z-10 flex h-14 shrink-0 items-center bg-paper gap-1 px-2">
    <component
      :is="back ? RouterLink : 'button'"
      :to="back"
      :type="back ? undefined : 'button'"
      :aria-label="close ? '닫기' : '뒤로'"
      class="flex size-11 items-center justify-center text-ink"
      @click="back || emit('back')"
    >
      <AppIcon v-if="close" :src="x" class="size-6" />
      <AppIcon v-else :src="chevronRight" class="size-6 rotate-180" />
    </component>
    <h1 v-if="close || center" class="absolute inset-x-14 text-center text-16 font-bold text-ink">
      {{ title }}
    </h1>
    <h1 v-else class="text-20 font-bold text-ink">{{ title }}</h1>
  </header>
</template>
