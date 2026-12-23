import { ref } from 'vue'
import { api, ApiError, call } from '@/api/client'

/** 로그인 여부를 모르는 공개 화면에서만 조회한다. 조회 실패는 원래 동작을 막지 않는다. */
export function useLoginHelp() {
  const guest = ref(false)
  call(api.GET('/me')).catch((error: unknown) => {
    guest.value = error instanceof ApiError && error.code === 'UNAUTHENTICATED'
  })
  return guest
}
