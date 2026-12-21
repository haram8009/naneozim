import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { effectScope, nextTick, ref } from 'vue'
import { flushPromises } from '@vue/test-utils'
import { delay, http, HttpResponse } from 'msw'
import type { components } from '@/api/schema'
import { server } from '@/mocks/server'
import { CONSENT_KEY, useCatalogSuggestion } from '../useCatalogSuggestion'

type SuggestionRequest = components['schemas']['CatalogSuggestionRequest']

const handleError = vi.fn<(error: unknown) => void>()
vi.mock('../useTripErrorHandler', () => ({ useTripErrorHandler: () => handleError }))

beforeEach(() => localStorage.clear())
afterEach(() => handleError.mockClear())

function start(initial = '배터리') {
  const name = ref(initial)
  const tripId = ref('okinawaTrip_7')
  const scope = effectScope()
  const suggestion = scope.run(() => useCatalogSuggestion(tripId, () => name.value))!
  return { name, tripId, scope, ...suggestion }
}

/** 보낸 본문을 받아 두고 정한 응답을 준다. */
function respond(body: components['schemas']['CatalogSuggestionResponse'], wait = 0) {
  const sent: SuggestionRequest[] = []
  server.use(
    http.post('*/api/trips/:tripId/catalog-suggestions', async ({ request }) => {
      sent.push((await request.json()) as SuggestionRequest)
      await delay(wait)
      return HttpResponse.json(body)
    }),
  )
  return sent
}

describe('useCatalogSuggestion', () => {
  it('동의하기 전에는 요청하지 않는다', async () => {
    const sent = respond({ status: 'NONE', candidates: [], keepsDetail: false })
    const { consented, search, scope } = start()
    expect(consented.value).toBe(false)
    expect(await search()).toBeNull()
    expect(sent).toHaveLength(0)
    scope.stop()
  })

  it('동의를 브라우저에 기억해 다음 화면에서도 묻지 않는다', () => {
    const first = start()
    first.consent()
    first.scope.stop()
    expect(localStorage.getItem(CONSENT_KEY)).toBe('1')
    const second = start()
    expect(second.consented.value).toBe(true)
    second.scope.stop()
  })

  it('앞뒤 공백을 지운 이름과 동의를 보내고 후보를 받는다', async () => {
    const sent = respond({
      status: 'READY',
      candidates: [{ catalogItemId: 2301, name: '보조배터리' }],
      keepsDetail: false,
    })
    const { consent, search, result, found, scope } = start('  배터리 ')
    consent()
    await search()
    expect(sent).toEqual([{ name: '배터리', externalProcessing: true }])
    expect(result.value?.candidates).toEqual([{ catalogItemId: 2301, name: '보조배터리' }])
    expect(found.value).toBe(true)
    scope.stop()
  })

  it('기다리는 동안 찾는 중이고 응답이 오면 끝난다', async () => {
    respond({ status: 'NONE', candidates: [], keepsDetail: false }, 50)
    const { consent, search, searching, scope } = start()
    consent()
    const done = search()
    expect(searching.value).toBe(true)
    await done
    expect(searching.value).toBe(false)
    scope.stop()
  })

  it('NT106 후보가 없거나 실패하면 후보 없음이다', async () => {
    respond({ status: 'FAILED', candidates: [], keepsDetail: false })
    const { consent, search, found, result, scope } = start()
    consent()
    await search()
    expect(result.value?.status).toBe('FAILED')
    expect(found.value).toBe(false)
    scope.stop()
  })

  it('NT106 서버 오류도 FAILED처럼 후보 없음으로 두고 토스트를 띄우지 않는다', async () => {
    server.use(
      http.post('*/api/trips/:tripId/catalog-suggestions', () =>
        HttpResponse.json(
          { code: 'INTERNAL_ERROR', message: '잠시 후 다시 시도해 주세요.' },
          { status: 500 },
        ),
      ),
    )
    const { consent, search, result, found, searching, scope } = start('배터리 20000mAh')
    consent()
    await search()
    expect(result.value).toEqual({ status: 'FAILED', candidates: [], keepsDetail: true })
    expect(found.value).toBe(false)
    expect(searching.value).toBe(false)
    expect(handleError).not.toHaveBeenCalled()
    scope.stop()
  })

  it.each([
    ['로그인이 끊기면', 401, 'UNAUTHENTICATED', '로그인이 필요해요.'],
    ['NT108 멤버가 아니면', 404, 'TRIP_NOT_FOUND', '여행방을 찾을 수 없어요.'],
  ] as const)('%s 여행방 오류 처리로 넘긴다', async (_, status, code, message) => {
    server.use(
      http.post('*/api/trips/:tripId/catalog-suggestions', () =>
        HttpResponse.json({ code, message }, { status }),
      ),
    )
    const { consent, search, result, scope } = start()
    consent()
    await search()
    expect(handleError).toHaveBeenCalledTimes(1)
    expect(result.value).toBeNull()
    scope.stop()
  })

  it('400 INVALID_INPUT도 후보 없음으로 두고 토스트를 띄우지 않는다', async () => {
    server.use(
      http.post('*/api/trips/:tripId/catalog-suggestions', () =>
        HttpResponse.json(
          { code: 'INVALID_INPUT', message: '입력값을 확인해 주세요.' },
          { status: 400 },
        ),
      ),
    )
    const { consent, search, result, scope } = start()
    consent()
    await search()
    expect(result.value?.status).toBe('FAILED')
    expect(handleError).not.toHaveBeenCalled()
    scope.stop()
  })

  it('기능이 꺼져 있으면 off가 된다', async () => {
    respond({ status: 'OFF', candidates: [], keepsDetail: false })
    const { consent, search, off, scope } = start()
    consent()
    await search()
    expect(off.value).toBe(true)
    scope.stop()
  })

  it('넘긴 off에 꺼짐을 기억해 다시 만들어도 꺼진 채로 둔다', async () => {
    respond({ status: 'OFF', candidates: [], keepsDetail: false })
    const off = ref(false)
    const scope = effectScope()
    const first = scope.run(() =>
      useCatalogSuggestion(ref('okinawaTrip_7'), () => '배터리', { off }),
    )!
    first.consent()
    await first.search()
    scope.stop()
    expect(off.value).toBe(true)
    const again = effectScope()
    const second = again.run(() =>
      useCatalogSuggestion(ref('okinawaTrip_7'), () => '배터리팩', { off }),
    )!
    expect(second.off.value).toBe(true)
    again.stop()
  })

  it('넘긴 off도 다른 여행방으로 바뀌면 잊는다', async () => {
    respond({ status: 'OFF', candidates: [], keepsDetail: false })
    const off = ref(false)
    const tripId = ref('okinawaTrip_7')
    const scope = effectScope()
    const suggestion = scope.run(() => useCatalogSuggestion(tripId, () => '배터리', { off }))!
    suggestion.consent()
    await suggestion.search()
    expect(off.value).toBe(true)
    tripId.value = 'osakaTrip_43'
    await nextTick()
    expect(off.value).toBe(false)
    scope.stop()
  })

  it('다른 여행방으로 바뀌면 꺼짐을 잊는다', async () => {
    respond({ status: 'OFF', candidates: [], keepsDetail: false })
    const { tripId, consent, search, off, scope } = start()
    consent()
    await search()
    tripId.value = 'osakaTrip_43'
    await nextTick()
    expect(off.value).toBe(false)
    scope.stop()
  })

  it('기다리는 중에 이름을 바꾸면 늦게 온 응답을 버린다', async () => {
    respond(
      {
        status: 'READY',
        candidates: [{ catalogItemId: 2301, name: '보조배터리' }],
        keepsDetail: false,
      },
      30,
    )
    const { name, consent, search, result, searching, scope } = start()
    consent()
    const done = search()
    name.value = '배터리팩'
    await nextTick()
    expect(searching.value).toBe(false)
    expect(await done).toBeNull()
    await flushPromises()
    expect(result.value).toBeNull()
    scope.stop()
  })

  it('이름이 바뀌면 받은 후보를 지운다', async () => {
    respond({
      status: 'READY',
      candidates: [{ catalogItemId: 2301, name: '보조배터리' }],
      keepsDetail: false,
    })
    const { name, consent, search, result, scope } = start()
    consent()
    await search()
    name.value = '배터리 '
    await nextTick()
    expect(result.value).not.toBeNull()
    name.value = '건전지'
    await nextTick()
    expect(result.value).toBeNull()
    scope.stop()
  })
})
