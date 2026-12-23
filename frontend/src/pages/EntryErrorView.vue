<script setup lang="ts">
import { useTemplateRef } from 'vue'
import { RouterLink } from 'vue-router'
import { buttonVariants } from '@/components/atoms/button'
import BrandHeader from '@/components/molecules/brand-header/BrandHeader.vue'
import PrivacyLink from '@/components/molecules/privacy-link/PrivacyLink.vue'
import { useReturnFocus } from '@/composables/useReturnFocus'

/** 사이트 입구에서 내 정보를 못 불러왔을 때(log 12/22). '다시 시도'는 입구로 가서 보낼 곳을 다시 고른다. */
const feedbackLink = useTemplateRef<{ $el: HTMLElement }>('feedback')
useReturnFocus(feedbackLink, { name: 'feedback' })
</script>

<template>
  <div class="flex min-h-dvh flex-col">
    <BrandHeader />
    <main class="flex flex-1 flex-col gap-3.5 px-5 pt-1.5 pb-6">
      <h1 class="text-26 font-bold text-ink">여행방을 확인하지 못했어요</h1>
      <p class="text-16 text-ink-2">연결 상태를 확인한 뒤 다시 시도해 주세요.</p>
    </main>
    <footer class="sticky bottom-0 flex flex-col gap-2.5 bg-paper px-5 pt-3 pb-safe-7">
      <RouterLink
        replace
        :to="{ name: 'entry' }"
        :class="buttonVariants()"
        class="flex items-center justify-center"
      >
        다시 시도
      </RouterLink>
      <p class="flex justify-center gap-4 text-14 text-muted">
        <RouterLink ref="feedback" :to="{ name: 'feedback' }" class="py-3 underline"
          >의견 보내기</RouterLink
        >
        <PrivacyLink />
      </p>
    </footer>
  </div>
</template>
