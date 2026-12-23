import { afterEach, expect, it, vi } from 'vitest'
import {
  betaConsent,
  configureBeta,
  initBeta,
  recordApplication,
  onReassignment,
  setBetaConsent,
  trackBeta,
  trackPacking,
} from './betaEvents'

it('같은 적용과 재배정은 한 번만 세고 다른 짐·여행·출발 이후·철회 전 이력은 제외한다', () => {
  const send = vi.fn<typeof fetch>().mockResolvedValue(new Response())
  vi.stubGlobal('fetch', send)
  configureBeta('phc_fixture')
  setBetaConsent(true)
  const trip = { id: 'trip', startDate: '2099-01-01' }
  const item = { id: 1, version: 3, assigneeMemberId: 1 }
  recordApplication(trip.id, 'preview', [1])
  recordApplication(trip.id, 'preview', [1])
  onReassignment({ ...trip, id: 'other' }, item, 2)?.()
  onReassignment({ ...trip, startDate: '2000-01-01' }, item, 2)?.()
  onReassignment(trip, { ...item, id: 2 }, 2)?.()
  onReassignment(trip, item, 1)?.()
  expect(send).toHaveBeenCalledTimes(1)
  onReassignment(trip, item, 2)?.()
  onReassignment(trip, item, 2)?.()
  expect(send).toHaveBeenCalledTimes(2)
  setBetaConsent(false)
  setBetaConsent(true)
  onReassignment(trip, item, 2)?.()
  expect(send).toHaveBeenCalledTimes(2)
})

afterEach(() => {
  setBetaConsent(false)
  configureBeta('')
  vi.unstubAllGlobals()
})

it('초기화 중 철회하면 뒤늦게 읽은 동의 기록을 복원하지 않는다', async () => {
  vi.stubGlobal('fetch', vi.fn<typeof fetch>().mockResolvedValue(new Response('phc_fixture')))
  const pending = initBeta()
  setBetaConsent(false)
  sessionStorage.setItem('beta-session', 'phc_fixture:' + crypto.randomUUID())
  await pending
  expect(betaConsent.value).toBe(false)
})

it('거부와 철회 뒤에는 보내지 않고 동의한 행동만 한 번 보내며 원문과 주소를 버린다', () => {
  const send = vi.fn<typeof fetch>().mockResolvedValue(new Response())
  vi.stubGlobal('fetch', send)
  configureBeta('phc_fixture')
  const event = {
    name: 'feedback_saved' as const,
    text: '비공개 짐',
    url: '/invites/token',
    amount: 345,
  }
  trackBeta(event)
  setBetaConsent(false)
  trackBeta(event)
  expect(send).not.toHaveBeenCalled()
  setBetaConsent(true)
  trackBeta(event, 'private-key')
  trackBeta(event, 'private-key')
  // @ts-expect-error 실행 중에도 검사한다
  trackBeta({ name: '/invites/token' })
  expect(send).toHaveBeenCalledTimes(1)
  const options = send.mock.calls[0]![1]!
  expect(options).toMatchObject({ credentials: 'omit', referrerPolicy: 'no-referrer' })
  expect(JSON.parse(String(options.body))).toEqual({
    api_key: 'phc_fixture',
    event: 'feedback_saved',
    properties: { distinct_id: expect.any(String), $ip: null, $process_person_profile: false },
  })
  expect(options.body).not.toContain('private-key')
  setBetaConsent(false)
  expect(options.signal?.aborted).toBe(true)
  trackBeta(event)
  expect(send).toHaveBeenCalledTimes(1)
})

it('같은 작업을 재전송하면 단계별 한 번만 세고 사진 체크 수와 작성 시간만 허용한다', () => {
  const send = vi.fn<typeof fetch>().mockResolvedValue(new Response())
  vi.stubGlobal('fetch', send)
  configureBeta('phc_fixture')
  setBetaConsent(true)
  for (let i = 0; i < 2; i++) {
    trackPacking({ name: 'distribution_ready' }, 'private')
    trackPacking({ name: 'distribution_preview' }, 'private')
    trackPacking({ name: 'distribution_applied' }, 'private')
    trackPacking({ name: 'reassigned' }, 'private')
    trackPacking({ name: 'photo_applied', checkedCount: 3 }, 'private')
    trackPacking({ name: 'item_added', durationSeconds: 45 }, 'private')
  }
  trackPacking({ name: 'photo_applied', checkedCount: -1 }, 'bad')
  expect(send).toHaveBeenCalledTimes(6)
  const payloads = send.mock.calls.map(([, init]) => JSON.parse(String(init?.body)))
  expect(payloads[4].properties).toMatchObject({ checkedCount: 3 })
  expect(payloads[5].properties).toMatchObject({ durationSeconds: 45 })
  expect(JSON.stringify(payloads)).not.toContain('private')
})
