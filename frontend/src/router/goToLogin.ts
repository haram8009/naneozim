import { trackBeta } from '@/utils/betaEvents'
import { loginUrl } from '@/api/client'

/** 카카오 로그인으로 보낸다. 로그인 뒤 `path`로 돌아온다. */
export function goToLogin(path: string) {
  trackBeta({ name: 'login_start' })
  window.location.assign(loginUrl(path))
}
