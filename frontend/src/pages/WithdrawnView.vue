<script setup lang="ts">
import { onMounted, useTemplateRef } from 'vue'
import { useRouter } from 'vue-router'
import { Button } from '@/components/atoms/button'
import BrandHeader from '@/components/molecules/brand-header/BrandHeader.vue'
import PrivacyLink from '@/components/molecules/privacy-link/PrivacyLink.vue'

/** 탈퇴 완료(Figma 1441:8662, #472). 탈퇴를 마친 직후에만 열린다(라우터). [처음으로]는 첫 방문 소개로 간다. */
const router = useRouter()

// 누른 버튼이 사라졌으니 결과를 읽도록 제목으로 포커스를 옮긴다.
const title = useTemplateRef('title')
onMounted(() => title.value?.focus())
</script>

<template>
  <div class="flex min-h-dvh flex-col">
    <BrandHeader />
    <main class="flex flex-1 flex-col gap-3.5 px-5 pt-1.5 pb-6 break-keep">
      <h1 ref="title" tabindex="-1" class="text-26 font-bold text-ink outline-none">탈퇴했어요</h1>
      <p class="text-16 text-ink-2">계정과 내 짐 기록을 지우고 카카오 연결도 끊었어요.</p>
      <p class="text-14 text-muted">다른 기기에서 쓰던 내용은 그 기기에 남아 있을 수 있어요.</p>
    </main>
    <footer class="sticky bottom-0 flex flex-col gap-2.5 bg-paper px-5 pt-3 pb-safe-7">
      <Button @click="router.replace({ name: 'entry' })">처음으로</Button>
      <p class="text-center text-14 text-muted"><PrivacyLink /></p>
    </footer>
  </div>
</template>
