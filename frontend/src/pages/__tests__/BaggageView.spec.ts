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

function capturePut() {
  const bodies: UpdateBaggageRequest[] = []
  server.use(
    http.put<{ tripId: string }, UpdateBaggageRequest>(
      '*/api/trips/:tripId/me/baggage',
      async ({ request }) => {
        const body = await request.json()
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
})
