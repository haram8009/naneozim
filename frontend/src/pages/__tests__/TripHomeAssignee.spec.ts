import { afterEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import { http, HttpResponse } from 'msw'
import type { components } from '@/api/schema'
import { deferred } from '@/__tests__/deferred'
import App from '@/App.vue'
import { createAppRouter } from '@/router'
import { mockTripHome } from '@/mocks/handlers'
import { server } from '@/mocks/server'

type AssignItemRequest = components['schemas']['AssignItemRequest']

let wrapper: VueWrapper | undefined
let router: ReturnType<typeof createAppRouter>
afterEach(() => {
  wrapper?.unmount()
  vi.useRealTimers()
})

async function open() {
  router = createAppRouter(createMemoryHistory())
  wrapper = mount(App, { global: { plugins: [createPinia(), router] }, attachTo: document.body })
  await router.push('/trips/tokyoTrip_42')
  await router.isReady()
  await flushPromises()
  return wrapper
}

/** 담당자 정하기 요청을 모은다. */
function recordAssign() {
  const sent: { itemId: string; body: AssignItemRequest }[] = []
  server.use(
    http.post<{ itemId: string }, AssignItemRequest>(
      '*/api/trips/:tripId/items/:itemId/assignee',
      async ({ params, request }) => {
        const body = await request.json()
        sent.push({ itemId: params.itemId, body })
        const item = mockTripHome('tokyoTrip_42').sharedItems.find(
          ({ id }) => id === Number(params.itemId),
        )!
        return HttpResponse.json({ ...item, assigneeMemberId: body.assigneeMemberId, version: 1 })
      },
    ),
  )
  return sent
}

/** 처음에는 기본 홈을, 다시 부르면 멀티탭을 member(기본 민지)가 가져가는 홈을 준다. */
function homeAfterReload(memberId = 3) {
  const after = mockTripHome('tokyoTrip_42')
  after.sharedItems[0]!.assigneeMemberId = memberId
  let loads = 0
  server.use(
    http.get('*/api/trips/:tripId', () =>
      HttpResponse.json(loads++ ? after : mockTripHome('tokyoTrip_42')),
    ),
  )
}

function opener(w: VueWrapper, label: string) {
  const found = w.findAll('button').find((b) => b.attributes('aria-label')?.startsWith(label))
  if (!found) throw new Error(`'${label}' 버튼이 없어요`)
  return found
}

function dialog(w: VueWrapper) {
  return w.get('[role="dialog"]')
}

function radio(w: VueWrapper, label: string) {
  const found = dialog(w)
    .findAll('label')
    .find((l) => l.text().includes(label))
  if (!found) throw new Error(`'${label}' 줄이 없어요`)
  return found.get('input[type="radio"]')
}

function dialogButton(w: VueWrapper, text: string) {
  const found = dialog(w)
    .findAll('button')
    .find((b) => b.text() === text)
  if (!found) throw new Error(`'${text}' 버튼이 없어요`)
  return found
}

/** 줄의 담당자 버튼으로 시트를 열고, 한 사람을 골라 확인을 누른다. */
async function pick(w: VueWrapper, openerLabel: string, label: string) {
  await opener(w, openerLabel).trigger('click')
  await radio(w, label).setValue(true)
  await dialogButton(w, '확인').trigger('click')
}

describe('여행방 홈 · 담당자 선택 시트', () => {
  it('점선 +는 아직 미정, 담당자는 지금 가져가는 사람을 골라 둔 시트를 연다', async () => {
    const w = await open()
    await opener(w, '멀티탭 가져갈 사람 정하기').trigger('click')
    expect(dialog(w).text()).toContain('멀티탭, 누가 가져갈까요? 기내')
    expect((radio(w, '아직 미정').element as HTMLInputElement).checked).toBe(true)
    expect(dialog(w).text()).toContain('시온 (나)가져갈 공용 짐 2개')
    await dialogButton(w, '닫기').trigger('click')
    await opener(w, '헤어드라이어 가져갈 사람 바꾸기').trigger('click')
    expect((radio(w, '하람').element as HTMLInputElement).checked).toBe(true)
    expect(dialog(w).text()).toContain('지금 가져가는 사람 · 공용 짐 1개')
  })

  it('시트가 열려 있는 동안 아래 탭도 막고, 닫으면 푼다', async () => {
    const w = await open()
    const tabBar = () => w.get('nav[aria-label="여행방 메뉴"]')
    expect(tabBar().attributes('inert')).toBeUndefined()
    await opener(w, '멀티탭 가져갈 사람 정하기').trigger('click')
    expect(tabBar().attributes('inert')).toBeDefined()
    await dialogButton(w, '닫기').trigger('click')
    expect(tabBar().attributes('inert')).toBeUndefined()
  })

  it('NT30 다른 멤버를 고르고 확인하면 그 멤버로 정한다', async () => {
    const sent = recordAssign()
    const w = await open()
    await pick(w, '헤어드라이어 가져갈 사람 바꾸기', '민지')
    await flushPromises()
    expect(sent).toEqual([{ itemId: '4', body: { assigneeMemberId: 3, version: 0 } }])
    expect(w.find('[role="dialog"]').exists()).toBe(false)
  })

  it('NT31 챙긴 짐의 담당자를 바꾸면 새 담당자에게 아직 안 챙긴 짐으로 간다', async () => {
    recordAssign()
    const after = mockTripHome('tokyoTrip_42')
    Object.assign(after.sharedItems[5]!, { assigneeMemberId: 3, checked: false })
    let loads = 0
    server.use(
      http.get('*/api/trips/:tripId', () =>
        HttpResponse.json(loads++ ? after : mockTripHome('tokyoTrip_42')),
      ),
    )
    const w = await open()
    await w
      .findAll('button')
      .find((b) => b.text().includes('챙긴 짐'))!
      .trigger('click')
    await pick(w, '포켓 와이파이 가져갈 사람 바꾸기', '민지')
    await flushPromises()
    const row = w.findAll('li').find((li) => li.text().includes('포켓 와이파이'))!
    expect(row.text()).toContain('민지')
    expect(row.text()).toContain('아직 안 챙김')
  })

  it('담당자를 정한 뒤 홈을 다시 조회해도 방문은 처음 열 때만 기록한다', async () => {
    recordAssign()
    homeAfterReload()
    let visits = 0
    server.use(
      http.post('*/api/trips/tokyoTrip_42/visits', () => {
        visits += 1
        return new HttpResponse(null, { status: 204 })
      }),
    )
    const w = await open()
    await pick(w, '멀티탭 가져갈 사람 정하기', '민지')
    await flushPromises()

    expect(opener(w, '멀티탭 가져갈 사람 바꾸기').attributes('aria-label')).toContain('민지')
    expect(visits).toBe(1)
  })

  it('NT30 아직 미정을 고르고 확인하면 한 번 묻고, 담당 비우기를 누르면 비운다', async () => {
    const sent = recordAssign()
    const w = await open()
    await pick(w, '헤어드라이어 가져갈 사람 바꾸기', '아직 미정')
    expect(sent).toEqual([])
    expect(dialog(w).text()).toContain('헤어드라이어 담당을 비울까요?')
    expect(dialog(w).text()).toContain('하람 님 짐에서 빠지고 가져갈 사람이 없는 짐이 돼요.')
    await dialogButton(w, '담당 비우기').trigger('click')
    await flushPromises()
    expect(sent).toEqual([{ itemId: '4', body: { assigneeMemberId: null, version: 0 } }])
    expect(w.find('[role="dialog"]').exists()).toBe(false)
  })

  it('내 짐을 비울 때는 내 짐이라고 묻고, 취소하면 보내지 않고 닫는다', async () => {
    const sent = recordAssign()
    const w = await open()
    await pick(w, '110V 어댑터 가져갈 사람 바꾸기', '아직 미정')
    expect(dialog(w).text()).toContain('내 짐에서 빠지고 가져갈 사람이 없는 짐이 돼요.')
    await dialogButton(w, '취소').trigger('click')
    await flushPromises()
    expect(sent).toEqual([])
    expect(w.find('[role="dialog"]').exists()).toBe(false)
  })

  it('고른 사람이 그대로면 보내지 않고 닫는다', async () => {
    const sent = recordAssign()
    const w = await open()
    await opener(w, '헤어드라이어 가져갈 사람 바꾸기').trigger('click')
    await dialogButton(w, '확인').trigger('click')
    await flushPromises()
    expect(sent).toEqual([])
    expect(w.find('[role="dialog"]').exists()).toBe(false)
  })

  it('닫기를 누르면 보내지 않고 닫고, 연 버튼으로 포커스를 돌려준다', async () => {
    const sent = recordAssign()
    const w = await open()
    const button = opener(w, '멀티탭 가져갈 사람 정하기')
    await button.trigger('click')
    await dialogButton(w, '닫기').trigger('click')
    await flushPromises()
    expect(sent).toEqual([])
    expect(w.find('[role="dialog"]').exists()).toBe(false)
    expect(document.activeElement).toBe(button.element)
  })

  it('담당자를 정해 줄이 다시 그려져도 그 짐의 담당자 버튼으로 포커스를 돌려준다', async () => {
    homeAfterReload(1)
    const w = await open()
    await pick(w, '멀티탭 가져갈 사람 정하기', '시온')
    await flushPromises()
    expect(document.activeElement).toBe(opener(w, '멀티탭 가져갈 사람 바꾸기').element)
  })

  it.each([
    [
      'NT33 먼저 정해졌으면(409)',
      409,
      'SHARED_ITEM_ASSIGNEE_CONFLICT',
      '담당자가 민지로 먼저 정해졌어요.',
      '지금 민지',
    ],
    [
      '짐이 먼저 바뀌었으면(409)',
      409,
      'ITEM_VERSION_CONFLICT',
      '다른 멤버가 먼저 바꿨어요.',
      '지금 민지',
    ],
    ['짐이 지워졌으면(404)', 404, 'ITEM_NOT_FOUND', '짐을 찾을 수 없어요.', '지금 민지'],
    ['서버 오류면(500)', 500, 'INTERNAL_ERROR', '잠시 후 다시 시도해 주세요.', '아직 미정'],
  ] as const)(
    '%s 서버 문구를 토스트로 띄우고 시트를 닫은 뒤 최신 홈을 보인다',
    async (_, status, code, message, row) => {
      const latest = {
        ...mockTripHome('tokyoTrip_42').sharedItems[0]!,
        assigneeMemberId: 3,
        version: 1,
      }
      server.use(
        http.post('*/api/trips/:tripId/items/:itemId/assignee', () =>
          HttpResponse.json({ code, message, ...(status === 409 && { latest }) }, { status }),
        ),
      )
      homeAfterReload()
      const w = await open()
      await pick(w, '멀티탭 가져갈 사람 정하기', '시온')
      await flushPromises()
      expect(w.text()).toContain(message)
      expect(w.find('[role="dialog"]').exists()).toBe(false)
      expect(w.find(`button[aria-label^="멀티탭"][aria-label$="${row}"]`).exists()).toBe(true)
    },
  )
})

describe('담당자 시트를 연 채 다른 방의 홈으로 바로 옮기면', () => {
  const PICK = '멀티탭 가져갈 사람 정하기'
  const hasDialog = (w: VueWrapper) => w.find('[role="dialog"]').exists()
  async function goOsaka() {
    await router.push('/trips/osakaTrip_42')
    await flushPromises()
  }
  /** 헤어드라이어의 담당을 비울지 묻는 확인 시트까지 연다. */
  const openClear = (w: VueWrapper) => pick(w, '헤어드라이어 가져갈 사람 바꾸기', '아직 미정')

  it('고르는 시트를 닫고 화면 제목으로 포커스를 옮긴다', async () => {
    const w = await open()
    await opener(w, PICK).trigger('click')
    await goOsaka()
    expect(hasDialog(w)).toBe(false)
    expect(w.get('nav[aria-label="여행방 메뉴"]').attributes('inert')).toBeUndefined()
    expect(document.activeElement).toBe(w.get('h1').element)
  })

  it('담당을 비울지 묻는 시트도 닫는다', async () => {
    const w = await open()
    await openClear(w)
    expect(dialog(w).text()).toContain('헤어드라이어 담당을 비울까요?')
    await goOsaka()
    expect(hasDialog(w)).toBe(false)
  })

  it.each([
    ['성공', () => HttpResponse.json(mockTripHome('tokyoTrip_42').sharedItems[0]!)],
    [
      '충돌',
      () =>
        HttpResponse.json(
          { code: 'SHARED_ITEM_ASSIGNEE_CONFLICT', message: '이미 정해졌어요.' },
          { status: 409 },
        ),
    ],
    [
      '서버 오류',
      () =>
        HttpResponse.json({ code: 'INTERNAL_ERROR', message: '잠시 뒤 다시.' }, { status: 500 }),
    ],
    [
      '앞 방에서 빠짐',
      () =>
        HttpResponse.json(
          { code: 'TRIP_NOT_FOUND', message: '여행방을 찾을 수 없어요.' },
          { status: 404 },
        ),
    ],
  ])(
    '앞 방의 늦은 응답(%s)이 새 방의 시트를 닫거나 잠금을 풀거나 화면을 옮기지 않는다',
    async (_, respond) => {
      const first = deferred()
      const urls: string[] = []
      server.use(
        http.post('*/api/trips/:tripId/items/:itemId/assignee', async ({ request }) => {
          urls.push(new URL(request.url).pathname)
          if (urls.length > 1) return new Promise<never>(() => {})
          await first.promise
          return respond()
        }),
      )
      const w = await open()
      await pick(w, PICK, '민지')
      await vi.waitFor(() => expect(urls).toHaveLength(1))
      await goOsaka()

      // 앞 방에서 보내는 중이어도 새 방에서는 바로 정할 수 있다.
      await pick(w, PICK, '민지')
      await vi.waitFor(() => expect(urls[1]).toBe('/api/trips/osakaTrip_42/items/1/assignee'))
      first.resolve()
      await new Promise((resolve) => setTimeout(resolve, 50))
      await flushPromises()
      expect(hasDialog(w)).toBe(true)
      expect(dialogButton(w, '확인').attributes('disabled')).toBeDefined()
      expect(router.currentRoute.value.path).toBe('/trips/osakaTrip_42')
    },
  )

  it('같은 방의 5초 새로고침에는 닫지 않는다', async () => {
    vi.useFakeTimers({ toFake: ['setInterval', 'clearInterval'] })
    let loads = 0
    server.use(
      http.get('*/api/trips/:tripId', () => {
        loads += 1
        return HttpResponse.json(mockTripHome('tokyoTrip_42'))
      }),
    )
    const w = await open()
    await opener(w, PICK).trigger('click')
    const before = loads
    vi.advanceTimersByTime(5000)
    await vi.waitFor(() => expect(loads).toBeGreaterThan(before))
    await flushPromises()
    expect(dialog(w).text()).toContain('멀티탭, 누가 가져갈까요?')
  })
})
