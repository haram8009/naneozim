<script setup lang="ts">
import { useRouter } from 'vue-router'
import PageHeader from '@/components/molecules/page-header/PageHeader.vue'

/**
 * 개인정보 처리방침. 로그인 없이 열린다(NT53). 운영 주체와 삭제 요청 이메일이 정해지면
 * docs/plan/privacy-beta.md의 문안과 삭제 요청 안내를 채운다. 그 전에는 미정 문구를 공개하지 않는다(log 12/22).
 */
const router = useRouter()

/** 링크로 왔으면 온 화면으로, 주소로 바로 열었으면 사이트 입구로 간다. */
function back() {
  if (router.options.history.state.back) router.back()
  else void router.replace({ name: 'entry' })
}
</script>

<template>
  <PageHeader title="개인정보 처리방침" @back="back" />
  <main class="px-5 pt-3.5">
    <p class="text-16 text-ink-2">준비 중이에요.</p>
  </main>
</template>
