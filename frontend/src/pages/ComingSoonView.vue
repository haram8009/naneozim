<script setup lang="ts">
import { computed } from 'vue'
import { useRoute } from 'vue-router'
import PageHeader from '@/components/molecules/page-header/PageHeader.vue'
import { useDocumentTitle } from '@/composables/useDocumentTitle'

/**
 * 여행방 관리에서 가는 곳 중 아직 화면이 없는 곳(이슈 #253 '미룸'의 내 여행·계정 설정,
 * 구현이 12/18 이후이고 Figma가 [이후]인 여행 정보 수정(log S1 '여행 정보 수정', figma-map)).
 * 개인정보 처리방침처럼 '준비 중이에요.' 한 줄을 둔다(log 12/13). 뒤로 가면 여행방 관리로 돌아간다.
 */
const TITLES = { trip: '여행 정보 수정', trips: '내 여행', account: '계정 설정' } as const

const route = useRoute()
const title = computed(() => TITLES[route.params.section as keyof typeof TITLES])
useDocumentTitle(title)
</script>

<template>
  <PageHeader
    :title="title"
    :back="{ name: 'trip-manage', params: { tripId: String(route.params.tripId) } }"
  />
  <main class="px-5 pt-3.5">
    <p class="text-16 text-ink-2">준비 중이에요.</p>
  </main>
</template>
