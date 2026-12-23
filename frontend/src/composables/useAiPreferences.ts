import { onScopeDispose, ref } from 'vue'
import { ApiError, api, call } from '@/api/client'
import type { components } from '@/api/schema'
import { useTripErrorHandler } from './useTripErrorHandler'

type AiPreferences = components['schemas']['AiPreferencesResponse']
type Channel = components['schemas']['UpdateAiPreferencesRequest']['channel']

/**
 * 계정의 AI 전송 설정(S23, #437). `load`를 부르기 전에는 null이고, 처음 불러오다 실패하면 `failed`가 참이다.
 * `load`와 `choose`는 새 값을 받았는지를 돌려준다. 실패했거나 그사이 화면을 떠났으면 거짓이다.
 * 항목마다 고르지 않음(null)·거절(false)·허용(true)이고, 바꿀 때 받아 둔 안내 버전을 함께 보낸다.
 * 응답이 두 항목을 모두 담아 서로 덮어쓰지 않게 한 번에 하나만 저장한다.
 */
export function useAiPreferences() {
  const preferences = ref<AiPreferences | null>(null)
  const loading = ref(false)
  const failed = ref(false)
  const saving = ref(false)
  const handleError = useTripErrorHandler()

  // 화면을 떠나면 오고 있던 응답은 버린다.
  let left = false
  onScopeDispose(() => (left = true))

  async function load(): Promise<boolean> {
    if (loading.value) return false
    loading.value = true
    try {
      const loaded = await call(api.GET('/me/ai-preferences'))
      if (left) return false
      preferences.value = loaded
      failed.value = false
      return true
    } catch (error) {
      if (left) return false
      if (!(error instanceof ApiError) || error.code === 'UNAUTHENTICATED') handleError(error)
      else failed.value = !preferences.value
      return false
    } finally {
      loading.value = false
    }
  }

  async function choose(channel: Channel, enabled: boolean): Promise<boolean> {
    if (saving.value || !preferences.value) return false
    saving.value = true
    const { text, photo } = preferences.value.noticeVersion
    try {
      const saved = await call(
        api.PATCH('/me/ai-preferences', {
          body: { channel, enabled, noticeVersion: channel === 'TEXT' ? text : photo },
        }),
      )
      if (left) return false
      preferences.value = saved
      return true
    } catch (error) {
      if (left) return false
      handleError(error)
      // 그사이 안내가 바뀌었다. 새 안내 버전과 선택을 다시 받는다.
      if (error instanceof ApiError && error.code === 'INVALID_INPUT') await load()
      return false
    } finally {
      saving.value = false
    }
  }

  return { preferences, loading, failed, saving, load, choose }
}
