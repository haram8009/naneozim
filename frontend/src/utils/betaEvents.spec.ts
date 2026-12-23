import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import {
  betaConsent,
  configureBeta,
  initBeta,
  recordApplication,
  rememberRoom,
  onReassignment,
  setBetaConsent,
  trackBeta,
  trackPacking,
} from './betaEvents'
import { APP_VERSION } from './feedback'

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
  configureBeta('phc_fixture')
  setBetaConsent(true)
  const saved = sessionStorage.getItem('beta-session')!
  const pending = initBeta()
  setBetaConsent(false)
  sessionStorage.setItem('beta-session', saved)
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
    properties: {
      distinct_id: expect.any(String),
      version: APP_VERSION,
      $ip: null,
      $process_person_profile: false,
    },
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
  const tripId = 'private-room'
  for (let i = 0; i < 2; i++) {
    trackPacking({ name: 'distribution_ready', tripId }, 'private')
    trackPacking({ name: 'distribution_preview', tripId }, 'private')
    trackPacking({ name: 'distribution_applied', tripId }, 'private')
    trackPacking({ name: 'reassigned', tripId }, 'private')
    trackPacking({ name: 'photo_applied', tripId, checkedCount: 3 }, 'private')
    trackPacking({ name: 'item_added', tripId, durationSeconds: 45 }, 'private')
  }
  trackPacking({ name: 'photo_applied', tripId, checkedCount: -1 }, 'bad')
  expect(send).toHaveBeenCalledTimes(6)
  const payloads = send.mock.calls.map(([, init]) => JSON.parse(String(init?.body)))
  expect(payloads[4].properties).toMatchObject({ checkedCount: 3 })
  expect(payloads[5].properties).toMatchObject({ durationSeconds: 45 })
  expect(JSON.stringify(payloads)).not.toContain('private')
})

describe('방 분류', () => {
  const send = vi.fn<typeof fetch>()
  const cohorts = () =>
    send.mock.calls.map(([, init]) => JSON.parse(String(init?.body)).properties.betaCohort)
  beforeEach(() => {
    send.mockReset()
    send.mockResolvedValue(new Response())
    vi.stubGlobal('fetch', send)
    configureBeta('phc_fixture')
    setBetaConsent(true)
  })

  it('방을 오가도 이벤트마다 그 방의 분류를 보내고 미분류 방과 방 밖에는 넣지 않는다', () => {
    rememberRoom('real', 'REAL')
    rememberRoom('demo', 'DEMO')
    rememberRoom('old', null)
    for (const tripId of ['real', 'demo', 'old', 'real'])
      trackBeta({ name: 'item_checked', tripId })
    trackBeta({ name: 'feedback_saved' })
    expect(cohorts()).toEqual(['REAL', 'DEMO', undefined, 'REAL', undefined])
    const bodies = send.mock.calls.map(([, init]) => JSON.parse(String(init?.body)))
    expect(bodies.map((b) => b.properties.version)).toEqual(Array(5).fill(APP_VERSION))
    expect(Object.keys(bodies[2].properties)).not.toContain('betaCohort')
    expect(JSON.stringify(bodies)).not.toMatch(/tripId|"real"|"demo"|"old"/)
  })

  it('분류를 받기 전이거나 옛 서버가 주지 않았거나 모르는 값이면 넣지 않는다', () => {
    trackBeta({ name: 'item_checked', tripId: 'waiting' })
    rememberRoom('waiting', undefined)
    trackBeta({ name: 'item_checked', tripId: 'waiting' })
    rememberRoom('waiting', 'OTHER' as 'REAL')
    trackBeta({ name: 'item_checked', tripId: 'waiting' })
    rememberRoom('waiting', 'DEMO')
    trackBeta({ name: 'item_checked', tripId: 'waiting' })
    expect(cohorts()).toEqual([undefined, undefined, undefined, 'DEMO'])
  })
})

describe('여러 탭', () => {
  type Tab = typeof import('./betaEvents') & { store: Storage }
  let count = 0
  const send = vi.fn<typeof fetch>()
  /** 탭마다 모듈과 sessionStorage를 따로 두고 localStorage만 함께 쓴다. */
  async function openTab(from?: Tab): Promise<Tab> {
    const values = new Map<string, string>(from ? Object.entries({ ...from.store }) : [])
    const store = new Proxy({} as Storage, {
      get: (_, key) =>
        ({
          getItem: (k: string) => values.get(k) ?? null,
          setItem: (k: string, v: string) => void values.set(k, v),
          removeItem: (k: string) => void values.delete(k),
        })[String(key)] ?? values.get(String(key)),
      ownKeys: () => [...values.keys()],
      getOwnPropertyDescriptor: () => ({ enumerable: true, configurable: true }),
    })
    const path = '/src/utils/betaEvents.ts?tab=' + ++count
    const tab = { ...((await import(/* @vite-ignore */ path)) as Tab), store }
    use(tab)
    if (from) await tab.initBeta()
    else tab.configureBeta('phc_fixture')
    return tab
  }
  /** 이 탭의 sessionStorage로 바꾼다. */
  const use = (tab: Tab) => vi.stubGlobal('sessionStorage', tab.store)
  async function agree() {
    const tab = await openTab()
    tab.setBetaConsent(true)
    return tab
  }
  const sentBy = (tab: Tab) => {
    use(tab)
    const before = send.mock.calls.length
    tab.trackBeta({ name: 'login_start' })
    return send.mock.calls.length - before
  }
  const mute = () => vi.stubGlobal('BroadcastChannel', undefined)

  beforeEach(() => {
    send.mockReset()
    send.mockImplementation(async () => new Response('phc_fixture'))
    vi.stubGlobal('fetch', send)
  })
  afterEach(() => {
    vi.restoreAllMocks()
    vi.unstubAllGlobals()
    localStorage.clear()
  })

  it('한 탭에서 로그아웃하면 다른 탭도 동의와 가명을 지우고 보내던 요청을 취소한다', async () => {
    const other = await agree()
    expect(sentBy(other)).toBe(1)
    const { signal } = send.mock.calls[0]![1]!
    const mine = await agree()
    mine.stopBetaEverywhere()
    use(other)
    await vi.waitFor(() => expect(other.betaConsent.value).toBe(false))
    expect(signal!.aborted).toBe(true)
    expect({ ...other.store }).toEqual({})
    expect([sentBy(other), sentBy(mine)]).toEqual([0, 0])
  })

  it('알림을 받지 못한 탭도 로그아웃 바로 뒤부터 보내지 않는다', async () => {
    mute()
    const other = await agree()
    const mine = await agree()
    mine.stopBetaEverywhere()
    expect(sentBy(other)).toBe(0)
    expect(other.betaConsent.value).toBe(false)
  })

  it('멈춰 있던 탭으로 돌아오면 스위치도 꺼진다', async () => {
    mute()
    const other = await agree()
    const mine = await agree()
    mine.stopBetaEverywhere()
    use(other)
    expect(other.betaConsent.value).toBe(true)
    document.dispatchEvent(new Event('visibilitychange'))
    expect(other.betaConsent.value).toBe(false)
  })

  it('닫았다가 복원한 탭은 로그아웃하지 않았을 때만 동의를 잇는다', async () => {
    const closed = await agree()
    const restored = await openTab(closed)
    expect(restored.betaConsent.value).toBe(true)
    expect(sentBy(restored)).toBe(1)
    const mine = await agree()
    mine.stopBetaEverywhere()
    // 다시 로그인해 다른 탭이 새로 동의해도 지난 동의는 살아나지 않는다.
    await agree()
    const late = await openTab(closed)
    expect(late.betaConsent.value).toBe(false)
    expect({ ...late.store }).toEqual({})
    expect(sentBy(late)).toBe(0)
  })

  it('다시 로그인해 새로 동의한 탭은 보내고 동의하지 않은 탭은 보내지 않는다', async () => {
    const other = await agree()
    const mine = await agree()
    mine.stopBetaEverywhere()
    use(mine)
    mine.setBetaConsent(true)
    // 앞선 로그아웃 알림이 늦게 와도 새 동의를 끄지 않는다.
    await new Promise((resolve) => setTimeout(resolve, 20))
    expect([sentBy(mine), sentBy(other)]).toEqual([1, 0])
  })

  it('스위치를 끄면 그 탭만 멈춘다', async () => {
    const other = await agree()
    const mine = await agree()
    mine.setBetaConsent(false)
    await new Promise((resolve) => setTimeout(resolve, 20))
    expect([sentBy(other), sentBy(mine)]).toEqual([1, 0])
  })

  it('탭끼리 나누는 값에 가명이 없고 로그아웃하면 남기지 않는다', async () => {
    const post = vi.spyOn(BroadcastChannel.prototype, 'postMessage')
    const mine = await agree()
    sentBy(mine)
    const { distinct_id } = JSON.parse(String(send.mock.calls[0]![1]!.body)).properties
    const shared = JSON.stringify({ ...localStorage })
    expect(shared).toMatch(/[a-f0-9-]{36}/)
    expect(shared).not.toContain(distinct_id)
    mine.stopBetaEverywhere()
    expect(post.mock.calls).toEqual([['stop']])
    expect(localStorage).toHaveLength(0)
  })

  it('저장소가 막히면 지금 화면에서만 허용하고 열린 탭에는 로그아웃을 알린다', async () => {
    const blocked = () => {
      throw new DOMException('막힘', 'SecurityError')
    }
    for (const name of ['getItem', 'setItem', 'removeItem'] as const)
      vi.spyOn(Storage.prototype, name).mockImplementation(blocked)
    const other = await agree()
    const mine = await agree()
    expect(sentBy(other)).toBe(1)
    expect(() => mine.stopBetaEverywhere()).not.toThrow()
    await vi.waitFor(() => expect(other.betaConsent.value).toBe(false))
    expect(sentBy(other)).toBe(0)
    // 로그아웃을 확인할 방법이 없으므로 복원한 탭은 잇지 않는다.
    const closed = await agree()
    expect((await openTab(closed)).betaConsent.value).toBe(false)
  })

  it('저장소와 알림이 모두 막혀도 로그아웃은 오류 없이 끝나고 이 탭은 멈춘다', async () => {
    const mine = await agree()
    vi.spyOn(Storage.prototype, 'removeItem').mockImplementation(() => {
      throw new DOMException('막힘', 'SecurityError')
    })
    mute()
    expect(() => mine.stopBetaEverywhere()).not.toThrow()
    expect(sentBy(mine)).toBe(0)
  })
})
