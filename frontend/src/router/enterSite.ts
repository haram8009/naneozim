import type { RouteLocationNormalized, RouteLocationRaw } from 'vue-router'
import { api, ApiError, call } from '@/api/client'
import { isStandalone } from '@/composables/useInstallGuide'
import { useToastStore } from '@/stores/useToastStore'

export const LOGIN_ERROR_MESSAGE = '카카오 로그인에 실패했어요. 다시 시도해 주세요.'

/**
 * 사이트 주소를 열면 마지막으로 연 방으로, 방이 없으면 만들기 처음 화면으로, 로그인하지 않았으면
 * 첫 방문 소개로 보낸다(S3, log 12/22). 카카오로 바로 보내지 않는다. 로그인은 방을 만들 때 한다.
 * 로그인하다 실패해 돌아온 사람은 이미 만들던 중이라 소개를 거치지 않고 만들기로 보낸다(NT81).
 * 홈 화면에서 연 사람은 쓰던 사람이라, 실패해도 다시 로그인할 수 있는 소개로 보낸다(#348).
 * 어느 쪽이든 다른 주소로 보내므로 `?loginError`도 주소에서 사라진다.
 */
export async function enterSite(
  to: RouteLocationNormalized,
  from: RouteLocationNormalized,
): Promise<RouteLocationRaw> {
  const toast = useToastStore()
  const loginFailed = 'loginError' in to.query
  if (loginFailed) toast.show(LOGIN_ERROR_MESSAGE)

  try {
    const { lastTripId } = await call(api.GET('/me'))
    if (lastTripId !== null) {
      return { name: 'trip-home', params: { tripId: lastTripId } }
    }
  } catch (error) {
    if (!(error instanceof ApiError)) throw error
    // 토스트는 하나뿐이라, 로그인 실패 안내를 서버 오류 문구로 덮지 않는다.
    if (loginFailed && !isStandalone()) return { name: 'trip-create' }
    if (error.code === 'UNAUTHENTICATED') return { name: 'intro' }
    // 오류 화면이 이미 안내한다. '다시 시도'가 또 실패했을 때만 눌린 것을 토스트로 알린다.
    if (from.name === 'entry-error') toast.show(error.message)
    return { name: 'entry-error' }
  }
  return { name: 'trip-create' }
}
