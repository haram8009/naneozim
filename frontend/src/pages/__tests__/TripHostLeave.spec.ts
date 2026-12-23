import { afterEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import { delay, http, HttpResponse } from 'msw'
import type { components } from '@/api/schema'
import App from '@/App.vue'
import { mockTripHome } from '@/mocks/handlers'
import { server } from '@/mocks/server'
import { deferred } from '@/__tests__/deferred'
import { createAppRouter } from '@/router'
import { goToLogin } from '@/router/goToLogin'

vi.mock('@/router/goToLogin', () => ({ goToLogin: vi.fn<(path: string) => void>() }))

type TripHome = components['schemas']['TripHomeResponse']
type ErrorCode = components['schemas']['ErrorCode']

let wrapper: VueWrapper | undefined
afterEach(() => {
  wrapper?.unmount()
  vi.mocked(goToLogin).mockClear()
  vi.useRealTimers()
})

let router: ReturnType<typeof createAppRouter>

async function open(path = '/trips/tokyoTrip_42/menu/info') {
  router = createAppRouter(createMemoryHistory())
  wrapper = mount(App, { global: { plugins: [createPinia(), router] }, attachTo: document.body })
  await router.push(path)
  await router.isReady()
  await flushPromises()
  return wrapper
}

/** 하람(2)이 보는 홈. 방장은 시온(1) 그대로다. */
function asMember() {
  const home: TripHome = mockTripHome('tokyoTrip_42')
  home.me = { memberId: 2, isHost: false }
  return home
}

/** 시온 혼자 남은 방. */
function alone() {
  const home: TripHome = mockTripHome('tokyoTrip_42')
  home.members = home.members.slice(0, 1)
  return home
}

function homes(...list: TripHome[]) {
  let calls = 0
  server.use(
    http.get('*/api/trips/:tripId', () => {
      const home = list[Math.min(calls, list.length - 1)]!
      calls += 1
      return HttpResponse.json(home)
    }),
  )
  return () => calls
}

function button(scope: VueWrapper | ReturnType<VueWrapper['get']>, text: string) {
  const found = scope.findAll('button').find((b) => b.text().trim() === text)
  if (!found) throw new Error(`'${text}' 버튼이 없다`)
  return found
}

function link(w: VueWrapper, text: string) {
  return w.findAll('a').find((a) => a.text().trim() === text)
}

function dialog(w: VueWrapper) {
  return w.get('[role="dialog"]')
}

async function choose(scope: ReturnType<VueWrapper['get']> | VueWrapper, label: string) {
  const option = scope.findAll('label').find((l) => l.text().includes(label))
  if (!option) throw new Error(`'${label}' 선택지가 없다`)
  await option.get('input').setValue(true)
}

function recordTransfer(status = 204, error?: { code: ErrorCode; message: string }) {
  const sent: unknown[] = []
  server.use(
    http.put('*/api/trips/:tripId/host', async ({ request }) => {
      sent.push(await request.json())
      if (error) return HttpResponse.json(error, { status })
      return new HttpResponse(null, { status: 204 })
    }),
  )
  return sent
}

function recordLeave(status = 204, error?: { code: ErrorCode; message: string }) {
  const sent: unknown[] = []
  server.use(
    http.post('*/api/trips/:tripId/me/leave', async ({ request }) => {
      sent.push(await request.json())
      if (error) return HttpResponse.json(error, { status })
      return new HttpResponse(null, { status: 204 })
    }),
  )
  return sent
}

describe('방 정보 · 넘기기와 나가기 줄', () => {
  it('방장에게는 방장 넘기기와 방 나가기 줄이 있다', async () => {
    const w = await open()
    expect(link(w, '방장 넘기기')).toBeTruthy()
    expect(button(w.get('main'), '방 나가기').exists()).toBe(true)
  })

  it('멤버에게는 방장 넘기기 없이 방 나가기만 있다', async () => {
    homes(asMember())
    const w = await open()
    expect(link(w, '방장 넘기기')).toBeUndefined()
    expect(button(w.get('main'), '방 나가기').exists()).toBe(true)
  })

  it('혼자 남은 방장에게는 넘길 사람이 없어 방장 넘기기가 없다', async () => {
    homes(alone())
    const w = await open()
    expect(link(w, '방장 넘기기')).toBeUndefined()
  })

  it('내 줄 시트에 방 나가기가 있고, 누르면 나가기 확인이 뜬다', async () => {
    homes(asMember())
    const w = await open()
    await w
      .get('main')
      .findAll('li button')
      .find((b) => b.text().includes('(나)'))!
      .trigger('click')
    await button(dialog(w), '방 나가기').trigger('click')
    expect(dialog(w).get('h2').text()).toBe('도쿄 여행방에서 나갈까요?')
  })
})

describe('방장 넘기기', () => {
  it('나 아닌 멤버를 고르기 전에는 넘길 수 없다', async () => {
    const w = await open('/trips/tokyoTrip_42/menu/members/host')
    expect(w.get('h1').text()).toBe('방장 넘기기')
    expect(w.text()).toContain(
      '넘기면 나는 일반 멤버가 돼요. 여행 정보 수정과 멤버 내보내기를 할 수 없어요.',
    )
    const labels = w
      .get('main')
      .findAll('label')
      .map((l) => l.text())
    expect(labels).toEqual(['하하람', '민민지', '준준호'])
    expect(button(w, '방장 넘기기').attributes('disabled')).toBeDefined()
  })

  it('NT85 고른 멤버에게 한 번 묻고 넘긴 뒤 토스트를 띄우고 홈으로 간다', async () => {
    const sent = recordTransfer()
    const w = await open('/trips/tokyoTrip_42/menu/members/host')
    await choose(w.get('main'), '하람')
    await button(w, '방장 넘기기').trigger('click')
    expect(dialog(w).get('h2').text()).toBe('하람 님에게 방장을 넘길까요?')
    expect(dialog(w).text()).toContain(
      '넘기면 시온 님은 일반 멤버가 돼요. 여행 정보 수정과 멤버 내보내기는 하람 님만 할 수 있어요.',
    )
    await button(dialog(w), '넘기기').trigger('click')
    await flushPromises()
    expect(sent).toEqual([{ memberId: 2 }])
    expect(w.text()).toContain('이제 하람 님이 방장이에요.')
    await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('trip-home'))
  })

  it('취소하면 보내지 않고 닫는다', async () => {
    const sent = recordTransfer()
    const w = await open('/trips/tokyoTrip_42/menu/members/host')
    await choose(w.get('main'), '민지')
    await button(w, '방장 넘기기').trigger('click')
    await button(dialog(w), '취소').trigger('click')
    expect(sent).toEqual([])
    expect(w.find('[role="dialog"]').exists()).toBe(false)
  })

  it.each([
    [403, 'FORBIDDEN', '방장만 할 수 있어요.'],
    [400, 'INVALID_INPUT', '나가지 않은 다른 멤버에게만 넘길 수 있어요.'],
  ] as const)(
    'NT85 이미 방장이 아니거나 고른 멤버가 나갔으면(%i) 서버 문구를 띄우고 방 정보로 간다',
    async (status, code, message) => {
      recordTransfer(status, { code, message })
      const w = await open('/trips/tokyoTrip_42/menu/members/host')
      await choose(w.get('main'), '하람')
      await button(w, '방장 넘기기').trigger('click')
      await button(dialog(w), '넘기기').trigger('click')
      await flushPromises()
      expect(w.text()).toContain(message)
      await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('trip-info'))
    },
  )

  it('NT82 넘기는 사이 방이 없어졌으면(404 TRIP_NOT_FOUND) 서버 문구를 띄우고 내 여행으로 간다', async () => {
    recordTransfer(404, { code: 'TRIP_NOT_FOUND', message: '여행방을 찾을 수 없어요.' })
    const w = await open('/trips/tokyoTrip_42/menu/members/host')
    await choose(w.get('main'), '하람')
    await button(w, '방장 넘기기').trigger('click')
    await button(dialog(w), '넘기기').trigger('click')
    await flushPromises()
    expect(w.text()).toContain('여행방을 찾을 수 없어요.')
    await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('trips'))
  })

  it('로그인이 풀렸으면(401) 이 화면 주소를 들고 로그인으로 보낸다', async () => {
    recordTransfer(401, { code: 'UNAUTHENTICATED', message: '다시 로그인해 주세요.' })
    const w = await open('/trips/tokyoTrip_42/menu/members/host')
    await choose(w.get('main'), '하람')
    await button(w, '방장 넘기기').trigger('click')
    await button(dialog(w), '넘기기').trigger('click')
    await flushPromises()
    expect(goToLogin).toHaveBeenCalledWith('/trips/tokyoTrip_42/menu/members/host')
  })

  it('넘길 멤버가 없으면 방 정보로 보낸다', async () => {
    homes(alone())
    await open('/trips/tokyoTrip_42/menu/members/host')
    await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('trip-info'))
  })

  it('후보 묶음의 이름은 짧은 제목이고 안내 문장은 설명으로 붙는다', async () => {
    const w = await open('/trips/tokyoTrip_42/menu/members/host')
    const group = w.get('[role="radiogroup"]')
    expect(document.getElementById(group.attributes('aria-labelledby')!)?.textContent?.trim()).toBe(
      '다음 방장',
    )
    expect(
      document.getElementById(group.attributes('aria-describedby')!)?.textContent?.trim(),
    ).toBe('넘기면 나는 일반 멤버가 돼요. 여행 정보 수정과 멤버 내보내기를 할 수 없어요.')
  })

  it('방장이 아닌 사람이 주소로 열면 방 정보로 보낸다', async () => {
    homes(asMember())
    await open('/trips/tokyoTrip_42/menu/members/host')
    await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('trip-info'))
  })
})

describe('방 나가기', () => {
  it('멤버는 맡은 공용 짐 수와 함께 묻고, 나가면 토스트를 띄우고 내 여행으로 간다', async () => {
    const sent = recordLeave()
    homes(asMember())
    const w = await open()
    await button(w.get('main'), '방 나가기').trigger('click')
    expect(dialog(w).get('h2').text()).toBe('도쿄 여행방에서 나갈까요?')
    expect(dialog(w).text()).toContain(
      '가져가기로 한 공용 짐 1개는 미정이 돼요. 지출과 정산 기록은 남아요. 초대 링크로 다시 들어오면 내 짐이 이어져요.',
    )
    await button(dialog(w), '나가기').trigger('click')
    await flushPromises()
    expect(sent).toEqual([{ nextHostMemberId: null }])
    expect(w.text()).toContain('도쿄 여행방에서 나왔어요.')
    await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('trips'))
  })

  it('맡은 공용 짐이 없으면 짐 문장을 뺀다', async () => {
    const home = asMember()
    home.sharedItems = home.sharedItems.filter((item) => item.assigneeMemberId !== 2)
    homes(home)
    const w = await open()
    await button(w.get('main'), '방 나가기').trigger('click')
    expect(dialog(w).text()).not.toContain('공용 짐')
  })

  it('NT83 방장은 다음 방장을 고르기 전에는 나갈 수 없고, 고른 멤버를 보낸다', async () => {
    const sent = recordLeave()
    const w = await open()
    await button(w.get('main'), '방 나가기').trigger('click')
    expect(dialog(w).get('h2').text()).toBe('누가 방장을 맡을까요?')
    expect(dialog(w).text()).toContain(
      '나가기 전에 다음 방장을 골라 주세요. 가져가기로 한 공용 짐 2개는 미정이 돼요.',
    )
    expect(dialog(w).text()).toContain('남은 멤버 중 한 명이 무작위로 맡아요')
    expect(button(dialog(w), '나가기').attributes('disabled')).toBeDefined()
    await choose(dialog(w), '민지')
    await button(dialog(w), '나가기').trigger('click')
    await flushPromises()
    expect(sent).toEqual([{ nextHostMemberId: 3 }])
  })

  it('NT83 방장이 아무에게나를 고르면 다음 방장 없이 보낸다', async () => {
    const sent = recordLeave()
    const w = await open()
    await button(w.get('main'), '방 나가기').trigger('click')
    await choose(dialog(w), '아무에게나')
    await button(dialog(w), '나가기').trigger('click')
    await flushPromises()
    expect(sent).toEqual([{ nextHostMemberId: null }])
  })

  it('NT84 마지막 멤버는 방이 닫힌다고 묻고, 나가면 닫았다고 알린다', async () => {
    const sent = recordLeave()
    homes(alone())
    const w = await open()
    await button(w.get('main'), '방 나가기').trigger('click')
    expect(dialog(w).get('h2').text()).toBe('나가면 여행방이 닫혀요')
    expect(dialog(w).text()).toContain(
      '마지막 멤버라 나가면 도쿄 여행방이 닫혀요. 초대 링크로도 다시 들어올 수 없고, 짐과 지출 기록도 볼 수 없어요.',
    )
    await button(dialog(w), '나가고 닫기').trigger('click')
    await flushPromises()
    expect(sent).toEqual([{ nextHostMemberId: null }])
    expect(w.text()).toContain('도쿄 여행방을 닫았어요.')
  })

  it('고른 다음 방장이 먼저 나갔으면(400) 서버 문구를 띄우고 시트를 닫은 뒤 다시 불러온다', async () => {
    recordLeave(400, { code: 'INVALID_INPUT', message: '나가지 않은 다른 멤버를 골라 주세요.' })
    const calls = homes(mockTripHome('tokyoTrip_42'))
    const w = await open()
    await button(w.get('main'), '방 나가기').trigger('click')
    await choose(dialog(w), '민지')
    await button(dialog(w), '나가기').trigger('click')
    await flushPromises()
    expect(w.text()).toContain('나가지 않은 다른 멤버를 골라 주세요.')
    expect(w.find('[role="dialog"]').exists()).toBe(false)
    expect(calls()).toBe(2)
    expect(router.currentRoute.value.name).toBe('trip-info')
  })

  it('NT82 이미 나간 방이면(404 TRIP_NOT_FOUND) 서버 문구를 띄우고 내 여행으로 간다', async () => {
    recordLeave(404, { code: 'TRIP_NOT_FOUND', message: '여행방을 찾을 수 없어요.' })
    homes(asMember())
    const w = await open()
    await button(w.get('main'), '방 나가기').trigger('click')
    await button(dialog(w), '나가기').trigger('click')
    await flushPromises()
    expect(w.text()).toContain('여행방을 찾을 수 없어요.')
    await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('trips'))
  })
})

describe('나가는 동안 다른 화면으로 떠남', () => {
  /** 나가기를 누르고 응답 전에 `to`로 떠난 뒤 응답을 받는다. */
  async function leaveThenGo(to: string, response: () => Response) {
    const requested = deferred()
    const respond = deferred()
    const asked: string[] = []
    server.use(
      http.get('*/api/trips/:tripId', ({ params }) => {
        asked.push(String(params.tripId))
        const home = asMember()
        home.trip.id = String(params.tripId)
        return HttpResponse.json(home)
      }),
      http.post('*/api/trips/:tripId/me/leave', async () => {
        requested.resolve()
        await respond.promise
        return response()
      }),
    )
    const w = await open()
    await button(w.get('main'), '방 나가기').trigger('click')
    await button(dialog(w), '나가기').trigger('click')
    await requested.promise
    await router.push(to)
    await flushPromises()
    respond.resolve()
    await new Promise((resolve) => setTimeout(resolve, 50))
    await flushPromises()
    return { w, asked }
  }
  const left = () => new HttpResponse(null, { status: 204 })
  const gone = () =>
    HttpResponse.json(
      { code: 'TRIP_NOT_FOUND', message: '여행방을 찾을 수 없어요.' },
      { status: 404 },
    )

  it.each(['/trips/osakaTrip_42', '/trips/osakaTrip_42/menu/info', '/trips/new'])(
    '%s에 있으면 나온 것만 알리고 그 화면에 머무른다',
    async (to) => {
      const { w } = await leaveThenGo(to, left)
      expect(w.text()).toContain('도쿄 여행방에서 나왔어요.')
      expect(router.currentRoute.value.fullPath).toBe(to)
    },
  )

  it('나간 방의 다른 화면에 있으면 내 여행으로 간다', async () => {
    await leaveThenGo('/trips/tokyoTrip_42/expenses', left)
    await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('trips'))
  })

  it('이미 나간 방이라 실패해도(404) 다른 방을 보고 있으면 문구만 띄운다', async () => {
    const { w } = await leaveThenGo('/trips/osakaTrip_42', gone)
    expect(w.text()).toContain('여행방을 찾을 수 없어요.')
    expect(router.currentRoute.value.fullPath).toBe('/trips/osakaTrip_42')
  })

  it('다음 방장이 먼저 나가 실패해도(400) 떠난 화면에서 여행방을 다시 부르지 않는다', async () => {
    const { w, asked } = await leaveThenGo('/trips', () =>
      HttpResponse.json(
        { code: 'INVALID_INPUT', message: '나가지 않은 다른 멤버를 골라 주세요.' },
        { status: 400 },
      ),
    )
    expect(w.text()).toContain('나가지 않은 다른 멤버를 골라 주세요.')
    expect(asked).toEqual(['tokyoTrip_42'])
  })

  it('다른 방의 방 정보로 옮기면 화면이 막히지 않고 5초마다 다시 불러온다', async () => {
    const { w, asked } = await leaveThenGo('/trips/osakaTrip_42/menu/info', left)
    // jsdom은 inert를 몰라 꺼진 값도 속성 "false"로 남는다.
    expect(w.findAll('[inert]:not([inert="false"])')).toHaveLength(0)
    vi.useFakeTimers({ shouldAdvanceTime: true })
    document.dispatchEvent(new Event('visibilitychange'))
    await vi.advanceTimersByTimeAsync(100)
    expect(asked.filter((id) => id === 'osakaTrip_42')).toHaveLength(2)
  })
})

describe('나가기·넘기기 중 화면', () => {
  it('나가기를 보내는 동안과 나간 뒤에는 다시 불러오지 않는다', async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true })
    server.use(
      http.post('*/api/trips/:tripId/me/leave', async () => {
        await delay(7000)
        return new HttpResponse(null, { status: 204 })
      }),
    )
    const calls = homes(asMember())
    const w = await open()
    await button(w.get('main'), '방 나가기').trigger('click')
    await button(dialog(w), '나가기').trigger('click')
    const before = calls()
    await vi.advanceTimersByTimeAsync(6000)
    expect(calls()).toBe(before)
    await vi.advanceTimersByTimeAsync(2000)
    await flushPromises()
    expect(w.text()).toContain('도쿄 여행방에서 나왔어요.')
    expect(w.text()).not.toContain('여행방을 찾을 수 없어요.')
  })

  it('나가기가 끝나고 내 여행으로 옮기는 동안 나가기 버튼을 다시 누를 수 없다', async () => {
    const sent = recordLeave()
    homes(asMember())
    const w = await open()
    let release!: () => void
    router.beforeEach(() => new Promise<void>((resolve) => (release = resolve)))
    await button(w.get('main'), '방 나가기').trigger('click')
    await button(dialog(w), '나가기').trigger('click')
    await flushPromises()
    expect(w.text()).toContain('도쿄 여행방에서 나왔어요.')
    expect(button(dialog(w), '나가기').attributes('disabled')).toBeDefined()
    expect(sent).toHaveLength(1)
    release()
  })

  it('넘기기가 끝나고 홈으로 옮기는 동안 넘기기 버튼을 다시 누를 수 없다', async () => {
    const sent = recordTransfer()
    const w = await open('/trips/tokyoTrip_42/menu/members/host')
    let release!: () => void
    router.beforeEach(() => new Promise<void>((resolve) => (release = resolve)))
    await choose(w.get('main'), '하람')
    await button(w, '방장 넘기기').trigger('click')
    await button(dialog(w), '넘기기').trigger('click')
    await flushPromises()
    expect(w.text()).toContain('이제 하람 님이 방장이에요.')
    expect(button(dialog(w), '넘기기').attributes('disabled')).toBeDefined()
    expect(sent).toHaveLength(1)
    release()
  })

  it('고른 다음 방장이 다시 불러온 목록에서 빠지면 다시 고르게 한다', async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true })
    const withoutMinji: TripHome = mockTripHome('tokyoTrip_42')
    withoutMinji.members = withoutMinji.members.filter((m) => m.memberId !== 3)
    homes(mockTripHome('tokyoTrip_42'), withoutMinji)
    const w = await open()
    await button(w.get('main'), '방 나가기').trigger('click')
    await choose(dialog(w), '민지')
    expect(button(dialog(w), '나가기').attributes('disabled')).toBeUndefined()
    await vi.advanceTimersByTimeAsync(5000)
    await flushPromises()
    expect(dialog(w).text()).not.toContain('민지')
    expect(button(dialog(w), '나가기').attributes('disabled')).toBeDefined()
  })

  it('방장 넘기기 확인을 취소하면 방장 넘기기 버튼으로 포커스를 돌려준다', async () => {
    const w = await open('/trips/tokyoTrip_42/menu/members/host')
    await choose(w.get('main'), '하람')
    await button(w, '방장 넘기기').trigger('click')
    await button(dialog(w), '취소').trigger('click')
    await flushPromises()
    expect(document.activeElement?.textContent?.trim()).toBe('방장 넘기기')
  })

  it('내 줄 시트에서 연 나가기를 취소하면 내 줄로 포커스를 돌려준다', async () => {
    homes(asMember())
    const w = await open()
    const mine = w
      .get('main')
      .findAll('li button')
      .find((b) => b.text().includes('(나)'))!
    await mine.trigger('click')
    await button(dialog(w), '방 나가기').trigger('click')
    await button(dialog(w), '취소').trigger('click')
    await flushPromises()
    expect(document.activeElement).toBe(mine.element)
  })
})

describe('방장을 넘기는 동안 떠나기', () => {
  const HOST = '/trips/tokyoTrip_42/menu/members/host'
  const OTHER_HOST = '/trips/osakaTrip_42/menu/members/host'
  const results = [
    {
      result: '성공',
      message: '이제 하람 님이 방장이에요.',
      respond: () => new HttpResponse(null, { status: 204 }),
    },
    {
      result: '403',
      message: '방장만 할 수 있어요.',
      respond: () =>
        HttpResponse.json({ code: 'FORBIDDEN', message: '방장만 할 수 있어요.' }, { status: 403 }),
    },
  ]

  async function pick(w: VueWrapper, name: string) {
    await choose(w.get('main'), name)
    await button(w, '방장 넘기기').trigger('click')
  }

  /** 도쿄 방의 넘기기 응답을 붙잡아 두고 떠난다. 다른 방의 넘기기는 끝나지 않는다. */
  async function leaveWhileSending(to: string, respond: () => Response) {
    const requested = deferred()
    const release = deferred()
    server.use(
      http.put('*/api/trips/:tripId/host', async ({ params }) => {
        if (params.tripId !== 'tokyoTrip_42') await delay('infinite')
        requested.resolve()
        await release.promise
        return respond()
      }),
    )
    const w = await open(HOST)
    await pick(w, '하람')
    await button(dialog(w), '넘기기').trigger('click')
    await requested.promise
    await router.push(to)
    await vi.waitFor(() => expect(w.find('h1').exists()).toBe(true))
    await flushPromises()
    return { w, release }
  }

  describe.each(results)('응답이 $result', ({ message, respond }) => {
    it.each(['/trips', '/trips/tokyoTrip_42/my-items', '/trips/osakaTrip_42', OTHER_HOST])(
      '%s에 머무르고 토스트는 그대로 보인다',
      async (to) => {
        const { w, release } = await leaveWhileSending(to, respond)
        release.resolve()
        await vi.waitFor(() => expect(w.get('[role="status"]').text()).toBe(message))
        await new Promise((resolve) => setTimeout(resolve, 50))
        expect(router.currentRoute.value.fullPath).toBe(to)
      },
    )

    it.each(['/trips/tokyoTrip_42', OTHER_HOST])(
      '%s에 갔다 돌아와 다시 고르면 그 화면과 시트를 그대로 둔다',
      async (via) => {
        const { w, release } = await leaveWhileSending(via, respond)
        await router.push(HOST)
        await vi.waitFor(() => expect(w.find('main').text()).toContain('민지'))
        await pick(w, '민지')
        release.resolve()
        await vi.waitFor(() => expect(w.get('[role="status"]').text()).toBe(message))
        await new Promise((resolve) => setTimeout(resolve, 50))
        expect(router.currentRoute.value.fullPath).toBe(HOST)
        expect(dialog(w).get('h2').text()).toBe('민지 님에게 방장을 넘길까요?')
      },
    )

    it('다른 방의 넘기기 화면은 새로 고르게 열리고, 앞 방의 응답이 그 방의 시트와 버튼을 바꾸지 않는다', async () => {
      const { w, release } = await leaveWhileSending(OTHER_HOST, respond)
      await vi.waitFor(() => expect(w.find('main').exists()).toBe(true))
      expect(w.find('[role="dialog"]').exists()).toBe(false)
      expect(w.find('[inert="true"]').exists()).toBe(false)
      expect(button(w, '방장 넘기기').attributes('disabled')).toBeDefined()

      await pick(w, '민지')
      expect(button(dialog(w), '넘기기').attributes('disabled')).toBeUndefined()
      await button(dialog(w), '넘기기').trigger('click')
      release.resolve()
      await vi.waitFor(() => expect(w.get('[role="status"]').text()).toBe(message))
      await flushPromises()
      expect(dialog(w).get('h2').text()).toBe('민지 님에게 방장을 넘길까요?')
      expect(button(dialog(w), '넘기기').attributes('disabled')).toBeDefined()
    })
  })
})
