import { afterEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import { delay, http, HttpResponse } from 'msw'
import type { components } from '@/api/schema'
import { deferred } from '@/__tests__/deferred'
import App from '@/App.vue'
import thumbnail from '@/assets/trip-thumbnail.svg'
import { createAppRouter } from '@/router'
import { server } from '@/mocks/server'
import { goToLogin } from '@/router/goToLogin'

type ErrorCode = components['schemas']['ErrorCode']
type ErrorResponse = components['schemas']['ErrorResponse']

vi.mock('@/router/goToLogin', () => ({ goToLogin: vi.fn<(path: string) => void>() }))

let wrapper: VueWrapper | undefined
afterEach(() => {
  wrapper?.unmount()
  vi.mocked(goToLogin).mockClear()
})

async function open(path: string) {
  const router = createAppRouter(createMemoryHistory())
  wrapper = mount(App, { global: { plugins: [createPinia(), router] }, attachTo: document.body })
  await router.push(path)
  await router.isReady()
  await flushPromises()
  return { router, wrapper }
}

function homeFails(status: number, code: ErrorCode, message: string) {
  server.use(
    http.get('*/api/trips/:tripId', () =>
      HttpResponse.json({ code, message } satisfies ErrorResponse, { status }),
    ),
  )
}

/** 방마다 목적지가 다른 홈 응답(firstTrip_01 오사카, 그 밖 도쿄). holdFirst를 주면 firstTrip_01 방 응답 전에 기다린다. */
function homesByTrip(failTripId?: string, holdFirst?: () => Promise<void>) {
  server.use(
    http.get('*/api/trips/:tripId', async ({ params }) => {
      const id = String(params.tripId)
      if (id === failTripId)
        return HttpResponse.json(
          { code: 'INTERNAL_ERROR', message: '잠시 후 다시 시도해 주세요.' },
          { status: 500 },
        )
      if (id === 'firstTrip_01' && holdFirst) await holdFirst()
      const { mockTripHome } = await import('@/mocks/handlers')
      const home = mockTripHome(id)
      return HttpResponse.json({
        ...home,
        trip: { ...home.trip, destination: id === 'firstTrip_01' ? '오사카' : '도쿄' },
      })
    }),
  )
}

/** 공용 짐 칸에서 이름으로 줄을 찾는다. */
function row(w: VueWrapper, name: string) {
  return w.findAll('li').find((li) => li.text().includes(name))
}

describe('여행방 홈', () => {
  it('NT75 다른 여행방 홈을 연 뒤 사이트 주소로 들어오면 그 방 홈을 연다', async () => {
    let lastTripId = 'firstTrip_01'
    const visits: string[] = []
    homesByTrip()
    server.use(
      http.get('*/api/me', () => HttpResponse.json({ lastTripId })),
      http.post('*/api/trips/:tripId/visits', ({ params }) => {
        lastTripId = String(params.tripId)
        visits.push(lastTripId)
        return new HttpResponse(null, { status: 204 })
      }),
    )
    const { router, wrapper } = await open('/trips/firstTrip_01')
    await vi.waitFor(() => expect(visits).toEqual(['firstTrip_01']))

    await router.push('/trips/otherTrip_02')
    await vi.waitFor(() => expect(visits).toEqual(['firstTrip_01', 'otherTrip_02']))
    await router.push('/trips/otherTrip_02/my-items')
    await flushPromises()
    expect(visits).toEqual(['firstTrip_01', 'otherTrip_02'])
    await router.push('/trips/firstTrip_01/shared-items/new')
    await vi.waitFor(() => expect(wrapper.text()).toContain('누가 가져갈까요?'))
    expect(visits).toEqual(['firstTrip_01', 'otherTrip_02'])

    await router.push('/')
    expect(router.currentRoute.value.fullPath).toBe('/trips/otherTrip_02')
    await vi.waitFor(() => expect(wrapper.text()).toContain('도쿄 여행'))
    await vi.waitFor(() => expect(visits).toEqual(['firstTrip_01', 'otherTrip_02', 'otherTrip_02']))
  })

  it('방문 기록이 늦고 실패해도 홈을 바로 보여 주고 안내나 이동 없이 유지한다', async () => {
    const releaseVisit = deferred()
    const visit = vi.fn<() => void>()
    server.use(
      http.post('*/api/trips/tokyoTrip_42/visits', async () => {
        visit()
        await releaseVisit.promise
        return HttpResponse.json(
          { code: 'TRIP_NOT_FOUND', message: '여행방을 찾을 수 없어요.' } satisfies ErrorResponse,
          { status: 404 },
        )
      }),
    )
    const { router, wrapper } = await open('/trips/tokyoTrip_42')
    try {
      await vi.waitFor(() => expect(visit).toHaveBeenCalledTimes(1))
      expect(wrapper.text()).toContain('도쿄 여행')
    } finally {
      releaseVisit.resolve()
    }
    await flushPromises()

    expect(router.currentRoute.value.fullPath).toBe('/trips/tokyoTrip_42')
    expect(wrapper.get('[role="status"]').text()).toBe('')
    expect(wrapper.text()).toContain('도쿄 여행')
    expect(visit).toHaveBeenCalledTimes(1)
  })

  it('여행 이름, 날짜와 인원, D-day를 보여 준다', async () => {
    const { wrapper } = await open('/trips/tokyoTrip_42')
    const card = wrapper.findAll('main a').find((link) => link.text().includes('도쿄 여행'))!
    expect(card.get('img').attributes('src')).toBe(thumbnail)
    const hero = card.text()
    expect(hero).toContain('도쿄 여행')
    expect(hero).toContain('12월 13일 – 16일 · 4명')
    expect(hero).toContain('D-3')
  })

  it('NT32 공용 짐 머리글에 챙긴 수를 보여 준다', async () => {
    const { wrapper } = await open('/trips/tokyoTrip_42')
    expect(wrapper.get('h2').text()).toBe('공용 짐')
    expect(wrapper.text()).toContain('3/8 챙김')
  })

  it('챙긴 비율을 소수점을 버려 막대로 보여 준다', async () => {
    const { wrapper } = await open('/trips/tokyoTrip_42')
    const bar = wrapper.get('[role="progressbar"]')
    expect(bar.attributes('aria-label')).toBe('공용 짐 챙김')
    expect(bar.attributes('aria-valuenow')).toBe('37')
  })

  it('공용 짐이 없으면 0/0 챙김과 빈 막대만 보인다', async () => {
    server.use(
      http.get('*/api/trips/:tripId', async ({ params }) => {
        const { mockTripHome } = await import('@/mocks/handlers')
        const home = mockTripHome(String(params.tripId))
        return HttpResponse.json({
          ...home,
          sharedItems: [],
          sharedProgress: { checkedCount: 0, totalCount: 0 },
        })
      }),
    )
    const { wrapper } = await open('/trips/tokyoTrip_42')
    expect(wrapper.text()).toContain('0/0 챙김')
    expect(wrapper.get('[role="progressbar"]').attributes('aria-valuenow')).toBe('0')
    expect(wrapper.findAll('button').some((b) => b.text().startsWith('챙긴 짐'))).toBe(false)
  })

  it('안 챙긴 공용 짐은 가져가는 사람에 따라 다르게 보인다', async () => {
    const { wrapper } = await open('/trips/tokyoTrip_42')
    expect(row(wrapper, '멀티탭')!.text()).toContain('예상 0.4 kg')
    expect(row(wrapper, '멀티탭')!.get('button').attributes('aria-label')).toContain('아직 미정')
    expect(row(wrapper, '110V 어댑터')!.text()).toContain('0.1 kg')
    expect(
      row(wrapper, '110V 어댑터')!
        .findAll('span')
        .some((s) => s.text() === '나'),
    ).toBe(true)
    expect(row(wrapper, '헤어드라이어')!.text()).toContain('0.6 kg · 아직 안 챙김')
    expect(row(wrapper, '헤어드라이어')!.text()).toContain('하람')
  })

  it('챙긴 공용 짐은 접혀 있다가 누르면 펼쳐진다', async () => {
    const { wrapper } = await open('/trips/tokyoTrip_42')
    const toggle = wrapper.findAll('button').find((b) => b.text().startsWith('챙긴 짐'))!
    expect(toggle.text()).toContain('3')
    expect(toggle.attributes('aria-expanded')).toBe('false')
    expect(row(wrapper, '포켓 와이파이')).toBeUndefined()

    await toggle.trigger('click')

    expect(toggle.attributes('aria-expanded')).toBe('true')
    expect(row(wrapper, '포켓 와이파이')!.text()).toContain('0.2 kg')
    expect(row(wrapper, '세면도구')!.text()).toContain('0.8 kg · 챙김')
  })

  it('내 짐과 담당 없는 짐도 짐 이름이 붙은 체크 상자로 챙겼는지 알린다', async () => {
    const { wrapper } = await open('/trips/tokyoTrip_42')
    const box = (name: string) =>
      row(wrapper, name)!.get<HTMLInputElement>(`input[type="checkbox"][aria-label="${name}"]`)
    expect(box('멀티탭').element.checked).toBe(false)
    expect(box('110V 어댑터').element.checked).toBe(false)
    await wrapper
      .findAll('button')
      .find((b) => b.text().startsWith('챙긴 짐'))!
      .trigger('click')
    expect(box('포켓 와이파이').element.checked).toBe(true)
  })

  it('무게를 모르는 짐은 무게 없이 보여 준다', async () => {
    server.use(
      http.get('*/api/trips/:tripId', async ({ params }) => {
        const { mockTripHome } = await import('@/mocks/handlers')
        const home = mockTripHome(String(params.tripId))
        home.sharedItems[3] = { ...home.sharedItems[3]!, weightG: null }
        return HttpResponse.json(home)
      }),
    )
    const { wrapper } = await open('/trips/tokyoTrip_42')
    const text = row(wrapper, '헤어드라이어')!.text()
    expect(text).toContain('아직 안 챙김')
    expect(text).not.toContain('kg')
  })

  it('출발한 날부터는 D-day를 보여 주지 않는다', async () => {
    server.use(
      http.get('*/api/trips/:tripId', async ({ params }) => {
        const { mockTripHome } = await import('@/mocks/handlers')
        const home = mockTripHome(String(params.tripId))
        return HttpResponse.json({ ...home, trip: { ...home.trip, dDay: 0 } })
      }),
    )
    const { wrapper } = await open('/trips/tokyoTrip_42')
    expect(wrapper.text()).toContain('도쿄 여행')
    expect(wrapper.text()).not.toMatch(/D-\d/)
  })

  it('불러오는 동안은 내용 없이 아래 탭만 보인다', async () => {
    server.use(
      http.get('*/api/trips/:tripId', async () => {
        await delay('infinite')
        return HttpResponse.json({})
      }),
    )
    const { wrapper } = await open('/trips/tokyoTrip_42')
    expect(wrapper.text()).not.toContain('도쿄 여행')
    expect(wrapper.find('h2').exists()).toBe(false)
    expect(wrapper.get('nav').text()).toContain('여행방')
  })

  it('NT08 멤버가 아닌 여행방이면 토스트를 띄우고 내 여행으로 보낸다', async () => {
    homeFails(404, 'TRIP_NOT_FOUND', '여행방을 찾을 수 없어요.')
    const { router, wrapper } = await open('/trips/tokyoTrip_42')
    expect(wrapper.get('[role="status"]').text()).toBe('여행방을 찾을 수 없어요.')
    await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('trips'))
  })

  it('NT08 로그인이 끊겼으면 이 화면으로 돌아오게 로그인으로 보낸다', async () => {
    homeFails(401, 'UNAUTHENTICATED', '로그인이 필요해요.')
    await open('/trips/tokyoTrip_42')
    expect(goToLogin).toHaveBeenCalledWith('/trips/tokyoTrip_42')
  })

  it('그 밖의 오류는 서버 문구를 토스트로 띄운다', async () => {
    homeFails(500, 'INTERNAL_ERROR', '잠시 후 다시 시도해 주세요.')
    const { wrapper, router } = await open('/trips/tokyoTrip_42')
    expect(wrapper.get('[role="status"]').text()).toBe('잠시 후 다시 시도해 주세요.')
    expect(router.currentRoute.value.fullPath).toBe('/trips/tokyoTrip_42')
  })

  it('다른 방으로 옮기면 앞 방 응답이 늦게 와도 지금 방을 보여 준다', async () => {
    // firstTrip_01 방 응답은 테스트가 풀어 줄 때까지 붙잡아 둔다. 시간에 기대지 않는다.
    const firstRequested = deferred()
    const releaseFirst = deferred()
    homesByTrip(undefined, async () => {
      firstRequested.resolve()
      await releaseFirst.promise
    })
    const { router, wrapper } = await open('/trips/firstTrip_01')
    await firstRequested.promise

    await router.push('/trips/otherTrip_02')
    await vi.waitFor(() => expect(wrapper.text()).toContain('도쿄 여행'))
    releaseFirst.resolve()
    await flushPromises()

    expect(wrapper.text()).toContain('도쿄 여행')
    expect(wrapper.text()).not.toContain('오사카 여행')
  })

  it('다른 방을 불러오다 실패하면 앞 방 카드를 남기지 않는다', async () => {
    homesByTrip('otherTrip_02')
    const { router, wrapper } = await open('/trips/firstTrip_01')
    await vi.waitFor(() => expect(wrapper.text()).toContain('오사카 여행'))
    await router.push('/trips/otherTrip_02')
    await flushPromises()
    expect(wrapper.get('[role="status"]').text()).toBe('잠시 후 다시 시도해 주세요.')
    expect(wrapper.text()).not.toContain('오사카 여행')
  })

  it('여행 금액(등록된 지출 합계)을 보이고, 누르면 경비 화면으로 간다(S3·S11)', async () => {
    const { router, wrapper } = await open('/trips/tokyoTrip_42')
    // 아래 탭의 '경비'도 같은 주소라 글자로 고른다.
    const amount = wrapper.findAll('a').find((a) => a.text().includes('여행 금액'))!
    expect(amount.attributes('href')).toBe('/trips/tokyoTrip_42/expenses')
    expect(amount.text()).toContain('1,284,000원')
    await amount.trigger('click')
    await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('expenses'))
  })

  it('지출이 없으면 여행 금액을 0원으로 보인다(1122:6615)', async () => {
    const { mockTripHome } = await import('@/mocks/handlers')
    server.use(
      http.get('*/api/trips/:tripId', () =>
        HttpResponse.json({ ...mockTripHome('tokyoTrip_42'), tripAmountWon: 0 }),
      ),
    )
    const { wrapper } = await open('/trips/tokyoTrip_42')
    const amount = wrapper.findAll('a').find((a) => a.text().includes('여행 금액'))!
    expect(amount.text()).toContain('0원')
    expect(amount.text()).not.toContain('1,284,000')
  })
})
