import { computed, onScopeDispose, ref, watch, type Ref } from 'vue'
import { ApiError, api, call } from '@/api/client'
import type { components } from '@/api/schema'
import { useTripErrorHandler } from './useTripErrorHandler'

export type CatalogSuggestion = components['schemas']['CatalogSuggestionResponse']

/** 외부 처리에 동의했는지. 브라우저에 계속 기억해 다음부터 안내 없이 찾는다(log 12/22). */
export const CONSENT_KEY = 'naneozim:catalog-consent'

function readConsent(): boolean {
  try {
    return localStorage.getItem(CONSENT_KEY) === '1'
  } catch {
    return false
  }
}

/**
 * 이름 확인(N03)의 '비슷한 품목 찾기'. 사용자가 누를 때만, 동의한 뒤에만 후보를 요청한다(log 12/21 '이름 매칭 API').
 * 서버는 실패해도 200과 status를 준다. 그 밖의 오류(400 INVALID_INPUT, 5xx, 연결 끊김)도 FAILED처럼
 * 후보 없음으로 두고 토스트를 띄우지 않는다. 이 기능은 저장·확정을 막지 않아 사용자가 실패를 알 필요가 없다.
 * 로그인 끊김과 멤버가 아닌 여행방만 여행방 화면 규칙대로 처리한다.
 * 요청마다 순번을 올리고, 이름이나 방이 바뀌면 받은 후보와 기다리던 응답을 버린다.
 * `off`를 넘기면 꺼짐을 거기에 기억한다. 이 컴포저블을 쓰는 표시가 다시 그려져도 꺼짐을 잊지 않게 할 때 쓴다.
 */
export function useCatalogSuggestion(
  tripId: Ref<string>,
  name: () => string,
  options: { off?: Ref<boolean> } = {},
) {
  const consented = ref(readConsent())
  const searching = ref(false)
  const result = ref<CatalogSuggestion | null>(null)
  /** 서버가 기능을 꺼 두었으면(OFF) 찾기 링크를 숨긴다. */
  const off = options.off ?? ref(false)
  const handleError = useTripErrorHandler()
  let latest = 0

  function forget() {
    latest += 1
    searching.value = false
    result.value = null
  }
  watch(() => `${tripId.value}\n${name().trim()}`, forget)
  // 꺼짐은 방마다 다를 수 있어 다른 방으로 가면 다시 찾을 수 있게 한다. 넘겨받은 `off`는 넘긴 쪽이 잊는다.
  if (!options.off) watch(tripId, () => (off.value = false))
  onScopeDispose(() => {
    latest += 1
  })

  /** 후보가 하나 이상 왔는지. READY와 MATCHED만 후보를 준다. */
  const found = computed(
    () =>
      (result.value?.status === 'READY' || result.value?.status === 'MATCHED') &&
      result.value.candidates.length > 0,
  )

  function consent() {
    consented.value = true
    try {
      localStorage.setItem(CONSENT_KEY, '1')
    } catch {
      // 저장하지 못하면 이 화면에서만 기억한다.
    }
  }

  /** 후보를 찾는다. 동의 전이거나 이름이 1~20자가 아니거나 응답이 늦게 와 버리면 null. */
  async function search(): Promise<CatalogSuggestion | null> {
    const trimmed = name().trim()
    if (!consented.value || trimmed.length < 1 || trimmed.length > 20) return null
    const request = ++latest
    searching.value = true
    let next: CatalogSuggestion
    try {
      next = await call(
        api.POST('/trips/{tripId}/catalog-suggestions', {
          params: { path: { tripId: tripId.value } },
          body: { name: trimmed, externalProcessing: true },
        }),
      )
    } catch (error) {
      if (request !== latest) return null
      if (
        !(error instanceof ApiError) ||
        error.code === 'UNAUTHENTICATED' ||
        error.code === 'TRIP_NOT_FOUND'
      ) {
        searching.value = false
        handleError(error)
        return null
      }
      next = { status: 'FAILED', candidates: [], keepsDetail: /\d/.test(trimmed) }
    }
    if (request !== latest) return null
    searching.value = false
    if (next.status === 'OFF') off.value = true
    result.value = next
    return next
  }

  return { consented, consent, searching, result, found, off, search }
}
