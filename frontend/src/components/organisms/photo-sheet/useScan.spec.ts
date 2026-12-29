import { createPinia, setActivePinia } from 'pinia'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { effectScope, ref, type EffectScope } from 'vue'
import { http, HttpResponse } from 'msw'
import type { components } from '@/api/schema'
import { mockMyItems } from '@/mocks/handlers'
import { server } from '@/mocks/server'
import { configureBeta, setBetaConsent } from '@/utils/betaEvents'
import { draft, reviewRows, targetKey } from './photo'
import { useScan } from './useScan'

type Outcome = components['schemas']['ScanConfirmResponse']['rows'][number]['result']

vi.mock('@/composables/useTripErrorHandler', () => ({ useTripErrorHandler: () => () => {} }))

const items = [1, 2, 3].map((id) => ({
  ...mockMyItems().items[0]!.item,
  id,
  name: `비밀짐${id}`,
  checked: false,
}))
let sent: { event: string; properties: object }[]
let scope: EffectScope

beforeEach(() => {
  setActivePinia(createPinia())
  sent = []
  server.use(
    http.post('https://us.i.posthog.com/i/v0/e/', async ({ request }) => {
      sent.push((await request.json()) as (typeof sent)[number])
      return HttpResponse.json({})
    }),
  )
  configureBeta('phc_fixture')
  setBetaConsent(true)
})
afterEach(() => {
  scope.stop()
  setBetaConsent(false)
  configureBeta('')
})

/** 짐 세 개를 체크하도록 검토를 마친 상태다. 적용할 때마다 다음 결과로 답하고, 없으면 연결이 끊긴다. */
function start(...answers: Outcome[][]) {
  server.use(
    http.post('*/api/trips/:tripId/items/scan-confirm', async ({ request }) => {
      const { rows } = (await request.json()) as components['schemas']['ScanConfirmRequest']
      const results = answers.shift()
      if (!results) return HttpResponse.error()
      return HttpResponse.json({
        rows: rows.map(({ clientRowId }, i) => ({
          clientRowId,
          result: results[i]!,
          itemId: null,
          findings: [],
        })),
        confirmed: false,
        confirmationCleared: false,
      } satisfies components['schemas']['ScanConfirmResponse'])
    }),
  )
  const rows = items.map((item) => ({
    ...draft({ name: item.name, quantity: item.quantity, uncertain: false, candidates: [] }),
    targets: [targetKey(item)],
  }))
  scope = effectScope()
  return scope.run(() =>
    useScan(
      () => 'tokyoTrip_42',
      () => reviewRows(rows, items),
      new AbortController().signal,
      () => {},
    ),
  )!
}
const photoCounts = () =>
  sent
    .filter(({ event }) => event === 'photo_applied')
    .map(({ properties }) => (properties as { checkedCount: number }).checkedCount)

it('사진을 적용하면 새로 체크한 짐 수만 한 번 보내고 이미 체크한 짐과 보류는 세지 않는다', async () => {
  const scan = start(['CHECKED', 'ALREADY_CHECKED', 'HELD'])
  scan.begin('analysis-secret')
  await vi.waitFor(() => expect(photoCounts()).toEqual([1]))
  scope.stop()
  await new Promise((resolve) => setTimeout(resolve, 20))
  expect(photoCounts()).toEqual([1])
  expect(JSON.stringify(sent)).not.toMatch(/analysis-secret|비밀짐|tokyoTrip_42/)
})

it('실패한 짐을 다시 적용하면 처음 결과와 합쳐 한 번 보낸다', async () => {
  const scan = start(['CHECKED', 'FAILED', 'FAILED'], ['CHECKED', 'HELD'])
  scan.begin('a')
  await vi.waitFor(() => expect(scan.phase.value).toBe('result'))
  expect(photoCounts()).toEqual([])
  await scan.submit()
  await vi.waitFor(() => expect(photoCounts()).toEqual([2]))
})

it('실패한 짐을 남기고 시트를 닫으면 그때까지 체크한 수를 보낸다', async () => {
  const scan = start(['CHECKED', 'CHECKED', 'FAILED'])
  scan.begin('a')
  await vi.waitFor(() => expect(scan.phase.value).toBe('result'))
  scope.stop()
  await vi.waitFor(() => expect(photoCounts()).toEqual([2]))
})

it('신규 등록하거나 등록이 제한된 짐은 세지 않는다', async () => {
  start(['CREATED', 'CHECKED', 'REJECTED']).begin('a')
  await vi.waitFor(() => expect(photoCounts()).toEqual([1]))
})

it('다시 적용한 결과만 받지 못하고 닫으면 그전까지 받은 수를 보낸다', async () => {
  const scan = start(['CHECKED', 'FAILED', 'FAILED'])
  scan.begin('a')
  await vi.waitFor(() => expect(scan.phase.value).toBe('result'))
  await scan.submit()
  expect(scan.phase.value).not.toBe('result')
  scope.stop()
  await vi.waitFor(() => expect(photoCounts()).toEqual([1]))
})

it('실패한 짐을 남기고 다른 사진을 적용하면 사진마다 따로 보낸다', async () => {
  const scan = start(['CHECKED', 'CHECKED', 'FAILED'], ['HELD', 'HELD', 'HELD'])
  scan.begin('a')
  await vi.waitFor(() => expect(scan.phase.value).toBe('result'))
  scan.phase.value = 'review'
  scan.begin('b')
  await vi.waitFor(() => expect(photoCounts()).toEqual([2, 0]))
})

it('적용 결과를 받지 못하면 보내지 않는다', async () => {
  const scan = start()
  scan.begin('a')
  await vi.waitFor(() => expect(['retry', 'expired']).toContain(scan.phase.value))
  scope.stop()
  await new Promise((resolve) => setTimeout(resolve, 20))
  expect(photoCounts()).toEqual([])
})

it('NT68 새 짐은 서버가 정한 위치로 시작하고, 위험 품목은 미정으로 둔다', async () => {
  const rows = ['지갑', '보조배터리', '카메라'].map((name) => ({
    ...draft({ name, quantity: 1, uncertain: false, candidates: [] }),
    targets: ['new' as const],
  }))
  scope = effectScope()
  const scan = scope.run(() =>
    useScan(
      () => 'tokyoTrip_42',
      () => reviewRows(rows, []),
      new AbortController().signal,
      () => {},
    ),
  )!
  scan.begin('a')
  expect(scan.preparing.value).toBe(true)
  await vi.waitFor(() => expect(scan.phase.value).toBe('locations'))
  expect(scan.preparing.value).toBe(false)
  expect(scan.additions.value.map(({ input }) => input.location)).toEqual([
    'ON_BODY',
    null,
    'CHECKED',
  ])
  const sent = vi.fn<(rows: unknown) => void>()
  server.use(
    http.post('*/api/trips/:tripId/items/scan-confirm', async ({ request }) => {
      sent(((await request.json()) as components['schemas']['ScanConfirmRequest']).rows)
      return HttpResponse.error()
    }),
  )
  await scan.submit()
  expect(sent).toHaveBeenCalledWith([
    expect.objectContaining({ name: '지갑', location: 'ON_BODY' }),
    expect.objectContaining({ name: '보조배터리', location: null }),
    expect.objectContaining({ name: '카메라', location: 'CHECKED' }),
  ])
})

it('위치를 받지 못하면 검토에 머무르고 다시 누를 수 있다', async () => {
  server.use(http.post('*/api/trips/:tripId/item-validations', () => HttpResponse.error()))
  const rows = [
    {
      ...draft({ name: '지갑', quantity: 1, uncertain: false, candidates: [] }),
      targets: ['new' as const],
    },
  ]
  scope = effectScope()
  const scan = scope.run(() =>
    useScan(
      () => 'tokyoTrip_42',
      () => reviewRows(rows, []),
      new AbortController().signal,
      () => {},
    ),
  )!
  scan.begin('a')
  await vi.waitFor(() => expect(scan.preparing.value).toBe(false))
  expect(scan.phase.value).toBe('review')
})

/** 이름마다 새 짐인 검토. `names`를 바꾸면 검토에서 고친 것과 같다. */
function review(...initial: string[]) {
  const entry = (name: string) => ({
    ...draft({ name, quantity: 1, uncertain: false, candidates: [] }),
    targets: ['new'],
  })
  const rows = ref(initial.map(entry))
  scope = effectScope()
  const scan = scope.run(() =>
    useScan(
      () => 'tokyoTrip_42',
      () => reviewRows(rows.value, []),
      new AbortController().signal,
      () => {},
    ),
  )!
  return { rows, entry, scan }
}

it('검토로 돌아갔다가 다시 적용해도 직접 고른 위치를 둔다', async () => {
  const { rows, scan } = review('지갑')
  scan.begin('a')
  await vi.waitFor(() => expect(scan.phase.value).toBe('locations'))
  scan.additions.value[0]!.input.location = 'CABIN'
  scan.phase.value = 'review'
  // 내 짐을 새로 고치면 검토가 다시 계산된다.
  rows.value = [...rows.value]
  scan.begin('a')
  await vi.waitFor(() => expect(scan.phase.value).toBe('locations'))
  expect(scan.additions.value[0]!.input.location).toBe('CABIN')
  // 이름을 바꾸면 다른 짐이라 새 기본 위치로 시작한다.
  scan.phase.value = 'review'
  rows.value = [{ ...rows.value[0]!, name: '카메라' }]
  scan.begin('a')
  await vi.waitFor(() => expect(scan.phase.value).toBe('locations'))
  expect(scan.additions.value[0]!.input.location).toBe('CHECKED')
})

it('위치를 묻는 동안 검토가 다시 계산되면 바뀐 대로 연다', async () => {
  const { rows, entry, scan } = review('카메라', '우산')
  scan.begin('a')
  rows.value = [entry('지갑')]
  await vi.waitFor(() => expect(scan.phase.value).toBe('locations'))
  expect(scan.additions.value.map(({ name, input }) => [name, input.location])).toEqual([
    ['지갑', 'ON_BODY'],
  ])
})
