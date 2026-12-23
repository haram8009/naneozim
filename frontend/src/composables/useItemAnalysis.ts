import { computed, onScopeDispose, ref, watch, type Ref } from 'vue'
import { ApiError, api, call } from '@/api/client'
import type { components } from '@/api/schema'
import { useAiPreferences } from './useAiPreferences'
import { useTripErrorHandler } from './useTripErrorHandler'

export type ItemAnalysis = components['schemas']['ItemAnalysis']

/** 화면의 요청 단계와 서버가 준 상태. `IDLE`은 아직 묻지 않음, `CANCELLED`는 사용자가 취소함. */
export type AnalysisPhase = 'IDLE' | 'ANALYZING' | 'CANCELLED' | ItemAnalysis['status']

/** 한 줄만 보내므로 줄을 가리키는 값은 고정이다. */
const ROW_ID = 'item'

/**
 * 짐 이름 자동 분석(S24, F-03-02·03·16). 이름 입력을 마치면(`finishName`: 포커스 해제나 Enter) 한 번 묻는다.
 * - 이름이나 방이 바뀌거나 취소하면 `version`을 올려, 그 전에 보낸 요청의 응답을 모두 버린다. A→B→A도 앞 A의 응답을 쓰지 않는다.
 * - 같은 이름은 분석 중이든 끝났든(취소·실패 포함) 저절로 다시 묻지 않는다. 다시 묻는 것은 사용자가 누를 때(`run`)만이다.
 * - 짐 수정에서 저장된 이름(`savedName`) 그대로면 저절로 묻지 않는다.
 * - 짐 이름 전송을 지금 안내로 허용한 계정만 묻는다. 고르지 않았거나(`consent` null) 거절했으면(false) 보내지 않고
 *   `CONSENT_REQUIRED`로 둔다. 선택은 한 번 받아 두고, 서버가 허용이 풀렸다고 알리면 다시 받는다. 받지 못하면 `FAILED`다.
 * AI를 쓰지 못해도 서버는 200과 상태를 준다. 그 밖의 오류는 `FAILED`로 두고, 로그인 끊김과 멤버가 아닌
 * 여행방은 여행방 화면 규칙대로, 이름을 거부하면(400) 서버 문구를 토스트로 알린다.
 * 결과의 무게는 여기서 칸에 채우지 않는다. 무게 칸은 useItemFormCarriage만 다룬다.
 */
export function useItemAnalysis(
  tripId: Ref<string>,
  query: () => { name: string; quantity: number; excludeItemId?: number },
  { savedName }: { savedName?: () => string | undefined } = {},
) {
  const phase = ref<AnalysisPhase>('IDLE')
  const result = ref<(ItemAnalysis & { quantity: number }) | null>(null)
  /** 서버가 분석을 꺼 두었는지. 이름을 고쳐도 기억하고 다른 방으로 가면 잊는다. */
  const off = ref(false)
  const handleError = useTripErrorHandler()
  const { preferences, saving, load, choose } = useAiPreferences()
  /** 짐 이름 전송 선택. 아직 받지 않았으면 undefined, 고르지 않았으면 null. */
  const consent = computed(() => preferences.value?.textEnabled)
  // 이름을 고쳐 다시 물어도 선택은 한 번만 받는다. 뒤의 요청은 앞 응답을 함께 기다린다.
  let loading: Promise<boolean> | null = null
  function loadConsent() {
    loading ??= load().finally(() => (loading = null))
    return loading
  }
  // 서버가 먼저 배포되지 않아 값이 없을 때도 꺼짐으로 본다. 모르면서 동의를 받지 않는다(#528).
  const sendingOff = () => preferences.value?.available?.text !== true
  let version = 0

  function reset(next: AnalysisPhase) {
    version += 1
    phase.value = next
    if (next === 'IDLE' || !result.value?.cautionItem) result.value = null
  }
  // 이름을 고친 그 순간에 앞 결과를 무효로 한다. 렌더를 기다리면 그사이 온 응답이 새 이름에 붙는다.
  watch(
    () => `${tripId.value}\n${query().name.trim()}`,
    () => reset('IDLE'),
    { flush: 'sync' },
  )
  watch(tripId, () => (off.value = false))
  onScopeDispose(() => (version += 1))

  async function run() {
    const { name, quantity, excludeItemId } = query()
    const trimmed = name.trim()
    if (phase.value === 'ANALYZING' || trimmed.length < 1 || trimmed.length > 20) return
    reset('ANALYZING')
    const request = version
    const stale = () => request !== version
    try {
      if (!preferences.value && !(await loadConsent())) {
        if (!stale()) phase.value = 'FAILED'
        return
      }
      if (stale()) return
      if (sendingOff()) {
        off.value = true
        phase.value = 'OFF'
        return
      }
      if (consent.value !== true) {
        phase.value = 'CONSENT_REQUIRED'
        return
      }
      const { rows } = await call(
        api.POST('/trips/{tripId}/item-analyses', {
          params: { path: { tripId: tripId.value } },
          body: {
            rows: [
              {
                clientRowId: ROW_ID,
                name: trimmed,
                quantity,
                ...(excludeItemId !== undefined && { excludeItemId }),
              },
            ],
          },
        }),
      )
      if (stale()) return
      const row = rows.find(({ clientRowId }) => clientRowId === ROW_ID)
      if (row?.status === 'CONSENT_REQUIRED') {
        const loaded = await loadConsent()
        // 받지 못했으면 옛 허용을 버려 다음에는 선택부터 다시 받게 한다.
        if (!loaded) preferences.value = null
        if (stale()) return
        if (!loaded) {
          phase.value = 'FAILED'
          return
        }
      }
      if (row) result.value = { ...row, quantity }
      phase.value = row?.status ?? 'FAILED'
      if (row) off.value = row.status === 'OFF'
    } catch (error) {
      if (stale()) return
      phase.value = 'FAILED'
      if (
        !(error instanceof ApiError) ||
        error.code === 'UNAUTHENTICATED' ||
        error.code === 'INVALID_INPUT' ||
        error.code === 'TRIP_NOT_FOUND'
      )
        handleError(error)
    }
  }

  /** 이름 입력을 마쳤다. 같은 이름으로 이미 물었거나 저장된 이름이면 아무것도 하지 않는다. */
  function finishName() {
    if (phase.value !== 'IDLE' || query().name.trim() === savedName?.()) return
    void run()
  }

  function cancel() {
    if (phase.value === 'ANALYZING') reset('CANCELLED')
  }

  /**
   * 전송을 허용하거나 거절해 계정에 저장한다. 저장했는지를 돌려준다. 이미 그 선택이면 보내지 않는다.
   * 안내를 보는 사이 서버가 전송을 껐으면 `OFF`로 두고 거짓을 돌려준다.
   */
  async function decide(enabled: boolean) {
    if (consent.value === enabled) return true
    const saved = await choose('TEXT', enabled)
    if (!preferences.value || !sendingOff()) return saved
    off.value = true
    if (phase.value === 'CONSENT_REQUIRED') phase.value = 'OFF'
    return false
  }

  return { phase, result, off, consent, deciding: saving, decide, run, finishName, cancel }
}
