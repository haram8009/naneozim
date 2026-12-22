<script setup lang="ts">
import { ref, useTemplateRef } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ApiError, api, call } from '@/api/client'
import MenuRow from '@/components/molecules/menu-row/MenuRow.vue'
import PageHeader from '@/components/molecules/page-header/PageHeader.vue'
import { useReturnFocus } from '@/composables/useReturnFocus'
import { useTripErrorHandler } from '@/composables/useTripErrorHandler'
import { useToastStore } from '@/stores/useToastStore'

/**
 * 내 계정(Figma 1393:7169, #417). 메뉴의 '내 계정'으로 연다.
 * 서버에 이름과 이메일이 없어 프로필을 두지 않고, 회원 탈퇴는 API가 생길 때까지 숨긴다(log 12/22).
 */
const route = useRoute()
const router = useRouter()
const toast = useToastStore()
const handleError = useTripErrorHandler()
useReturnFocus(useTemplateRef<{ $el: HTMLElement }>('privacy'), { name: 'privacy' })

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
  toast.show('로그아웃했어요.')
  await router.replace({ name: 'entry' })
}
</script>

<template>
  <div>
    <PageHeader
      title="내 계정"
      center
      :back="{ name: 'trip-menu', params: { tripId: String(route.params.tripId) } }"
    />
    <main class="border-t border-line pb-6">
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
    </main>
  </div>
</template>
