import { useRoute, useRouter } from 'vue-router'
import { ApiError } from '@/api/client'
import { goToLogin } from '@/router/goToLogin'
import { useToastStore } from '@/stores/useToastStore'

/**
 * 여행방 화면과 여행방 만들기의 요청 오류를 처리한다.
 * 401은 이 화면으로 돌아오게 로그인으로, 멤버가 아닌 여행방은 토스트와 내 여행으로(log 12/22),
 * 그 밖에는 서버 문구를 토스트로 띄운다.
 * 응답 전에 떠났으면(`stayed`가 거짓, useStayed) 없는 여행방이어도 토스트만 띄우고 지금 화면을 옮기지 않는다(#797).
 */
export function useTripErrorHandler() {
  const route = useRoute()
  const router = useRouter()
  const toast = useToastStore()

  return function handleError(error: unknown, stayed = true) {
    if (!(error instanceof ApiError)) throw error
    if (error.code === 'UNAUTHENTICATED') return goToLogin(route.fullPath)
    toast.show(error.message)
    if (stayed && error.code === 'TRIP_NOT_FOUND') void router.replace({ name: 'trips' })
  }
}
