import { afterEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import { delay, http, HttpResponse } from 'msw'
import App from '@/App.vue'
import type { components } from '@/api/schema'
import { createAppRouter } from '@/router'
import { mockMyItems } from '@/mocks/handlers'
import { server } from '@/mocks/server'
import { collectEvents } from '@/__tests__/collectEvents'
import { deferred } from '@/__tests__/deferred'
import { configureBeta, setBetaConsent } from '@/utils/betaEvents'
import { goToLogin } from '@/router/goToLogin'

type MyItems = components['schemas']['MyItemsResponse']
type UpdateBaggageRequest = components['schemas']['UpdateBaggageRequest']
type BaggageResponse = components['schemas']['BaggageResponse']
type ErrorCode = components['schemas']['ErrorCode']

vi.mock('@/router/goToLogin', () => ({ goToLogin: vi.fn<(path: string) => void>() }))

/** 화면이 쓰는 새로고침. 아직 이 화면에는 같은 방을 다시 부르는 동작이 없어 테스트가 직접 부른다. */
const screen = vi.hoisted(() => ({ reload: async () => {} }))
vi.mock('@/composables/useMyItems', async (importOriginal) => {
  const original = await importOriginal<typeof import('@/composables/useMyItems')>()
  return {
    ...original,
    useMyItems: (...args: Parameters<typeof original.useMyItems>) => {
      const result = original.useMyItems(...args)
      screen.reload = result.reload
      return result
    },
  }
})

let wrapper: VueWrapper | undefined
afterEach(() => {
  wrapper?.unmount()
  setBetaConsent(false)
  configureBeta('')
  vi.mocked(goToLogin).mockClear()
})

const NOT_SET = { baggage: null }
const NO_FLIGHT = {
  baggage: { noFlight: true, cabinAllowanceG: null, checkedAllowanceG: null, bagWeightG: 0 },
}
const OSAKA: BaggageResponse = {
  noFlight: false,
  cabinAllowanceG: 10000,
  checkedAllowanceG: 23000,
  bagWeightG: 3500,
}
const CONFIRMED = { confirmedAt: '2026-12-11T09:00:00Z' }

/** 내 짐 응답의 일부를 바꿔 허용량 화면을 연다. 기본은 기내 7 · 위탁 15 · 가방 0. */
async function open(change: Partial<MyItems> = {}) {
  server.use(
    http.get('*/api/trips/:tripId/me/items', () =>
      HttpResponse.json({ ...mockMyItems(), ...change }),
    ),
  )
  const router = createAppRouter(createMemoryHistory())
  wrapper = mount(App, { global: { plugins: [createPinia(), router] }, attachTo: document.body })
  await router.push('/trips/tokyoTrip_42/my-items/baggage')
  await router.isReady()
  await flushPromises()
  return { router, wrapper }
}

function field(w: VueWrapper, label: string) {
  const id = w
    .findAll('label')
    .find((l) => l.text() === label)!
    .attributes('for')
  return w.get<HTMLInputElement>(`#${id}`)
}

function hasField(w: VueWrapper, label: string) {
  return w.findAll('label').some((l) => l.text() === label)
}

function radio(w: VueWrapper, label: string) {
  return w
    .findAll('label')
    .find((l) => l.text() === label)!
    .get<HTMLInputElement>('input')
}

function saveButton(w: VueWrapper) {
  return w.findAll('button').find((b) => b.text() === '저장하기')!
}

function capturePut(trips: string[] = []) {
  const bodies: UpdateBaggageRequest[] = []
  server.use(
    http.put<{ tripId: string }, UpdateBaggageRequest>(
      '*/api/trips/:tripId/me/baggage',
      async ({ params, request }) => {
        const body = await request.json()
        trips.push(params.tripId)
        bodies.push(body)
        return HttpResponse.json({
          noFlight: body.noFlight,
          cabinAllowanceG: body.cabinAllowanceG ?? null,
          checkedAllowanceG: body.checkedAllowanceG ?? null,
          bagWeightG: body.bagWeightG ?? 0,
        } satisfies BaggageResponse)
      },
    ),
  )
  return bodies
}

describe('수하물 허용량', () => {
  it('NT69 "가는 편 기준"과 멤버 모두에게 보인다는 안내가 보인다', async () => {
    const { wrapper } = await open()
    expect(wrapper.text()).toContain('가는 편 기준이에요.')
    expect(wrapper.text()).toContain('멤버 모두에게 보여요.')
  })

  it('처음 열면 비행기 타요에 칸이 비어 있고 예시 글자만 보이며, 저장할 수 없다', async () => {
    const { wrapper } = await open(NOT_SET)
    expect(radio(wrapper, '비행기 타요').element.checked).toBe(true)
    expect(field(wrapper, '기내 허용 무게').element.value).toBe('')
    expect(field(wrapper, '기내 허용 무게').attributes('placeholder')).toBe('예: 7')
    expect(field(wrapper, '위탁 허용 무게').element.value).toBe('')
    expect(saveButton(wrapper).attributes('disabled')).toBeDefined()

    await field(wrapper, '기내 허용 무게').setValue('7')
    expect(saveButton(wrapper).attributes('disabled')).toBeDefined()
    await field(wrapper, '위탁 허용 무게').setValue('15')
    expect(saveButton(wrapper).attributes('disabled')).toBeUndefined()
  })

  it('정해 둔 허용량과 가방 무게를 채워 연다', async () => {
    const { wrapper } = await open({
      baggage: {
        noFlight: false,
        cabinAllowanceG: 10000,
        checkedAllowanceG: 23000,
        bagWeightG: 3500,
      },
    })
    expect(field(wrapper, '기내 허용 무게').element.value).toBe('10')
    expect(field(wrapper, '위탁 허용 무게').element.value).toBe('23')
    expect(field(wrapper, '위탁 가방 무게 (선택)').element.value).toBe('3.5')
  })

  it('NT56 기내 7kg, 위탁 15kg에 가방 무게를 비우고 저장하면 0으로 보내고 내 짐으로 간다', async () => {
    const bodies = capturePut()
    const { router, wrapper } = await open(NOT_SET)
    await field(wrapper, '기내 허용 무게').setValue('7')
    await field(wrapper, '위탁 허용 무게').setValue('15')
    await saveButton(wrapper).trigger('click')
    await flushPromises()

    expect(bodies).toEqual([
      { noFlight: false, cabinAllowanceG: 7000, checkedAllowanceG: 15000, bagWeightG: 0 },
    ])
    await vi.waitFor(() =>
      expect(router.currentRoute.value.fullPath).toBe('/trips/tokyoTrip_42/my-items'),
    )
  })

  it('100kg을 넘거나 숫자가 아니면 저장할 수 없다', async () => {
    const { wrapper } = await open()
    await field(wrapper, '위탁 허용 무게').setValue('120')
    expect(saveButton(wrapper).attributes('disabled')).toBeDefined()
    await field(wrapper, '위탁 허용 무게').setValue('15')
    await field(wrapper, '위탁 가방 무게 (선택)').setValue('가벼움')
    expect(saveButton(wrapper).attributes('disabled')).toBeDefined()
  })

  it('항공편 없음을 고르면 허용량을 묻지 않고 항공편 없음만 보낸다', async () => {
    const bodies = capturePut()
    const { wrapper } = await open(NOT_SET)
    await radio(wrapper, '항공편 없음').setValue(true)

    expect(hasField(wrapper, '기내 허용 무게')).toBe(false)
    expect(hasField(wrapper, '위탁 허용 무게')).toBe(false)
    expect(wrapper.text()).toContain('허용량을 넣지 않아도 목록을 확정할 수 있어요.')
    expect(wrapper.text()).toContain('반입 검사와 가방 막대는 보이지 않아요.')

    await saveButton(wrapper).trigger('click')
    await flushPromises()
    expect(bodies).toEqual([{ noFlight: true }])
  })

  it('항공편 없음으로 정해 두었으면 항공편 없음이 골라진 채 열린다', async () => {
    const { wrapper } = await open(NO_FLIGHT)
    expect(radio(wrapper, '항공편 없음').element.checked).toBe(true)
  })

  it('NT71 안내: 목록을 확정했으면 바꿔서 저장하면 확정이 풀린다고 알린다', async () => {
    const { wrapper } = await open({ ...NO_FLIGHT, ...CONFIRMED })
    expect(wrapper.text()).toContain('바꿔서 저장하면 목록 확정이 풀려요.')
    await radio(wrapper, '비행기 타요').setValue(true)
    expect(wrapper.text()).toContain('바꿔서 저장하면 목록 확정이 풀려요.')
  })

  it('확정 전이면 확정이 풀린다는 안내는 없다', async () => {
    const { wrapper } = await open()
    expect(wrapper.text()).not.toContain('목록 확정이 풀려요')
  })

  it('저장하는 동안 저장 버튼을 잠근다', async () => {
    server.use(
      http.put('*/api/trips/:tripId/me/baggage', async () => {
        await delay('infinite')
        return HttpResponse.json({})
      }),
    )
    const { wrapper } = await open()
    await saveButton(wrapper).trigger('click')
    await flushPromises()
    expect(saveButton(wrapper).attributes('disabled')).toBeDefined()
  })

  it('서버가 거절하면 문구를 토스트로 띄우고 화면에 남는다', async () => {
    server.use(
      http.put('*/api/trips/:tripId/me/baggage', () =>
        HttpResponse.json(
          { code: 'INVALID_INPUT', message: '허용량은 0~100kg으로 넣어 주세요.' },
          { status: 400 },
        ),
      ),
    )
    const { router, wrapper } = await open()
    await saveButton(wrapper).trigger('click')
    await flushPromises()
    expect(wrapper.text()).toContain('허용량은 0~100kg으로 넣어 주세요.')
    expect(router.currentRoute.value.fullPath).toBe('/trips/tokyoTrip_42/my-items/baggage')
    expect(saveButton(wrapper).attributes('disabled')).toBeUndefined()
  })

  function putFails(status: number, code: ErrorCode, message: string) {
    server.use(
      http.put('*/api/trips/:tripId/me/baggage', () =>
        HttpResponse.json({ code, message }, { status }),
      ),
    )
  }

  it('저장하다 로그인이 풀리면 이 화면으로 돌아오게 로그인으로 보낸다', async () => {
    putFails(401, 'UNAUTHENTICATED', '다시 로그인해 주세요.')
    const { wrapper } = await open()
    await saveButton(wrapper).trigger('click')
    await flushPromises()
    expect(goToLogin).toHaveBeenCalledWith('/trips/tokyoTrip_42/my-items/baggage')
  })

  it('멤버가 아닌 여행방이면 토스트를 띄우고 내 여행으로 간다', async () => {
    putFails(404, 'TRIP_NOT_FOUND', '여행방을 찾을 수 없어요.')
    const { router, wrapper } = await open()
    await saveButton(wrapper).trigger('click')
    await flushPromises()
    expect(wrapper.text()).toContain('여행방을 찾을 수 없어요.')
    await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('trips'))
  })

  it('닫기를 누르면 저장하지 않고 내 짐으로 간다', async () => {
    const { router, wrapper } = await open()
    await wrapper.get('a[aria-label="닫기"]').trigger('click')
    await vi.waitFor(() =>
      expect(router.currentRoute.value.fullPath).toBe('/trips/tokyoTrip_42/my-items'),
    )
  })

  it.each([
    { where: '내 여행', to: '/trips' },
    { where: '같은 방의 홈', to: '/trips/tokyoTrip_42' },
    { where: '다른 방의 홈', to: '/trips/osakaTrip_42' },
    { where: '다른 방의 수하물 허용량', to: '/trips/osakaTrip_42/my-items/baggage' },
  ])('저장하는 동안 $where(으)로 떠나면 응답이 와도 그 화면에 머무른다', async ({ to }) => {
    const events = collectEvents()
    const requested = deferred()
    const respond = deferred()
    const trips: unknown[] = []
    server.use(
      http.put('*/api/trips/:tripId/me/baggage', async ({ params }) => {
        trips.push(params.tripId)
        requested.resolve()
        await respond.promise
        return HttpResponse.json({
          noFlight: false,
          cabinAllowanceG: 7000,
          checkedAllowanceG: 15000,
          bagWeightG: 0,
        } satisfies BaggageResponse)
      }),
    )
    const { router, wrapper } = await open()
    await saveButton(wrapper).trigger('click')
    await requested.promise
    await router.push(to)
    await flushPromises()
    respond.resolve()
    await vi.waitFor(() => expect(events).toContain('baggage_saved'))
    // 늦게 옮기는 것도 잡는다.
    await new Promise((resolve) => setTimeout(resolve, 50))
    expect(router.currentRoute.value.fullPath).toBe(to)
    expect(trips).toEqual(['tokyoTrip_42'])
    expect(events).toEqual(['baggage_saved'])
  })

  it.each(['/trips/tokyoTrip_42/my-items', '/trips/osakaTrip_42/my-items/baggage'])(
    '저장하는 동안 %s에 갔다 돌아오면 앞 저장이 끝나도 고치던 화면에 머무른다',
    async (via) => {
      const events = collectEvents()
      const requested = deferred()
      const respond = deferred()
      server.use(
        http.put('*/api/trips/:tripId/me/baggage', async () => {
          requested.resolve()
          await respond.promise
          return HttpResponse.json(OSAKA)
        }),
      )
      const { router, wrapper } = await open()
      const back = router.currentRoute.value.fullPath
      await saveButton(wrapper).trigger('click')
      await requested.promise
      await router.push(via)
      await flushPromises()
      await router.push(back)
      await vi.waitFor(() => expect(hasField(wrapper, '기내 허용 무게')).toBe(true))
      await field(wrapper, '기내 허용 무게').setValue('9')
      respond.resolve()
      await vi.waitFor(() => expect(events).toContain('baggage_saved'))
      await new Promise((resolve) => setTimeout(resolve, 50))
      expect(router.currentRoute.value.fullPath).toBe(back)
      expect(field(wrapper, '기내 허용 무게').element.value).toBe('9')
    },
  )

  it('새로고침 응답이 와도 고치던 칸은 덮지 않는다', async () => {
    const { wrapper } = await open()
    await field(wrapper, '기내 허용 무게').setValue('9')
    server.use(
      http.get('*/api/trips/:tripId/me/items', () =>
        HttpResponse.json({ ...mockMyItems(), ...CONFIRMED, baggage: OSAKA }),
      ),
    )
    await screen.reload()
    await flushPromises()
    // 응답은 왔지만(확정 안내) 칸은 그대로다.
    expect(wrapper.text()).toContain('바꿔서 저장하면 목록 확정이 풀려요.')
    expect(field(wrapper, '기내 허용 무게').element.value).toBe('9')
    expect(field(wrapper, '위탁 허용 무게').element.value).toBe('15')
  })

  describe('다른 방의 수하물 허용량으로 바로 옮기면', () => {
    const OSAKA_PATH = '/trips/osakaTrip_42/my-items/baggage'

    /** 도쿄 방은 기내 7 · 위탁 15, 오사카 방은 기내 10 · 위탁 23 · 가방 3.5. */
    async function openTokyo(beforeRespond?: (tripId: string) => Promise<void> | undefined) {
      const opened = await open()
      server.use(
        http.get<{ tripId: string }>('*/api/trips/:tripId/me/items', async ({ params }) => {
          await beforeRespond?.(params.tripId)
          const osaka = params.tripId === 'osakaTrip_42'
          return HttpResponse.json({ ...mockMyItems(), ...(osaka && { baggage: OSAKA }) })
        }),
      )
      return opened
    }

    function values(w: VueWrapper) {
      return ['기내 허용 무게', '위탁 허용 무게', '위탁 가방 무게 (선택)'].map(
        (label) => field(w, label).element.value,
      )
    }

    it('고치던 값 대신 그 방의 허용량을 채우고 그 값을 그 방에 저장한다', async () => {
      const trips: string[] = []
      const bodies = capturePut(trips)
      const { router, wrapper } = await openTokyo()
      await field(wrapper, '기내 허용 무게').setValue('9')
      await router.push(OSAKA_PATH)
      await vi.waitFor(() => expect(values(wrapper)).toEqual(['10', '23', '3.5']))

      await saveButton(wrapper).trigger('click')
      await vi.waitFor(() =>
        expect(router.currentRoute.value.fullPath).toBe('/trips/osakaTrip_42/my-items'),
      )
      expect(bodies).toEqual([
        { noFlight: false, cabinAllowanceG: 10000, checkedAllowanceG: 23000, bagWeightG: 3500 },
      ])
      expect(trips).toEqual(['osakaTrip_42'])
    })

    it('그 방의 응답이 오기 전에는 앞 방의 값을 저장할 수 없다', async () => {
      const respond = deferred()
      const { router, wrapper } = await openTokyo(() => respond.promise)
      await router.push(OSAKA_PATH)
      await flushPromises()
      expect(hasField(wrapper, '기내 허용 무게')).toBe(false)
      expect(saveButton(wrapper)).toBeUndefined()
      respond.resolve()
      await vi.waitFor(() => expect(values(wrapper)).toEqual(['10', '23', '3.5']))
    })

    it('앞 방의 늦은 허용량 응답은 새 방의 칸을 채우지 않는다', async () => {
      const kyoto = deferred()
      const kyotoAsked = deferred()
      const { router, wrapper } = await openTokyo((id) => {
        if (id !== 'kyotoTrip_42') return
        kyotoAsked.resolve()
        return kyoto.promise
      })
      await router.push('/trips/kyotoTrip_42/my-items/baggage')
      await kyotoAsked.promise
      await router.push(OSAKA_PATH)
      await vi.waitFor(() => expect(values(wrapper)).toEqual(['10', '23', '3.5']))
      kyoto.resolve()
      await new Promise((resolve) => setTimeout(resolve, 50))
      expect(values(wrapper)).toEqual(['10', '23', '3.5'])
    })

    it.each([
      { result: '성공', fails: false },
      { result: '실패', fails: true },
    ])(
      '앞 방에서 저장 중이었어도 저장할 수 있고, 앞 방의 늦은 $result 응답이 새 방의 저장 중을 풀지 않는다',
      async ({ fails }) => {
        const requested = { tokyoTrip_42: deferred(), osakaTrip_42: deferred() }
        const tokyo = deferred()
        const osaka = deferred()
        const answered = deferred()
        const { router, wrapper } = await openTokyo()
        server.use(
          http.put<{ tripId: 'tokyoTrip_42' | 'osakaTrip_42' }>(
            '*/api/trips/:tripId/me/baggage',
            async ({ params }) => {
              requested[params.tripId].resolve()
              await (params.tripId === 'tokyoTrip_42' ? tokyo : osaka).promise
              answered.resolve()
              return fails
                ? HttpResponse.json(
                    { code: 'INVALID_INPUT', message: '허용량은 0~100kg으로 넣어 주세요.' },
                    { status: 400 },
                  )
                : HttpResponse.json(OSAKA)
            },
          ),
        )
        await saveButton(wrapper).trigger('click')
        await requested.tokyoTrip_42.promise
        await router.push(OSAKA_PATH)
        await vi.waitFor(() => expect(values(wrapper)).toEqual(['10', '23', '3.5']))
        expect(saveButton(wrapper).attributes('disabled')).toBeUndefined()

        await saveButton(wrapper).trigger('click')
        await requested.osakaTrip_42.promise
        tokyo.resolve()
        await answered.promise
        await new Promise((resolve) => setTimeout(resolve, 50))
        expect(saveButton(wrapper).attributes('disabled')).toBeDefined()
        // 앞 방의 실패는 지금처럼 알린다.
        expect(wrapper.text().includes('허용량은 0~100kg으로 넣어 주세요.')).toBe(fails)
        expect(router.currentRoute.value.fullPath).toBe(OSAKA_PATH)
        osaka.resolve()
      },
    )
  })
})
