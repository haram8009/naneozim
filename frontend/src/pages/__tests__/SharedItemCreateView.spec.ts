import { afterEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import { delay, http, HttpResponse } from 'msw'
import App from '@/App.vue'
import type { components } from '@/api/schema'
import { createAppRouter } from '@/router'
import { mockTripHome } from '@/mocks/handlers'
import { server } from '@/mocks/server'
import { collectEvents } from '@/__tests__/collectEvents'
import { deferred } from '@/__tests__/deferred'
import { findStepper } from '@/__tests__/stepper'
import { goToLogin } from '@/router/goToLogin'
import { configureBeta, setBetaConsent } from '@/utils/betaEvents'

type ErrorCode = components['schemas']['ErrorCode']
type CreateItemRequest = components['schemas']['CreateItemRequest']

vi.mock('@/router/goToLogin', () => ({ goToLogin: vi.fn<(path: string) => void>() }))

let wrapper: VueWrapper | undefined
afterEach(() => {
  wrapper?.unmount()
  setBetaConsent(false)
  configureBeta('')
  vi.mocked(goToLogin).mockClear()
})

async function open(path = '/trips/tokyoTrip_42/shared-items/new') {
  const router = createAppRouter(createMemoryHistory())
  wrapper = mount(App, { global: { plugins: [createPinia(), router] }, attachTo: document.body })
  await router.push(path)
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

function radio(w: VueWrapper, label: string) {
  return w
    .findAll('label')
    .find((l) => l.text() === label)!
    .get<HTMLInputElement>('input')
}

/** '누가 가져갈까요?' 줄. 이름이 든 줄의 라디오(줄 글자 앞에 아바타 글자가 붙는다). */
function assignee(w: VueWrapper, name: string) {
  return w
    .get('[role="radiogroup"]')
    .findAll('label')
    .find((l) => l.text().includes(name))!
    .get<HTMLInputElement>('input')
}

function button(w: VueWrapper, text: string) {
  return w.findAll('button').find((b) => b.text() === text)!
}

/** POST 본문을 받아 둔다. */
function capturePost() {
  const bodies: CreateItemRequest[] = []
  server.use(
    http.post('*/api/trips/:tripId/items', async ({ request }) => {
      bodies.push((await request.json()) as CreateItemRequest)
      return HttpResponse.json(mockTripHome('tokyoTrip_42').sharedItems[0]!, { status: 201 })
    }),
  )
  return bodies
}

function createFails(status: number, code: ErrorCode, message: string) {
  server.use(
    http.post('*/api/trips/:tripId/items', () => HttpResponse.json({ code, message }, { status })),
  )
}

describe('공용 짐 추가', () => {
  it('홈의 추가를 누르면 빈 공용 짐 추가 화면이 열린다', async () => {
    const { router, wrapper } = await open('/trips/tokyoTrip_42')
    await wrapper.get('a[aria-label="공용 짐 추가"]').trigger('click')
    await vi.waitFor(() =>
      expect(router.currentRoute.value.fullPath).toBe('/trips/tokyoTrip_42/shared-items/new'),
    )
    await flushPromises()
    expect(wrapper.get('h1').text()).toBe('공용 짐 추가')
    expect(field(wrapper, '무엇을 가져가나요?').element.value).toBe('')
    expect(field(wrapper, '무게 g').element.value).toBe('')
    expect(radio(wrapper, '위탁').element.checked).toBe(true)
  })

  it('수량·분류 칸과 몸에 지님은 없다', async () => {
    const { wrapper } = await open()
    // 칸이 없으면 field가 던진다.
    field(wrapper, '무엇을 가져가나요?')
    const labels = wrapper.findAll('label').map((l) => l.text())
    expect(labels).not.toContain('수량')
    expect(labels).not.toContain('몸에 지님')
    expect(wrapper.text()).not.toContain('어떤 짐인가요?')
    // 수량 스테퍼는 이름표가 label이 아니라 묶음 이름으로 찾는다.
    expect(findStepper(wrapper, '수량')).toBeUndefined()
  })

  it('위치를 바꾸지 않으면 담당자 허용량과 위험 품목에 따라 서버가 기본값을 정한다', async () => {
    const bodies = capturePost()
    const { router, wrapper } = await open()
    await field(wrapper, '무엇을 가져가나요?').setValue('  전기포트 ')
    await button(wrapper, '공용 짐 추가').trigger('click')
    await flushPromises()
    expect(bodies).toEqual([{ category: 'SHARED', name: '전기포트' }])
    expect(router.currentRoute.value.fullPath).toBe('/trips/tokyoTrip_42')
  })

  it('NT27 위험 품목을 적으면 위치를 비우고 고르라고 알린다', async () => {
    const bodies = capturePost()
    const { wrapper } = await open()
    await field(wrapper, '무엇을 가져가나요?').setValue('보조배터리')
    await vi.waitFor(() => expect(wrapper.text()).toContain('어디에 넣을지 골라 주세요'))
    expect(radio(wrapper, '기내').element.checked).toBe(false)
    expect(wrapper.get('input:checked').element.closest('fieldset')?.textContent).not.toContain(
      '위탁',
    )
    await button(wrapper, '공용 짐 추가').trigger('click')
    await vi.waitFor(() => expect(bodies).toHaveLength(1))
    expect(bodies[0]).not.toHaveProperty('location')
  })

  it('어디에도 넣을 수 없는 품목도 위치만 비우지 않고 고르라고 알린다', async () => {
    const { wrapper } = await open()
    await field(wrapper, '무엇을 가져가나요?').setValue('폭죽')
    await vi.waitFor(() => expect(wrapper.text()).toContain('어디에 넣을지 골라 주세요'))
  })

  it('NT68 지갑을 공용 짐으로 적어도 위탁으로 둔다', async () => {
    const { wrapper } = await open()
    await field(wrapper, '무엇을 가져가나요?').setValue('지갑')
    await vi.waitFor(() => expect(field(wrapper, '무게 g').element.value).not.toBe(''))
    expect(radio(wrapper, '위탁').element.checked).toBe(true)
  })

  it('준비 방법은 이미 있어요로 열고, 새로 사야 해요를 고르면 안내를 보이고 표시를 함께 보낸다', async () => {
    const bodies = capturePost()
    const { wrapper } = await open()
    expect(radio(wrapper, '이미 있어요').element.checked).toBe(true)
    expect(wrapper.text()).not.toContain('새로 사야 하는 짐으로 표시돼요.')
    await field(wrapper, '무엇을 가져가나요?').setValue('전기포트')
    await radio(wrapper, '새로 사야 해요').setValue(true)
    expect(wrapper.text()).toContain('새로 사야 하는 짐으로 표시돼요.')
    expect(wrapper.text()).not.toContain('샀어요, 금액 입력하기')
    await button(wrapper, '공용 짐 추가').trigger('click')
    await flushPromises()
    expect(bodies).toEqual([{ category: 'SHARED', name: '전기포트', needsPurchase: true }])
  })

  it('넣은 무게와 위치를 함께 보낸다', async () => {
    const bodies = capturePost()
    const { wrapper } = await open()
    await field(wrapper, '무엇을 가져가나요?').setValue('전기포트')
    await field(wrapper, '무게 g').setValue('900')
    await radio(wrapper, '기내').setValue(true)
    await button(wrapper, '공용 짐 추가').trigger('click')
    await flushPromises()
    expect(bodies).toEqual([
      { category: 'SHARED', name: '전기포트', weightG: 900, location: 'CABIN' },
    ])
  })

  it('이름을 넣으면 예상 무게를 채워 예상을 붙이고, 그대로 추가하면 무게는 서버에 맡긴다(1114:14377)', async () => {
    const bodies = capturePost()
    const { wrapper } = await open()
    await field(wrapper, '무엇을 가져가나요?').setValue('카메라')
    await vi.waitFor(() => expect(field(wrapper, '무게 g').element.value).toBe('500'))
    expect(wrapper.text()).toContain('예상')
    await button(wrapper, '공용 짐 추가').trigger('click')
    await flushPromises()
    expect(bodies).toEqual([{ category: 'SHARED', name: '카메라' }])
  })

  it('무게를 직접 고치면 예상을 떼고 그 무게를 보낸다', async () => {
    const bodies = capturePost()
    const { wrapper } = await open()
    await field(wrapper, '무엇을 가져가나요?').setValue('카메라')
    await vi.waitFor(() => expect(field(wrapper, '무게 g').element.value).toBe('500'))
    await field(wrapper, '무게 g').setValue('700')
    expect(wrapper.text()).not.toContain('예상')
    await button(wrapper, '공용 짐 추가').trigger('click')
    await flushPromises()
    expect(bodies).toEqual([{ category: 'SHARED', name: '카메라', weightG: 700 }])
  })

  it('이름이 비었거나 무게가 숫자가 아니면 추가할 수 없다', async () => {
    const { wrapper } = await open()
    expect(button(wrapper, '공용 짐 추가').attributes('disabled')).toBeDefined()
    await field(wrapper, '무엇을 가져가나요?').setValue('전기포트')
    expect(button(wrapper, '공용 짐 추가').attributes('disabled')).toBeUndefined()
    await field(wrapper, '무게 g').setValue('abc')
    expect(button(wrapper, '공용 짐 추가').attributes('disabled')).toBeDefined()
  })

  it('보내는 동안 추가 버튼을 잠근다', async () => {
    server.use(
      http.post('*/api/trips/:tripId/items', async () => {
        await delay('infinite')
        return HttpResponse.json({})
      }),
    )
    const { wrapper } = await open()
    await field(wrapper, '무엇을 가져가나요?').setValue('전기포트')
    await button(wrapper, '공용 짐 추가').trigger('click')
    await flushPromises()
    expect(button(wrapper, '공용 짐 추가').attributes('disabled')).toBeDefined()
  })

  it('서버가 입력을 거부하면 문구를 토스트로 띄우고 넣은 값을 그대로 둔다', async () => {
    createFails(400, 'INVALID_INPUT', '입력값을 확인해 주세요.')
    const { router, wrapper } = await open()
    await field(wrapper, '무엇을 가져가나요?').setValue('전기포트')
    await button(wrapper, '공용 짐 추가').trigger('click')
    await flushPromises()
    expect(wrapper.get('[role="status"]').text()).toBe('입력값을 확인해 주세요.')
    expect(field(wrapper, '무엇을 가져가나요?').element.value).toBe('전기포트')
    expect(router.currentRoute.value.fullPath).toBe('/trips/tokyoTrip_42/shared-items/new')
  })

  it('로그인이 끊겼으면 이 화면으로 돌아오게 로그인으로 보낸다', async () => {
    createFails(401, 'UNAUTHENTICATED', '로그인이 필요해요.')
    const { wrapper } = await open()
    await field(wrapper, '무엇을 가져가나요?').setValue('전기포트')
    await button(wrapper, '공용 짐 추가').trigger('click')
    await flushPromises()
    expect(goToLogin).toHaveBeenCalledWith('/trips/tokyoTrip_42/shared-items/new')
  })

  it('NT08 보내는 사이 방에서 나가졌으면 토스트를 띄우고 내 여행으로 보낸다', async () => {
    createFails(404, 'TRIP_NOT_FOUND', '여행방을 찾을 수 없어요.')
    const { router, wrapper } = await open()
    await field(wrapper, '무엇을 가져가나요?').setValue('전기포트')
    await button(wrapper, '공용 짐 추가').trigger('click')
    await flushPromises()
    expect(wrapper.get('[role="status"]').text()).toBe('여행방을 찾을 수 없어요.')
    await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('trips'))
  })

  it('NT08 멤버가 아닌 여행방 주소로 열면 넣기 전에 토스트를 띄우고 내 여행으로 보낸다', async () => {
    server.use(
      http.get('*/api/trips/:tripId', () =>
        HttpResponse.json(
          { code: 'TRIP_NOT_FOUND', message: '여행방을 찾을 수 없어요.' },
          { status: 404 },
        ),
      ),
    )
    const { router, wrapper } = await open()
    expect(wrapper.get('[role="status"]').text()).toBe('여행방을 찾을 수 없어요.')
    await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('trips'))
  })

  it('뒤로를 누르면 보내지 않고 홈으로 돌아간다', async () => {
    const bodies = capturePost()
    const { router, wrapper } = await open()
    await field(wrapper, '무엇을 가져가나요?').setValue('전기포트')
    await wrapper.get('a[aria-label="뒤로"]').trigger('click')
    await flushPromises()
    expect(bodies).toEqual([])
    expect(router.currentRoute.value.fullPath).toBe('/trips/tokyoTrip_42')
  })
})

describe('공용 짐 추가 · 누가 가져갈까요?', () => {
  it('아직 미정을 고른 채 열고 멤버마다 가져갈 공용 짐 수를 보인다', async () => {
    const { wrapper } = await open()
    const group = wrapper.get('[role="radiogroup"]')
    expect(wrapper.get(`#${group.attributes('aria-labelledby')}`).text()).toBe('누가 가져갈까요?')
    expect(assignee(wrapper, '아직 미정').element.checked).toBe(true)
    expect(group.text()).toContain('시온 (나)가져갈 공용 짐 2개')
    expect(group.text()).toContain('민지가져갈 공용 짐 2개')
  })

  it('고른 사람을 담당자로 보낸다', async () => {
    const bodies = capturePost()
    const { wrapper } = await open()
    await field(wrapper, '무엇을 가져가나요?').setValue('전기포트')
    await assignee(wrapper, '하람').setValue(true)
    await button(wrapper, '공용 짐 추가').trigger('click')
    await flushPromises()
    expect(bodies).toEqual([{ category: 'SHARED', name: '전기포트', assigneeMemberId: 2 }])
  })

  // 늦게 나가는 이벤트도 잡는다.
  const settle = () => new Promise((resolve) => setTimeout(resolve, 50))

  it.each([
    { to: '시온', sent: ['item_added', 'self_assigned'] },
    { to: '하람', sent: ['item_added'] },
    { to: '아직 미정', sent: ['item_added'] },
  ])('담당자를 $to(으)로 골라 추가하면 $sent를 센다', async ({ to, sent }) => {
    const events = collectEvents()
    capturePost()
    const { wrapper } = await open()
    await field(wrapper, '무엇을 가져가나요?').setValue('전기포트')
    await assignee(wrapper, to).setValue(true)
    await button(wrapper, '공용 짐 추가').trigger('click')
    await vi.waitFor(() => expect(events).toContain('item_added'))
    await settle()
    expect(events).toEqual(sent)
  })

  it('추가에 실패하면 직접 맡기를 세지 않고, 다시 추가해 성공하면 한 번 센다', async () => {
    const events = collectEvents()
    capturePost()
    server.use(
      http.post(
        '*/api/trips/:tripId/items',
        () => HttpResponse.json({ code: 'INTERNAL_ERROR', message: '오류' }, { status: 500 }),
        { once: true },
      ),
    )
    const { wrapper } = await open()
    await field(wrapper, '무엇을 가져가나요?').setValue('전기포트')
    await assignee(wrapper, '시온').setValue(true)
    await button(wrapper, '공용 짐 추가').trigger('click')
    await vi.waitFor(() => expect(wrapper.get('[role="status"]').text()).not.toBe(''))
    await settle()
    expect(events).toEqual([])
    await button(wrapper, '공용 짐 추가').trigger('click')
    await vi.waitFor(() => expect(events).toContain('self_assigned'))
    await settle()
    expect(events).toEqual(['item_added', 'self_assigned'])
  })

  it.each([
    { from: '시온', to: '하람', sent: ['item_added', 'self_assigned'] },
    { from: '하람', to: '시온', sent: ['item_added'] },
  ])(
    '추가하는 동안 $from에서 $to(으)로 바꾸고 화면을 떠나도 보낸 담당자로 센다',
    async ({ from, to, sent }) => {
      const events = collectEvents()
      const requested = deferred()
      const respond = deferred()
      server.use(
        http.post('*/api/trips/:tripId/items', async () => {
          requested.resolve()
          await respond.promise
          return HttpResponse.json(mockTripHome('tokyoTrip_42').sharedItems[0]!, { status: 201 })
        }),
      )
      const { router, wrapper } = await open()
      await field(wrapper, '무엇을 가져가나요?').setValue('전기포트')
      await assignee(wrapper, from).setValue(true)
      await button(wrapper, '공용 짐 추가').trigger('click')
      await requested.promise
      await assignee(wrapper, to).setValue(true)
      await router.push('/trips')
      await flushPromises()
      expect(events).toEqual([])
      respond.resolve()
      await vi.waitFor(() => expect(events).toContain('item_added'))
      await settle()
      expect(events).toEqual(sent)
    },
  )

  it.each([
    { where: '내 여행', to: '/trips' },
    { where: '같은 방의 내 짐', to: '/trips/tokyoTrip_42/my-items' },
    { where: '다른 방의 홈', to: '/trips/osakaTrip_42' },
    { where: '다른 방의 공용 짐 추가', to: '/trips/osakaTrip_42/shared-items/new' },
  ])('추가하는 동안 $where(으)로 떠나면 응답이 와도 그 화면에 머무른다', async ({ to }) => {
    const events = collectEvents()
    const requested = deferred()
    const respond = deferred()
    const trips: unknown[] = []
    server.use(
      http.post('*/api/trips/:tripId/items', async ({ params }) => {
        trips.push(params.tripId)
        requested.resolve()
        await respond.promise
        return HttpResponse.json(mockTripHome('tokyoTrip_42').sharedItems[0]!, { status: 201 })
      }),
    )
    const { router, wrapper } = await open()
    await field(wrapper, '무엇을 가져가나요?').setValue('전기포트')
    await assignee(wrapper, '시온').setValue(true)
    await button(wrapper, '공용 짐 추가').trigger('click')
    await requested.promise
    await router.push(to)
    await flushPromises()
    respond.resolve()
    await vi.waitFor(() => expect(events).toContain('self_assigned'))
    await settle()
    expect(router.currentRoute.value.fullPath).toBe(to)
    expect(trips).toEqual(['tokyoTrip_42'])
    expect(events).toEqual(['item_added', 'self_assigned'])
  })
})
