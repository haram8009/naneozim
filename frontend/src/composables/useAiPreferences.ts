import { onScopeDispose, ref } from 'vue'
import { ApiError, api, call } from '@/api/client'
import type { components } from '@/api/schema'
import { useTripErrorHandler } from './useTripErrorHandler'

type AiPreferences = components['schemas']['AiPreferencesResponse']
type Channel = components['schemas']['UpdateAiPreferencesRequest']['channel']

/**
 * 계정의 AI 전송 설정(S23, #437). 불러오기 전에는 null이고, 처음 불러오다 실패하면 `failed`가 참이다.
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

  async function load() {
    if (loading.value) return
    loading.value = true
    try {
      const loaded = await call(api.GET('/me/ai-preferences'))
      if (left) return
      preferences.value = loaded
      failed.value = false
    } catch (error) {
      if (left) return
      if (!(error instanceof ApiError) || error.code === 'UNAUTHENTICATED')
        return handleError(error)
      failed.value = !preferences.value
    } finally {
      loading.value = false
    }
  }

  async function choose(channel: Channel, enabled: boolean) {
    if (saving.value || !preferences.value) return
    saving.value = true
    const { text, photo } = preferences.value.noticeVersion
    try {
      const saved = await call(
        api.PATCH('/me/ai-preferences', {
          body: { channel, enabled, noticeVersion: channel === 'TEXT' ? text : photo },
        }),
      )
      if (!left) preferences.value = saved
    } catch (error) {
      if (left) return
      handleError(error)
      // 그사이 안내가 바뀌었다. 새 안내 버전과 선택을 다시 받는다.
      if (error instanceof ApiError && error.code === 'INVALID_INPUT') await load()
    } finally {
      saving.value = false
    }
  }

  void load()
  return { preferences, loading, failed, saving, load, choose }
}
