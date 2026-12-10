import type { RouteLocationNormalized, RouteLocationRaw } from 'vue-router'
import { api, ApiError, call } from '@/api/client'
import { useToastStore } from '@/stores/useToastStore'

export const LOGIN_ERROR_MESSAGE = '카카오 로그인에 실패했어요. 다시 시도해 주세요.'

/**
 * 사이트 주소를 열면 마지막으로 연 방으로, 방이 없거나 로그인하지 않았으면 만들기 처음 화면으로 보낸다(S3, log 12/10).
 * 로그인하지 않았어도 카카오로 바로 보내지 않는다. 로그인은 '만들기'를 누를 때 한다.
 * 어느 쪽이든 다른 주소로 보내므로 `?loginError`도 주소에서 사라진다.
 */
export async function enterSite(to: RouteLocationNormalized): Promise<RouteLocationRaw> {
  const toast = useToastStore()
  const loginFailed = 'loginError' in to.query
  if (loginFailed) toast.show(LOGIN_ERROR_MESSAGE)

  try {
    const { lastTripId } = await call(api.GET('/me'))
    if (lastTripId !== null) {
      return { name: 'trip-home', params: { tripId: String(lastTripId) } }
    }
  } catch (error) {
    if (!(error instanceof ApiError)) throw error
    // 토스트는 하나뿐이라, 로그인 실패 안내를 서버 오류 문구로 덮지 않는다.
    if (error.code !== 'UNAUTHENTICATED' && !loginFailed) toast.show(error.message)
  }
  return { name: 'trip-create' }
}
