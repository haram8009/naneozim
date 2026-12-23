<script setup lang="ts">
import { computed, ref, useTemplateRef } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ApiError, api, call } from '@/api/client'
import { betaAvailable, betaConsent, setBetaConsent, stopBetaEverywhere } from '@/utils/betaEvents'
import SwitchRow from '@/components/molecules/switch-row/SwitchRow.vue'
import MenuRow from '@/components/molecules/menu-row/MenuRow.vue'
import PageHeader from '@/components/molecules/page-header/PageHeader.vue'
import { useReturnFocus } from '@/composables/useReturnFocus'
import { useTripErrorHandler } from '@/composables/useTripErrorHandler'
import { useToastStore } from '@/stores/useToastStore'

/**
 * 내 계정(Figma 1393:7169, #417). 내 정보의 '내 계정'이나, 여행방이 없어도 되는 내 여행 머리글(`/account`, #472)로 연다.
 * 서버에 이름과 이메일이 없어 프로필을 두지 않는다(log 12/22).
 */
const route = useRoute()
const router = useRouter()
const toast = useToastStore()
const handleError = useTripErrorHandler()
const aiSettings = route.params.tripId
  ? { name: 'my-ai-settings', params: { tripId: String(route.params.tripId) } }
  : { name: 'ai-settings' }
useReturnFocus(useTemplateRef<{ $el: HTMLElement }>('ai'), aiSettings)
useReturnFocus(useTemplateRef<{ $el: HTMLElement }>('privacy'), { name: 'privacy' })
useReturnFocus(useTemplateRef<{ $el: HTMLElement }>('withdraw'), { name: 'withdraw' })

const back = computed(() =>
  route.params.tripId
    ? { name: 'my-info', params: { tripId: String(route.params.tripId) } }
    : { name: 'trips' },
)

/** 보낸 뒤 화면을 옮길 때까지 다시 보내지 않는다. */
const sending = ref(false)

/**
 * 이 브라우저에서 로그아웃하고 사이트 입구로 간다. 입구는 로그인하지 않은 사람에게 소개를 보인다.
 * 이미 로그아웃된 상태(401)도 같은 결과다. 함께 쓰는 기기에 남지 않게 쓰던 내용(sessionStorage)을 지운다.
 */
async function logout() {
  if (sending.value) return
  sending.value = true
  try {
    await call(api.POST('/auth/logout'))
  } catch (error) {
    if (!(error instanceof ApiError) || error.code !== 'UNAUTHENTICATED') {
      sending.value = false
      return handleError(error)
    }
  }
  try {
    window.sessionStorage.clear()
  } catch {
    // 저장소를 막은 브라우저에는 지울 것도 없다.
  }
  stopBetaEverywhere()
  toast.show('로그아웃했어요.')
  await router.replace({ name: 'entry' })
}
</script>

<template>
  <div>
    <PageHeader title="내 계정" center :back="back" />
    <main class="border-t border-line pb-6">
      <MenuRow ref="ai" :to="aiSettings" chevron>AI 전송 설정</MenuRow>
      <SwitchRow
        v-if="betaAvailable"
        class="my-2"
        label="이용 분석 참여 (선택)"
        description="이 탭에서 서비스 개선을 위해 가명 번호와 이용한 기능, 짐 작성 시간, 사진으로 체크한 짐 수를 미국 PostHog로 보내요. 꺼도 모든 기능을 쓸 수 있고, 끄면 바로 전송을 멈춰요."
        :model-value="betaConsent"
        @update:model-value="setBetaConsent"
      />
      <MenuRow ref="privacy" :to="{ name: 'privacy' }" chevron>개인정보 처리방침</MenuRow>
      <MenuRow
        button
        :danger="!sending"
        :disabled="sending"
        :aria-disabled="sending"
        @click="logout"
      >
        로그아웃
      </MenuRow>
      <MenuRow ref="withdraw" :to="{ name: 'withdraw' }" quiet>회원 탈퇴</MenuRow>
    </main>
  </div>
</template>
