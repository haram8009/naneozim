import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { effectScope, nextTick, ref, type EffectScope } from 'vue'
import { http, HttpResponse } from 'msw'
import { ApiError } from '@/api/client'
import type { components } from '@/api/schema'
import { server } from '@/mocks/server'
import { useItemAnalysis, type ItemAnalysis } from '../useItemAnalysis'

type Request = components['schemas']['ItemAnalysesRequest']

const handleError = vi.fn<(error: unknown) => void>()
vi.mock('../useTripErrorHandler', () => ({ useTripErrorHandler: () => handleError }))

/** 짐 이름 전송 선택을 정하고, 선택을 받은 횟수를 센다. */
function preferences(textEnabled: boolean | null, extra: object = {}) {
  const count = { value: 0 }
  server.use(
    http.get('*/api/me/ai-preferences', () => {
      count.value += 1
      return HttpResponse.json({
        textEnabled,
        photoAcknowledged: null,
        noticeVersion: { text: 2, photo: 1 },
        available: { text: true, photo: true },
        ...extra,
      })
    }),
  )
  return count
}
beforeEach(() => preferences(true))

let scope: EffectScope | undefined
afterEach(() => {
  scope?.stop()
  handleError.mockClear()
})

function start(initial = '', extra: { quantity?: number; excludeItemId?: number } = {}) {
  const name = ref(initial)
  const tripId = ref('okinawaTrip_7')
  const savedName = ref<string>()
  scope = effectScope()
  const analysis = scope.run(() =>
    useItemAnalysis(tripId, () => ({ name: name.value, quantity: 1, ...extra }), {
      savedName: () => savedName.value,
    }),
  )!
  return { name, tripId, savedName, ...analysis }
}

function row(patch: Partial<ItemAnalysis> = {}): ItemAnalysis {
  return {
    clientRowId: 'item',
    status: 'READY',
    catalogItem: null,
    candidates: [],
    unitWeightG: null,
    weightSource: 'UNKNOWN',
    keepsDetail: false,
    availability: null,
    ...patch,
  }
}

/** 요청을 붙잡아 두고 부르는 쪽이 정한 순서로 답한다. */
function hold() {
  const sent: Request[] = []
  const answers: ((patch?: Partial<ItemAnalysis>) => void)[] = []
  server.use(
    http.post('*/api/trips/:tripId/item-analyses', async ({ request }) => {
      const body = (await request.json()) as Request
      sent.push(body)
      const patch = await new Promise<Partial<ItemAnalysis> | undefined>((resolve) =>
        answers.push(resolve),
      )
      return HttpResponse.json({
        rows: [row({ clientRowId: body.rows[0]!.clientRowId, ...patch })],
      })
    }),
  )
  return { sent, answers }
}

const settle = () => new Promise((resolve) => setTimeout(resolve, 20))

describe('useItemAnalysis', () => {
  it('이름 입력을 마치면 앞뒤 공백을 지운 이름과 수량, 고치는 짐을 보내고 결과를 받는다', async () => {
    const { sent, answers } = hold()
    const a = start('  배터리 ', { quantity: 2, excludeItemId: 201 })
    a.finishName()
    expect(a.phase.value).toBe('ANALYZING')
    await vi.waitFor(() => expect(answers).toHaveLength(1))
    expect(sent).toEqual([
      { rows: [{ clientRowId: 'item', name: '배터리', quantity: 2, excludeItemId: 201 }] },
    ])
    answers[0]!({ unitWeightG: 180, weightSource: 'AI' })
    await vi.waitFor(() => expect(a.phase.value).toBe('READY'))
    // AI가 추정한 무게도 버리지 않고 들고 있는다.
    expect(a.result.value).toMatchObject({ unitWeightG: 180, weightSource: 'AI' })
  })

  it.each([[''], ['   '], ['가'.repeat(21)]])(
    '이름이 1~20자가 아니면 보내지 않는다: "%s"',
    async (name) => {
      const { sent } = hold()
      const a = start(name)
      a.finishName()
      await a.run()
      await settle()
      expect(sent).toEqual([])
      expect(a.phase.value).toBe('IDLE')
    },
  )

  it('같은 이름은 분석 중에도, 끝난 뒤에도 한 번만 보낸다', async () => {
    const { sent, answers } = hold()
    const a = start('배터리')
    a.finishName()
    a.finishName()
    void a.run()
    await vi.waitFor(() => expect(answers).toHaveLength(1))
    answers[0]!({ status: 'NONE' })
    await vi.waitFor(() => expect(a.phase.value).toBe('NONE'))
    a.finishName()
    await settle()
    expect(sent).toHaveLength(1)
  })

  it('A→B→A로 고치면 앞 A와 B의 늦은 응답을 버리고 마지막 A의 응답만 쓴다', async () => {
    const { answers } = hold()
    const a = start('배터리')
    a.finishName()
    await vi.waitFor(() => expect(answers).toHaveLength(1))
    a.name.value = '드론'
    a.finishName()
    await vi.waitFor(() => expect(answers).toHaveLength(2))
    a.name.value = '배터리'
    a.finishName()
    await vi.waitFor(() => expect(answers).toHaveLength(3))
    answers[1]!({ unitWeightG: 900 })
    answers[0]!({ unitWeightG: 100 })
    await settle()
    expect(a.phase.value).toBe('ANALYZING')
    expect(a.result.value).toBeNull()
    answers[2]!({ unitWeightG: 180 })
    await vi.waitFor(() => expect(a.phase.value).toBe('READY'))
    expect(a.result.value?.unitWeightG).toBe(180)
  })

  it('이름을 고치면 앞 결과를 바로 지운다', async () => {
    const { answers } = hold()
    const a = start('배터리')
    a.finishName()
    await vi.waitFor(() => expect(answers).toHaveLength(1))
    answers[0]!()
    await vi.waitFor(() => expect(a.phase.value).toBe('READY'))
    a.name.value = '배터리팩'
    expect(a.phase.value).toBe('IDLE')
    expect(a.result.value).toBeNull()
  })

  it('취소하면 늦은 응답을 버리고, 같은 이름은 저절로 다시 보내지 않지만 직접 누르면 보낸다', async () => {
    const { sent, answers } = hold()
    const a = start('배터리')
    a.finishName()
    await vi.waitFor(() => expect(answers).toHaveLength(1))
    a.cancel()
    answers[0]!({ unitWeightG: 180 })
    await settle()
    expect(a.phase.value).toBe('CANCELLED')
    expect(a.result.value).toBeNull()
    a.finishName()
    await settle()
    expect(sent).toHaveLength(1)
    void a.run()
    await vi.waitFor(() => expect(sent).toHaveLength(2))
  })

  it('다른 여행방으로 바뀌면 앞 방의 응답을 버린다', async () => {
    const { answers } = hold()
    const a = start('배터리')
    a.finishName()
    await vi.waitFor(() => expect(answers).toHaveLength(1))
    a.tripId.value = 'osakaTrip_43'
    answers[0]!()
    await settle()
    expect(a.phase.value).toBe('IDLE')
  })

  it('짐 수정에서 저장된 이름 그대로면 저절로 보내지 않는다', async () => {
    const { sent } = hold()
    const a = start('배터리')
    a.savedName.value = '배터리'
    a.finishName()
    await settle()
    expect(sent).toEqual([])
    void a.run()
    await vi.waitFor(() => expect(sent).toHaveLength(1))
  })

  it.each(['FAILED', 'LIMITED', 'CONSENT_REQUIRED', 'OFF', 'NONE', 'MATCHED'] as const)(
    '서버가 준 상태 %s를 그대로 알리고 토스트는 띄우지 않는다',
    async (status) => {
      const { answers } = hold()
      const a = start('배터리')
      a.finishName()
      await vi.waitFor(() => expect(answers).toHaveLength(1))
      answers[0]!({ status })
      await vi.waitFor(() => expect(a.phase.value).toBe(status))
      expect(a.off.value).toBe(status === 'OFF')
      expect(handleError).not.toHaveBeenCalled()
    },
  )

  it('꺼짐은 이름을 고쳐도 기억하고 다른 여행방으로 가면 잊는다', async () => {
    const { answers } = hold()
    const a = start('배터리')
    a.finishName()
    await vi.waitFor(() => expect(answers).toHaveLength(1))
    answers[0]!({ status: 'OFF' })
    await vi.waitFor(() => expect(a.off.value).toBe(true))
    a.name.value = '배터리팩'
    await nextTick()
    expect(a.off.value).toBe(true)
    a.tripId.value = 'osakaTrip_43'
    await nextTick()
    expect(a.off.value).toBe(false)
  })

  it('EX-3-02 서버가 이름을 거부하면 실패로 두고 서버 문구로 고치라고 알린다', async () => {
    server.use(
      http.post('*/api/trips/:tripId/item-analyses', () =>
        HttpResponse.json(
          { code: 'INVALID_INPUT', message: '입력값을 확인해 주세요.' },
          { status: 400 },
        ),
      ),
    )
    const a = start('배터리')
    a.finishName()
    await vi.waitFor(() => expect(a.phase.value).toBe('FAILED'))
    expect(handleError).toHaveBeenCalledOnce()
  })

  it('서버 오류는 토스트 없이 실패로 두어 다시 시도하게 한다', async () => {
    server.use(
      http.post('*/api/trips/:tripId/item-analyses', () =>
        HttpResponse.json({ code: 'INTERNAL_ERROR', message: '오류' }, { status: 500 }),
      ),
    )
    const a = start('배터리')
    a.finishName()
    await vi.waitFor(() => expect(a.phase.value).toBe('FAILED'))
    expect(handleError).not.toHaveBeenCalled()
  })

  it('연결이 끊기거나 보낸 줄의 결과가 없으면 실패로 둔다', async () => {
    server.use(http.post('*/api/trips/:tripId/item-analyses', () => HttpResponse.error()))
    const a = start('배터리')
    a.finishName()
    await vi.waitFor(() => expect(a.phase.value).toBe('FAILED'))
    server.use(
      http.post('*/api/trips/:tripId/item-analyses', () => HttpResponse.json({ rows: [] })),
    )
    a.name.value = '드론'
    a.finishName()
    expect(a.phase.value).toBe('ANALYZING')
    await vi.waitFor(() => expect(a.phase.value).toBe('FAILED'))
    expect(handleError).not.toHaveBeenCalled()
  })

  it.each([
    [401, 'UNAUTHENTICATED'],
    [404, 'TRIP_NOT_FOUND'],
  ])('%i %s는 여행방 화면 규칙대로 처리한다', async (status, code) => {
    server.use(
      http.post('*/api/trips/:tripId/item-analyses', () =>
        HttpResponse.json({ code, message: '오류' }, { status }),
      ),
    )
    const a = start('배터리')
    a.finishName()
    await vi.waitFor(() => expect(handleError).toHaveBeenCalledOnce())
    expect(handleError.mock.calls[0]![0]).toBeInstanceOf(ApiError)
  })

  it.each([[null], [false]])(
    '전송을 허용하지 않은 계정(%s)이면 분석을 부르지 않는다',
    async (textEnabled) => {
      const loads = preferences(textEnabled)
      const { sent } = hold()
      const a = start('배터리')
      a.finishName()
      await vi.waitFor(() => expect(a.phase.value).toBe('CONSENT_REQUIRED'))
      expect(a.consent.value).toBe(textEnabled)
      a.name.value = '드론'
      a.finishName()
      await vi.waitFor(() => expect(a.phase.value).toBe('CONSENT_REQUIRED'))
      expect(sent).toEqual([])
      expect(loads.value).toBe(1)
    },
  )

  it('선택을 불러오는 사이 이름을 고쳐도 선택은 한 번만 받고 마지막 이름만 보낸다', async () => {
    const loads = preferences(true)
    const { sent } = hold()
    const a = start('배터리')
    a.finishName()
    a.name.value = '드론'
    a.finishName()
    await vi.waitFor(() => expect(sent).toHaveLength(1))
    await settle()
    expect(sent.map(({ rows }) => rows[0]!.name)).toEqual(['드론'])
    expect(loads.value).toBe(1)
  })

  it('선택을 불러오지 못하면 분석을 부르지 않고 실패로 두며, 다시 누르면 다시 받는다', async () => {
    server.use(
      http.get('*/api/me/ai-preferences', () =>
        HttpResponse.json({ code: 'INTERNAL_ERROR', message: '오류' }, { status: 500 }),
      ),
    )
    const { sent } = hold()
    const a = start('배터리')
    a.finishName()
    await vi.waitFor(() => expect(a.phase.value).toBe('FAILED'))
    expect(sent).toEqual([])
    preferences(true)
    void a.run()
    await vi.waitFor(() => expect(sent).toHaveLength(1))
  })

  it('다른 기기에서 허용을 거뒀으면 선택을 다시 받는다', async () => {
    const { answers } = hold()
    const a = start('배터리')
    a.finishName()
    await vi.waitFor(() => expect(answers).toHaveLength(1))
    preferences(false)
    answers[0]!({ status: 'CONSENT_REQUIRED' })
    await vi.waitFor(() => expect(a.phase.value).toBe('CONSENT_REQUIRED'))
    expect(a.consent.value).toBe(false)
  })

  it('허용이 풀렸는데 선택을 다시 받지 못하면 실패로 두고, 다시 누르면 선택부터 받는다', async () => {
    const { sent, answers } = hold()
    const a = start('배터리')
    a.finishName()
    await vi.waitFor(() => expect(answers).toHaveLength(1))
    server.use(
      http.get('*/api/me/ai-preferences', () =>
        HttpResponse.json({ code: 'INTERNAL_ERROR', message: '오류' }, { status: 500 }),
      ),
    )
    answers[0]!({ status: 'CONSENT_REQUIRED' })
    await vi.waitFor(() => expect(a.phase.value).toBe('FAILED'))
    preferences(false)
    await a.run()
    expect(a.phase.value).toBe('CONSENT_REQUIRED')
    expect(a.consent.value).toBe(false)
    expect(sent).toHaveLength(1)
  })

  it('서버가 전송을 꺼 두었으면 동의를 묻지 않고 꺼짐으로 둔다', async () => {
    preferences(null, { available: { text: false, photo: false } })
    const { sent } = hold()
    const a = start('배터리')
    a.finishName()
    await vi.waitFor(() => expect(a.phase.value).toBe('OFF'))
    expect(a.off.value).toBe(true)
    expect(sent).toEqual([])
  })

  it('전송을 켜 두었는지 모르면 꺼짐으로 보고 동의를 묻지 않는다', async () => {
    preferences(null, { available: undefined })
    const a = start('배터리')
    a.finishName()
    await vi.waitFor(() => expect(a.phase.value).toBe('OFF'))
  })

  it('화면을 떠나면 늦은 응답과 오류를 버린다', async () => {
    const { answers } = hold()
    const a = start('배터리')
    a.finishName()
    await vi.waitFor(() => expect(answers).toHaveLength(1))
    scope!.stop()
    answers[0]!()
    await settle()
    expect(a.result.value).toBeNull()
  })
})
