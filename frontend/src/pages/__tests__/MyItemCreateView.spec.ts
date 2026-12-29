import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import { delay, http, HttpResponse } from 'msw'
import App from '@/App.vue'
import type { components } from '@/api/schema'
import { createAppRouter } from '@/router'
import { PREVIEW_DELAY_MS } from '@/composables/useCarriagePreview'
import { mockCarriagePreview, mockItemAnalysis, mockMyItems } from '@/mocks/handlers'
import { server } from '@/mocks/server'
import { setStepper, stepperValue } from '@/__tests__/stepper'
import { deferred } from '@/__tests__/deferred'
import { goToLogin } from '@/router/goToLogin'

type ErrorCode = components['schemas']['ErrorCode']
type CreateItemRequest = components['schemas']['CreateItemRequest']

vi.mock('@/router/goToLogin', () => ({ goToLogin: vi.fn<(path: string) => void>() }))

let wrapper: VueWrapper | undefined
// 짐 이름 전송은 허용해 둔다. 자동 분석과 전송 안내는 ItemAnalysis.spec.ts에서 본다.
beforeEach(() =>
  server.use(
    http.get('*/api/me/ai-preferences', () =>
      HttpResponse.json({
        textEnabled: true,
        photoAcknowledged: null,
        noticeVersion: { text: 2, photo: 1 },
        available: { text: true, photo: true },
      } satisfies components['schemas']['AiPreferencesResponse']),
    ),
  ),
)
afterEach(() => {
  wrapper?.unmount()
  vi.mocked(goToLogin).mockClear()
})

async function open(path = '/trips/tokyoTrip_42/my-items/new') {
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

/** 넣을 수 없는 위치는 이름 뒤에 '(넣을 수 없음)'이 붙는다. */
function radio(w: VueWrapper, label: string) {
  return w
    .findAll('label')
    .find((l) => l.text().replace(' (넣을 수 없음)', '') === label)!
    .get<HTMLInputElement>('input')
}

function button(w: VueWrapper, text: string) {
  return w.findAll('button').find((b) => b.text() === text)!
}

function visibility(w: VueWrapper) {
  return w.find('[role="switch"]')
}

const NEEDS_LOCATION = '어디에 넣을지 골라 주세요'

/** 위험 품목이라 비운 위치를 위탁으로 고른다(#803). */
async function pickChecked(w: VueWrapper) {
  await vi.waitFor(() => expect(w.text()).toContain(NEEDS_LOCATION))
  await radio(w, '위탁').setValue(true)
}

/** POST 본문을 받아 둔다. */
function capturePost() {
  const bodies: CreateItemRequest[] = []
  server.use(
    http.post('*/api/trips/:tripId/items', async ({ request }) => {
      bodies.push((await request.json()) as CreateItemRequest)
      return HttpResponse.json(mockMyItems().items[5]!.item, { status: 201 })
    }),
  )
  return bodies
}

function createFails(status: number, code: ErrorCode, message: string) {
  server.use(
    http.post('*/api/trips/:tripId/items', () => HttpResponse.json({ code, message }, { status })),
  )
}

describe('내 짐 추가', () => {
  it.each([
    ['저장', 'SAVE'],
    ['무시', 'DISMISS'],
    ['다음에', 'LATER'],
    ['다시 추천하지 않기', 'EXCLUDE'],
  ])('개인 짐 추가 후 단일 추천에서 %s 결정을 보낸다', async (label, action) => {
    capturePost()
    const requests: unknown[] = []
    server.use(
      http.post('*/api/trips/:tripId/me/item-recommendations', async ({ request }) => {
        requests.push(await request.json())
        if (requests.length === 2)
          return HttpResponse.json(
            { code: 'INVALID_INPUT', message: '이미 처리한 추천이에요.' },
            { status: 400 },
          )
        return HttpResponse.json({
          items: [
            { itemId: 5, name: '카메라', quantity: 1, weightG: null, location: null, tripCount: 3 },
          ],
        } satisfies components['schemas']['ItemRecommendationsResponse'])
      }),
    )
    const { wrapper: w } = await open()
    await field(w, '무엇을 챙기나요?').setValue('카메라')
    await button(w, '추가').trigger('click')
    await vi.waitFor(() => expect(w.text()).toContain('자주 챙기는 짐에 저장할까요?'))
    await button(w, label!).trigger('click')
    await vi.waitFor(() => expect(w.text()).toContain('이미 처리한 추천이에요.'))
    expect(requests).toEqual([{ rows: [] }, { rows: [{ itemId: 5, action }] }])
    expect(w.text()).not.toContain('자주 챙기는 짐에 저장할까요?')
  })

  it('내 짐의 추가를 누르면 빈 내 짐 추가 화면이 열린다', async () => {
    const { router, wrapper } = await open('/trips/tokyoTrip_42/my-items')
    await wrapper.get('a[aria-label="짐 추가"]').trigger('click')
    await vi.waitFor(() =>
      expect(router.currentRoute.value.fullPath).toBe('/trips/tokyoTrip_42/my-items/new'),
    )
    await flushPromises()
    expect(field(wrapper, '무엇을 챙기나요?').element.value).toBe('')
    expect(stepperValue(wrapper)).toBe('1')
    expect(field(wrapper, '무게 (1개) g').element.value).toBe('')
    expect(radio(wrapper, '개인').element.checked).toBe(true)
    expect(
      radio(wrapper, '개인').element.closest('fieldset')?.querySelector('legend')?.textContent,
    ).toBe('어떤 짐인가요?')
    expect(radio(wrapper, '위탁').element.checked).toBe(true)
  })

  it('이름만 넣으면 서버가 허용량과 위험 품목에 따라 기본 위치를 정한다', async () => {
    const bodies = capturePost()
    const { router, wrapper } = await open()
    await field(wrapper, '무엇을 챙기나요?').setValue('  카메라 ')
    await button(wrapper, '추가').trigger('click')
    await flushPromises()
    expect(bodies).toEqual([{ category: 'PERSONAL', name: '카메라', quantity: 1 }])
    expect(router.currentRoute.value.fullPath).toBe('/trips/tokyoTrip_42/my-items')
  })

  it('NT68 위탁 허용량이 0이면 기내로 시작하고 직접 바꿀 수 있다', async () => {
    const mine = mockMyItems()
    mine.baggage!.checkedAllowanceG = 0
    server.use(http.get('*/api/trips/:tripId/me/items', () => HttpResponse.json(mine)))
    const { wrapper } = await open()
    await vi.waitFor(() => expect(radio(wrapper, '기내').element.checked).toBe(true))
    await radio(wrapper, '위탁').setValue(true)
    expect(radio(wrapper, '위탁').element.checked).toBe(true)
  })

  it('NT68 지갑을 적으면 저장될 위치인 몸에 지님을 보이고, 이름을 바꾸면 다시 맞춘다', async () => {
    const bodies = capturePost()
    const { wrapper } = await open()
    expect(radio(wrapper, '위탁').element.checked).toBe(true)
    await field(wrapper, '무엇을 챙기나요?').setValue('지갑')
    await vi.waitFor(() => expect(radio(wrapper, '몸에 지님').element.checked).toBe(true))
    await field(wrapper, '무엇을 챙기나요?').setValue('카메라')
    await vi.waitFor(() => expect(radio(wrapper, '위탁').element.checked).toBe(true))
    await field(wrapper, '무엇을 챙기나요?').setValue('지갑')
    await vi.waitFor(() => expect(radio(wrapper, '몸에 지님').element.checked).toBe(true))
    await button(wrapper, '추가').trigger('click')
    await vi.waitFor(() => expect(bodies).toHaveLength(1))
    expect(bodies[0]).not.toHaveProperty('location')
  })

  it('NT68 직접 고른 위치는 지갑을 적어도 바뀌지 않는다', async () => {
    const bodies = capturePost()
    const { wrapper } = await open()
    await radio(wrapper, '기내').setValue(true)
    const previewed = vi.fn<() => void>()
    server.events.on('response:mocked', ({ request }) => {
      if (request.url.includes('carriage-preview')) previewed()
    })
    await field(wrapper, '무엇을 챙기나요?').setValue('지갑')
    await vi.waitFor(() => expect(previewed).toHaveBeenCalled())
    await flushPromises()
    expect(radio(wrapper, '기내').element.checked).toBe(true)
    await button(wrapper, '추가').trigger('click')
    await vi.waitFor(() => expect(bodies[0]?.location).toBe('CABIN'))
    server.events.removeAllListeners()
  })

  const picked = (w: VueWrapper) =>
    ['기내', '위탁', '몸에 지님'].filter((label) => radio(w, label).element.checked)

  it('NT27 위험 품목을 적으면 위치를 비우고 고르라고 알리며, 그대로 추가하면 미정으로 저장한다', async () => {
    const bodies = capturePost()
    const { wrapper } = await open()
    await field(wrapper, '무엇을 챙기나요?').setValue('보조배터리 10000mAh')
    await vi.waitFor(() => expect(wrapper.text()).toContain(NEEDS_LOCATION))
    expect(picked(wrapper)).toEqual([])
    await button(wrapper, '추가').trigger('click')
    await vi.waitFor(() => expect(button(wrapper, '취소')).toBeDefined())
    await button(wrapper, '취소').trigger('click')
    await button(wrapper, '추가').trigger('click')
    await vi.waitFor(() => expect(bodies).toHaveLength(1))
    expect(bodies[0]).not.toHaveProperty('location')
  })

  it('NT27 위험 품목의 위치를 고르면 안내를 지우고, 이름을 바꿔도 고른 위치를 둔다', async () => {
    const { wrapper } = await open()
    await field(wrapper, '무엇을 챙기나요?').setValue('보조배터리')
    await vi.waitFor(() => expect(wrapper.text()).toContain(NEEDS_LOCATION))
    await radio(wrapper, '기내').setValue(true)
    expect(wrapper.text()).not.toContain(NEEDS_LOCATION)
    await field(wrapper, '무엇을 챙기나요?').setValue('카메라')
    await flushPromises()
    expect(picked(wrapper)).toEqual(['기내'])
  })

  it('NT27 수량을 바꾼 뒤 미리보기가 실패해도 같은 이름이면 위치를 비워 두고, 이름을 바꾸면 잊는다', async () => {
    const { wrapper } = await open()
    await field(wrapper, '무엇을 챙기나요?').setValue('보조배터리')
    await vi.waitFor(() => expect(wrapper.text()).toContain(NEEDS_LOCATION))
    const failed = vi.fn<() => void>()
    server.use(
      http.get('*/api/trips/:tripId/me/carriage-preview', () => {
        failed()
        return HttpResponse.error()
      }),
    )
    await setStepper(wrapper, 2)
    await vi.waitFor(() => expect(failed).toHaveBeenCalled())
    await new Promise((resolve) => setTimeout(resolve, 50))
    expect(picked(wrapper)).toEqual([])
    expect(wrapper.text()).toContain(NEEDS_LOCATION)
    await field(wrapper, '무엇을 챙기나요?').setValue('카메라')
    expect(picked(wrapper)).toEqual(['위탁'])
  })

  it('NT27 위험 품목이 아닌 이름으로 바꾸면 위탁으로 돌아온다', async () => {
    const { wrapper } = await open()
    await field(wrapper, '무엇을 챙기나요?').setValue('보조배터리')
    await vi.waitFor(() => expect(picked(wrapper)).toEqual([]))
    await field(wrapper, '무엇을 챙기나요?').setValue('카메라')
    await vi.waitFor(() => expect(picked(wrapper)).toEqual(['위탁']))
    expect(wrapper.text()).not.toContain(NEEDS_LOCATION)
  })

  it('항공편 없음이면 위험 품목의 위치를 비우되 고르라고 하지 않는다', async () => {
    server.use(
      http.get('*/api/trips/:tripId/me/carriage-preview', () =>
        HttpResponse.json({ ...mockCarriagePreview('보조배터리', 1, {}), carriage: null }),
      ),
    )
    const { wrapper } = await open()
    await field(wrapper, '무엇을 챙기나요?').setValue('보조배터리')
    await vi.waitFor(() => expect(picked(wrapper)).toEqual([]))
    expect(wrapper.text()).not.toContain(NEEDS_LOCATION)
  })

  it('어디에도 넣을 수 없는 품목은 고르라고 하지 않고 금지 안내를 바로 보인다', async () => {
    const { wrapper } = await open()
    await field(wrapper, '무엇을 챙기나요?').setValue('폭죽')
    await vi.waitFor(() => expect(notice(wrapper).text()).toContain('폭발물이라 실을 수 없어요'))
    expect(picked(wrapper)).toEqual([])
    expect(wrapper.text()).not.toContain(NEEDS_LOCATION)
  })

  it('NT68 허용량이 늦게 도착해도 기내에서 위탁으로 바꾼 선택을 보낸다', async () => {
    const wait = deferred()
    const mine = mockMyItems()
    mine.baggage!.checkedAllowanceG = 0
    server.use(
      http.get('*/api/trips/:tripId/me/items', async () => {
        await wait.promise
        return HttpResponse.json(mine)
      }),
    )
    const bodies = capturePost()
    const { wrapper } = await open()
    await radio(wrapper, '기내').setValue(true)
    await radio(wrapper, '위탁').setValue(true)
    wait.resolve()
    await flushPromises()
    expect(radio(wrapper, '위탁').element.checked).toBe(true)
    await field(wrapper, '무엇을 챙기나요?').setValue('카메라')
    await button(wrapper, '추가').trigger('click')
    await vi.waitFor(() => expect(bodies[0]?.location).toBe('CHECKED'))
  })

  it('NT15 넣은 무게·수량·위치와 필수 분류를 함께 보낸다', async () => {
    const bodies = capturePost()
    const { wrapper } = await open()
    await field(wrapper, '무엇을 챙기나요?').setValue('여행자 보험 증서')
    await field(wrapper, '무게 (1개) g').setValue('50')
    await setStepper(wrapper, 2)
    await radio(wrapper, '필수').setValue(true)
    await radio(wrapper, '몸에 지님').setValue(true)
    await button(wrapper, '추가').trigger('click')
    await flushPromises()
    expect(bodies).toEqual([
      {
        category: 'REQUIRED',
        name: '여행자 보험 증서',
        quantity: 2,
        weightG: 50,
        location: 'ON_BODY',
      },
    ])
  })

  it('필수를 고르면 모두의 목록에 생기고 확정이 풀린다고 알린다', async () => {
    const { wrapper } = await open()
    const notice = '필수 짐은 모두의 목록에 생기고, 모두의 확정이 풀려요'
    expect(wrapper.text()).not.toContain(notice)
    await radio(wrapper, '필수').setValue(true)
    expect(wrapper.text()).toContain(notice)
    await radio(wrapper, '개인').setValue(true)
    expect(wrapper.text()).not.toContain(notice)
  })

  it('개인 짐은 비공개로 시작하고 공개를 켜면 설명이 바뀐다', async () => {
    const { wrapper } = await open()
    expect(visibility(wrapper).attributes('aria-checked')).toBe('false')
    expect(wrapper.text()).toContain('동행자에게 공개')
    expect(wrapper.text()).toContain('무게만 비공개 짐 합계에 더해져요.')
    await visibility(wrapper).trigger('click')
    expect(visibility(wrapper).attributes('aria-checked')).toBe('true')
    expect(wrapper.text()).toContain('이름과 무게가 동행자에게 보여요.')
  })

  it('공개를 켜고 추가하면 공개로 보낸다', async () => {
    const bodies = capturePost()
    const { wrapper } = await open()
    await field(wrapper, '무엇을 챙기나요?').setValue('카메라')
    await visibility(wrapper).trigger('click')
    await button(wrapper, '추가').trigger('click')
    await flushPromises()
    expect(bodies).toEqual([{ category: 'PERSONAL', name: '카메라', quantity: 1, visible: true }])
  })

  it('필수 짐에는 공개 칸이 없고 켜 두었던 공개도 보내지 않는다', async () => {
    const bodies = capturePost()
    const { wrapper } = await open()
    await field(wrapper, '무엇을 챙기나요?').setValue('여권 사본')
    await visibility(wrapper).trigger('click')
    await radio(wrapper, '필수').setValue(true)
    expect(visibility(wrapper).exists()).toBe(false)
    await button(wrapper, '추가').trigger('click')
    await flushPromises()
    expect(bodies).toEqual([{ category: 'REQUIRED', name: '여권 사본', quantity: 1 }])
  })

  it('이름이 비었거나 무게가 숫자가 아니면 추가할 수 없다', async () => {
    const { wrapper } = await open()
    expect(button(wrapper, '추가').attributes('disabled')).toBeDefined()
    await field(wrapper, '무엇을 챙기나요?').setValue('카메라')
    expect(button(wrapper, '추가').attributes('disabled')).toBeUndefined()
    await field(wrapper, '무게 (1개) g').setValue('abc')
    expect(button(wrapper, '추가').attributes('disabled')).toBeDefined()
  })

  it('보내는 동안 추가 버튼을 잠근다', async () => {
    server.use(
      http.post('*/api/trips/:tripId/items', async () => {
        await delay('infinite')
        return HttpResponse.json({})
      }),
    )
    const { wrapper } = await open()
    await field(wrapper, '무엇을 챙기나요?').setValue('카메라')
    await button(wrapper, '추가').trigger('click')
    await flushPromises()
    expect(button(wrapper, '추가').attributes('disabled')).toBeDefined()
  })

  it('서버가 입력을 거부하면 문구를 토스트로 띄우고 넣은 값을 그대로 둔다', async () => {
    createFails(400, 'INVALID_INPUT', '입력값을 확인해 주세요.')
    const { router, wrapper } = await open()
    await field(wrapper, '무엇을 챙기나요?').setValue('카메라')
    await button(wrapper, '추가').trigger('click')
    await flushPromises()
    expect(wrapper.get('[role="status"]').text()).toBe('입력값을 확인해 주세요.')
    expect(field(wrapper, '무엇을 챙기나요?').element.value).toBe('카메라')
    expect(router.currentRoute.value.fullPath).toBe('/trips/tokyoTrip_42/my-items/new')
    expect(button(wrapper, '추가').attributes('disabled')).toBeUndefined()
  })

  it('로그인이 끊겼으면 이 화면으로 돌아오게 로그인으로 보낸다', async () => {
    createFails(401, 'UNAUTHENTICATED', '로그인이 필요해요.')
    const { wrapper } = await open()
    await field(wrapper, '무엇을 챙기나요?').setValue('카메라')
    await button(wrapper, '추가').trigger('click')
    await flushPromises()
    expect(goToLogin).toHaveBeenCalledWith('/trips/tokyoTrip_42/my-items/new')
  })

  it('NT08 멤버가 아닌 여행방이면 토스트를 띄우고 내 여행으로 보낸다', async () => {
    createFails(404, 'TRIP_NOT_FOUND', '여행방을 찾을 수 없어요.')
    const { router, wrapper } = await open()
    await field(wrapper, '무엇을 챙기나요?').setValue('카메라')
    await button(wrapper, '추가').trigger('click')
    await flushPromises()
    expect(wrapper.get('[role="status"]').text()).toBe('여행방을 찾을 수 없어요.')
    await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('trips'))
  })

  it('NT08 멤버가 아닌 여행방 주소로 열면 넣기 전에 토스트를 띄우고 내 여행으로 보낸다', async () => {
    server.use(
      http.get('*/api/trips/:tripId/me/items', () =>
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

  it('뒤로를 누르면 보내지 않고 내 짐으로 돌아간다', async () => {
    const bodies = capturePost()
    const { router, wrapper } = await open()
    await field(wrapper, '무엇을 챙기나요?').setValue('카메라')
    await wrapper.get('a[aria-label="뒤로"]').trigger('click')
    await flushPromises()
    expect(bodies).toEqual([])
    expect(router.currentRoute.value.fullPath).toBe('/trips/tokyoTrip_42/my-items')
  })
})

/** 반입 미리보기에 간 이름을 모은다. 응답은 기본 가짜 응답과 같다. */
function capturePreview() {
  const queries: Record<string, string>[] = []
  server.use(
    http.get('*/api/trips/:tripId/me/carriage-preview', ({ request }) => {
      const params = Object.fromEntries(new URL(request.url).searchParams)
      queries.push(params)
      return HttpResponse.json(mockCarriagePreview(params.name ?? ''))
    }),
  )
  return queries
}

/** 위치 칸 아래 반입 안내. 토스트도 status라 본문 안에서 찾고, 이름 칸 아래 이름 확인보다 뒤에 있다. */
function notice(w: VueWrapper) {
  const all = w.get('main').findAll('[role="status"]')
  return all[all.length - 1]!
}

function previewFails(status: number, code: ErrorCode, message: string) {
  server.use(
    http.get('*/api/trips/:tripId/me/carriage-preview', () =>
      HttpResponse.json({ code, message }, { status }),
    ),
  )
}

describe('내 짐 추가 · 예상 무게와 반입 안내', () => {
  it('이름을 넣으면 예상 무게를 채워 예상을 붙이고, 그대로 추가하면 무게는 서버에 맡긴다', async () => {
    const queries = capturePreview()
    const bodies = capturePost()
    const { wrapper } = await open()
    await field(wrapper, '무엇을 챙기나요?').setValue('보조배터리 10000mAh')
    await vi.waitFor(() => expect(field(wrapper, '무게 (1개) g').element.value).toBe('200'))
    expect(queries).toEqual([{ name: '보조배터리 10000mAh', quantity: '1' }])
    expect(wrapper.text()).toContain('예상')
    expect(wrapper.text()).toContain('합계 200 g')
    await pickChecked(wrapper)
    await button(wrapper, '추가').trigger('click')
    await button(wrapper, '나중에 수정').trigger('click')
    await flushPromises()
    expect(bodies).toEqual([
      { category: 'PERSONAL', name: '보조배터리 10000mAh', quantity: 1, location: 'CHECKED' },
    ])
  })

  it('직접 넣은 무게는 예상 무게로 덮지 않고 보낸다', async () => {
    capturePreview()
    const bodies = capturePost()
    const { wrapper } = await open()
    await field(wrapper, '무게 (1개) g').setValue('300')
    await field(wrapper, '무엇을 챙기나요?').setValue('보조배터리')
    await flushPromises()
    await new Promise((resolve) => setTimeout(resolve, PREVIEW_DELAY_MS + 50))
    await flushPromises()
    expect(field(wrapper, '무게 (1개) g').element.value).toBe('300')
    expect(wrapper.text()).not.toContain('예상')
    await pickChecked(wrapper)
    await button(wrapper, '추가').trigger('click')
    await button(wrapper, '나중에 수정').trigger('click')
    await flushPromises()
    expect(bodies[0]).toMatchObject({ weightG: 300 })
  })

  it('NT20 합계는 무게 × 수량이다', async () => {
    const { wrapper } = await open()
    await field(wrapper, '무게 (1개) g').setValue('300')
    await setStepper(wrapper, 2)
    expect(wrapper.text()).toContain('합계 600 g')
  })

  it('NT26 금지된 위탁을 고르면 안내와 기준일·관련 규정 보기를 보인다', async () => {
    const { wrapper } = await open()
    await field(wrapper, '무엇을 챙기나요?').setValue('보조배터리')
    await vi.waitFor(() => expect(field(wrapper, '무게 (1개) g').element.value).toBe('200'))
    await pickChecked(wrapper)
    const box = notice(wrapper)
    expect(box.text()).toContain('위탁 수하물에 넣을 수 없어요')
    expect(box.text().replace(/\s+/g, ' ')).toContain(
      '기준 2026-12-23 · 관련 규정 보기 · 최종 확인은 항공사에서',
    )
  })

  it('NT28 규칙에 없는 이름은 회색 한 줄 대신 이름 칸 아래에 확인 필요를 보인다', async () => {
    const { wrapper } = await open()
    await field(wrapper, '무엇을 챙기나요?').setValue('드론 배터리')
    await radio(wrapper, '기내').setValue(true)
    await vi.waitFor(() =>
      expect(wrapper.text()).toContain('이름만으로는 반입 규칙을 확인할 수 없어요.'),
    )
    expect(notice(wrapper).text()).toBe('')
  })

  it('반입 안내 자리는 처음부터 두어 처음 뜨는 경고도 낭독기에 알린다', async () => {
    const { wrapper } = await open()
    expect(notice(wrapper).exists()).toBe(true)
    expect(notice(wrapper).text()).toBe('')
  })

  it('이름을 지우면 채웠던 예상 무게와 안내도 지운다', async () => {
    const { wrapper } = await open()
    await field(wrapper, '무엇을 챙기나요?').setValue('보조배터리')
    await pickChecked(wrapper)
    await vi.waitFor(() => expect(field(wrapper, '무게 (1개) g').element.value).toBe('200'))
    await field(wrapper, '무엇을 챙기나요?').setValue('')
    expect(field(wrapper, '무게 (1개) g').element.value).toBe('')
    expect(wrapper.text()).not.toContain('예상')
    expect(notice(wrapper).text()).toBe('')
  })

  it('이름을 바꾸면 새 판정이 오기 전에 앞 이름의 안내를 지운다', async () => {
    const { wrapper } = await open()
    await field(wrapper, '무엇을 챙기나요?').setValue('보조배터리')
    await pickChecked(wrapper)
    await vi.waitFor(() => expect(notice(wrapper).text()).not.toBe(''))
    await field(wrapper, '무엇을 챙기나요?').setValue('카메라')
    expect(notice(wrapper).text()).toBe('')
  })

  it('미리보기가 이름을 거부하면 앞 이름의 안내를 지우고 토스트는 띄우지 않는다', async () => {
    const { wrapper } = await open()
    await field(wrapper, '무엇을 챙기나요?').setValue('보조배터리')
    await pickChecked(wrapper)
    await vi.waitFor(() => expect(notice(wrapper).text()).not.toBe(''))
    previewFails(400, 'INVALID_INPUT', '짐 이름을 확인해 주세요.')
    await field(wrapper, '무엇을 챙기나요?').setValue('보조배터리<')
    await vi.waitFor(() => expect(notice(wrapper).text()).toBe(''))
    expect(wrapper.text()).not.toContain('짐 이름을 확인해 주세요.')
  })

  it('미리보기가 서버 오류로 실패하면 안내를 지우고 입력을 멈출 때마다 토스트를 띄우지는 않는다', async () => {
    const { wrapper } = await open()
    await field(wrapper, '무엇을 챙기나요?').setValue('보조배터리')
    await pickChecked(wrapper)
    await vi.waitFor(() => expect(notice(wrapper).text()).not.toBe(''))
    previewFails(500, 'INTERNAL_ERROR', '잠시 뒤 다시 시도해 주세요.')
    await field(wrapper, '무엇을 챙기나요?').setValue('보조배터리 2')
    await vi.waitFor(() => expect(notice(wrapper).text()).toBe(''))
    expect(wrapper.text()).not.toContain('잠시 뒤 다시 시도해 주세요.')
  })

  it('미리보기에서 로그인이 끊겼으면 이 화면으로 돌아오게 로그인으로 보낸다', async () => {
    previewFails(401, 'UNAUTHENTICATED', '다시 로그인해 주세요.')
    const { wrapper } = await open()
    await field(wrapper, '무엇을 챙기나요?').setValue('보조배터리')
    await vi.waitFor(() =>
      expect(goToLogin).toHaveBeenCalledWith('/trips/tokyoTrip_42/my-items/new'),
    )
  })

  it('NT08 미리보기에서 멤버가 아닌 여행방이면 토스트를 띄우고 내 여행으로 보낸다', async () => {
    previewFails(404, 'TRIP_NOT_FOUND', '여행방을 찾을 수 없어요.')
    const { router, wrapper } = await open()
    await field(wrapper, '무엇을 챙기나요?').setValue('보조배터리')
    await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('trips'))
    expect(wrapper.text()).toContain('여행방을 찾을 수 없어요.')
  })

  it('검사가 필요 없는 짐은 위치를 골라도 아무것도 보이지 않는다', async () => {
    const { wrapper } = await open()
    await field(wrapper, '무엇을 챙기나요?').setValue('카메라')
    await radio(wrapper, '위탁').setValue(true)
    await vi.waitFor(() => expect(field(wrapper, '무게 (1개) g').element.value).toBe('500'))
    expect(notice(wrapper).text()).toBe('')
  })
})

type ItemAnalysis = components['schemas']['ItemAnalysis']

/** 분석 요청의 줄을 받아 둔다. 응답은 기본 가짜 응답이고, 정한 칸만 바꾼다. */
function captureAnalysis(patch?: Partial<ItemAnalysis>) {
  const sent: components['schemas']['ItemAnalysisRow'][] = []
  server.use(
    http.post('*/api/trips/:tripId/item-analyses', async ({ request }) => {
      const { rows } = (await request.json()) as components['schemas']['ItemAnalysesRequest']
      sent.push(...rows)
      return HttpResponse.json({ rows: [{ ...mockItemAnalysis(rows[0]!.name), ...patch }] })
    }),
  )
  return sent
}
const NOTHING = {
  candidates: [],
  unitWeightG: null,
  weightSource: 'UNKNOWN',
} satisfies Partial<ItemAnalysis>

/** 이름을 넣고 위치를 골라 이름 확인이 뜰 때까지 기다린다. */
async function unmatched(w: VueWrapper, name: string, location = '위탁') {
  await field(w, '무엇을 챙기나요?').setValue(name)
  await radio(w, location).setValue(true)
  await vi.waitFor(() => expect(w.text()).toContain('확인 필요'))
}

/** 버튼을 누르고 응답을 기다린다. */
async function press(w: VueWrapper, text: string) {
  await button(w, text).trigger('click')
  await vi.waitFor(() => expect(w.text()).not.toContain('반입 조건 확인 중…'))
  await flushPromises()
}

const dialog = (w: VueWrapper) => w.find('[role="dialog"]')

describe('내 짐 추가 · 이름 확인', () => {
  it('NT105 찾기를 누르면 바로 후보를 보이고, 고르면 그 품목으로 위탁 금지를 보이되 이름은 그대로 두고 그 품목으로 저장한다', async () => {
    const sent = captureAnalysis()
    const queries = capturePreview()
    const bodies = capturePost()
    const { wrapper } = await open()
    await unmatched(wrapper, '배터리')
    await press(wrapper, '비슷한 품목 찾기')
    expect(sent).toEqual([{ clientRowId: 'item', name: '배터리', quantity: 1 }])
    expect(dialog(wrapper).get('h2').text()).toBe('어떤 배터리인가요?')
    await press(wrapper, '이 품목으로 확인')
    await pickChecked(wrapper)
    await vi.waitFor(() => expect(wrapper.text()).toContain('위탁에는 넣을 수 없어요'))
    expect(wrapper.text()).toContain('보조배터리로 확인했어요')
    expect(queries[queries.length - 1]).toMatchObject({ name: '보조배터리' })
    expect(field(wrapper, '무엇을 챙기나요?').element.value).toBe('배터리')
    // 고른 품목의 예상 무게를 '예상'으로 채우고, 무게는 보내지 않아 서버가 그 품목의 무게로 저장한다(log 12/22 N05).
    await vi.waitFor(() => expect(field(wrapper, '무게 (1개) g').element.value).toBe('200'))
    expect(wrapper.text()).toContain('예상')
    expect(document.activeElement?.textContent?.trim()).toBe('바꾸기')
    await press(wrapper, '추가')
    await press(wrapper, '나중에 수정')
    expect(bodies[0]).toEqual({
      category: 'PERSONAL',
      name: '배터리',
      quantity: 1,
      location: 'CHECKED',
      catalogItemId: 2301,
    })
  })

  it('NT105 바꾸기를 누르면 후보 시트로 돌아가고 이름 바꾸기에 동의하면 이름을 바꾸고 그 품목으로 저장한다', async () => {
    captureAnalysis()
    const bodies = capturePost()
    const { wrapper } = await open()
    await unmatched(wrapper, '배터리')
    await press(wrapper, '비슷한 품목 찾기')
    await press(wrapper, '이 품목으로 확인')
    await vi.waitFor(() => expect(wrapper.text()).toContain('보조배터리로 확인했어요'))
    await press(wrapper, '바꾸기')
    expect(dialog(wrapper).get('h2').text()).toBe('어떤 배터리인가요?')
    await dialog(wrapper).get('input[type="checkbox"]').setValue(true)
    await press(wrapper, '이 품목으로 확인')
    expect(field(wrapper, '무엇을 챙기나요?').element.value).toBe('보조배터리')
    // 먼저 고른 품목과 같은 이름이라 미리보기를 다시 받지 않아도 예상 무게를 채우고, 포커스는 이름 칸으로 돌아간다.
    await vi.waitFor(() => expect(field(wrapper, '무게 (1개) g').element.value).toBe('200'))
    expect(document.activeElement).toBe(field(wrapper, '무엇을 챙기나요?').element)
    await pickChecked(wrapper)
    await vi.waitFor(() => expect(notice(wrapper).text()).toContain('위탁 수하물에 넣을 수 없어요'))
    expect(wrapper.text()).not.toContain('확인 필요')
    await press(wrapper, '추가')
    await press(wrapper, '나중에 수정')
    expect(bodies[0]).toEqual({
      category: 'PERSONAL',
      name: '보조배터리',
      quantity: 1,
      location: 'CHECKED',
      catalogItemId: 2301,
    })
  })

  it('NT105 고른 뒤 이름을 다른 이름으로 고치면 고른 품목 없이 이름으로 저장한다', async () => {
    captureAnalysis()
    const bodies = capturePost()
    const { wrapper } = await open()
    await unmatched(wrapper, '배터리')
    await press(wrapper, '비슷한 품목 찾기')
    await press(wrapper, '이 품목으로 확인')
    await vi.waitFor(() => expect(wrapper.text()).toContain('보조배터리로 확인했어요'))
    await field(wrapper, '무엇을 챙기나요?').setValue('배터리팩')
    await vi.waitFor(() => expect(wrapper.text()).toContain('확인 필요'))
    await press(wrapper, '추가')
    expect(bodies[0]).toEqual({
      category: 'PERSONAL',
      name: '배터리팩',
      quantity: 1,
    })
  })

  it('NT105 숫자가 있는 이름은 이름 바꾸기를 묻지 않는다', async () => {
    const sent = captureAnalysis()
    const { wrapper } = await open()
    await unmatched(wrapper, '샤오미 배터리 20000mAh')
    await press(wrapper, '비슷한 품목 찾기')
    expect(sent).toHaveLength(1)
    expect(dialog(wrapper).get('h2').text()).toBe('어떤 물건인가요?')
    expect(dialog(wrapper).find('input[type="checkbox"]').exists()).toBe(false)
    await press(wrapper, '이 품목으로 확인')
    await pickChecked(wrapper)
    await vi.waitFor(() => expect(wrapper.text()).toContain('위탁에는 넣을 수 없어요'))
    expect(field(wrapper, '무엇을 챙기나요?').element.value).toBe('샤오미 배터리 20000mAh')
  })

  it('NT106 후보가 없으면 후보 없음을 보이고 그대로 두기로 확인 필요로 돌아간다', async () => {
    captureAnalysis({ ...NOTHING, status: 'NONE' })
    const bodies = capturePost()
    const { wrapper } = await open()
    await unmatched(wrapper, '드론')
    await press(wrapper, '비슷한 품목 찾기')
    expect(dialog(wrapper).exists()).toBe(false)
    expect(wrapper.text()).toContain('비슷한 품목을 찾지 못했어요.')
    await press(wrapper, '그대로 두기')
    expect(wrapper.text()).toContain('이름만으로는 반입 규칙을 확인할 수 없어요.')
    await press(wrapper, '추가')
    expect(bodies[0]).toMatchObject({ name: '드론' })
  })

  it('고른 뒤 바꾸기에서 잘 모르겠어요로 확인하면 고른 품목을 잊고 후보 없음을 보이며 품목 없이 저장한다', async () => {
    captureAnalysis()
    const bodies = capturePost()
    const { wrapper } = await open()
    await unmatched(wrapper, '배터리')
    await press(wrapper, '비슷한 품목 찾기')
    await press(wrapper, '이 품목으로 확인')
    await pickChecked(wrapper)
    await vi.waitFor(() => expect(wrapper.text()).toContain('위탁에는 넣을 수 없어요'))
    await press(wrapper, '바꾸기')
    await radio(wrapper, '잘 모르겠어요').setValue(true)
    await press(wrapper, '이 품목으로 확인')
    await vi.waitFor(() => expect(wrapper.text()).not.toContain('위탁에는 넣을 수 없어요'))
    expect(wrapper.text()).toContain('비슷한 품목을 찾지 못했어요.')
    expect(wrapper.text()).not.toContain('보조배터리로 확인했어요')
    expect(document.activeElement?.textContent?.trim()).toBe('비슷한 품목 찾기')
    await press(wrapper, '추가')
    expect(bodies[0]).not.toHaveProperty('catalogItemId')
  })

  it('고른 품목을 서버가 거부하면 문구를 토스트로 띄우고 넣은 값과 추가 버튼을 그대로 둔다', async () => {
    captureAnalysis()
    createFails(400, 'INVALID_INPUT', '입력값을 확인해 주세요.')
    const { wrapper } = await open()
    await unmatched(wrapper, '배터리')
    await press(wrapper, '비슷한 품목 찾기')
    await press(wrapper, '이 품목으로 확인')
    await vi.waitFor(() => expect(wrapper.text()).toContain('보조배터리로 확인했어요'))
    await press(wrapper, '추가')
    expect(wrapper.text()).toContain('입력값을 확인해 주세요.')
    expect(field(wrapper, '무엇을 챙기나요?').element.value).toBe('배터리')
    expect(wrapper.text()).toContain('보조배터리로 확인했어요')
    expect(button(wrapper, '추가').attributes('disabled')).toBeUndefined()
  })

  it('잘 모르겠어요로 확인하면 후보 없음을 보인다', async () => {
    captureAnalysis()
    const { wrapper } = await open()
    await unmatched(wrapper, '배터리')
    await press(wrapper, '비슷한 품목 찾기')
    await radio(wrapper, '잘 모르겠어요').setValue(true)
    await press(wrapper, '이 품목으로 확인')
    expect(wrapper.text()).toContain('비슷한 품목을 찾지 못했어요.')
  })

  it('이름 확인 시트가 열린 동안 머리글과 본문을 막고, 시트는 본문 밖에 그린다', async () => {
    captureAnalysis()
    const { wrapper } = await open()
    await unmatched(wrapper, '배터리')
    await press(wrapper, '비슷한 품목 찾기')
    expect(dialog(wrapper).text()).toContain('이 품목으로 확인')
    expect(wrapper.get('main').find('[role="dialog"]').exists()).toBe(false)
    expect(wrapper.get('main').attributes('inert')).toBeDefined()
    expect(wrapper.get('header').attributes('inert')).toBeDefined()
    await press(wrapper, '취소')
    expect(dialog(wrapper).exists()).toBe(false)
    expect(wrapper.get('main').attributes('inert')).toBeUndefined()
    expect(wrapper.get('header').attributes('inert')).toBeUndefined()
    expect(document.activeElement?.textContent?.trim()).toBe('비슷한 품목 찾기')
  })

  it('이름 확인 자리는 처음부터 두어 처음 뜨는 확인 필요도 낭독기에 알린다', async () => {
    const { wrapper } = await open()
    const statuses = wrapper.get('main').findAll('[role="status"]')
    expect(statuses).toHaveLength(2)
    const nameStatus = statuses[0]!.element
    expect(nameStatus.textContent?.trim()).toBe('')
    await unmatched(wrapper, '배터리')
    expect(wrapper.get('main').findAll('[role="status"]')[0]!.element).toBe(nameStatus)
    expect(nameStatus.textContent).toContain('확인 필요')
  })

  it('바꾸기로 다시 연 후보 시트는 전에 고른 후보를 골라 둔다', async () => {
    captureAnalysis({
      candidates: [
        { catalogItemId: 2301, name: '보조배터리', unitWeightG: 200 },
        { catalogItemId: 2302, name: '카메라 배터리', unitWeightG: 80 },
      ],
    })
    const { wrapper } = await open()
    await unmatched(wrapper, '배터리')
    await press(wrapper, '비슷한 품목 찾기')
    await radio(wrapper, '카메라 배터리').setValue(true)
    await press(wrapper, '이 품목으로 확인')
    await vi.waitFor(() => expect(wrapper.text()).toContain('카메라 배터리로 확인했어요'))
    await press(wrapper, '바꾸기')
    expect(radio(wrapper, '카메라 배터리').element.checked).toBe(true)
    expect(radio(wrapper, '보조배터리').element.checked).toBe(false)
  })

  it('기능이 꺼져 있으면 찾기 링크를 숨기고 확인 필요만 둔다', async () => {
    captureAnalysis({ ...NOTHING, status: 'OFF' })
    const { wrapper } = await open()
    await unmatched(wrapper, '배터리')
    await press(wrapper, '비슷한 품목 찾기')
    expect(wrapper.text()).toContain('이름만으로는 반입 규칙을 확인할 수 없어요.')
    expect(button(wrapper, '비슷한 품목 찾기')).toBeUndefined()
  })

  it('기능이 꺼져 찾기 링크가 사라지면 포커스를 이름 확인 자리로 옮긴다', async () => {
    captureAnalysis({ ...NOTHING, status: 'OFF' })
    const { wrapper } = await open()
    await unmatched(wrapper, '배터리')
    ;(button(wrapper, '비슷한 품목 찾기').element as HTMLButtonElement).focus()
    await press(wrapper, '비슷한 품목 찾기')
    await vi.waitFor(() =>
      expect(document.activeElement?.closest('[role="status"]')).not.toBeNull(),
    )
    expect(document.activeElement?.textContent).toContain('확인 필요')
  })

  it('찾는 동안 다른 칸으로 옮겼으면 기능이 꺼져도 포커스를 빼앗지 않는다', async () => {
    let answer: (() => void) | undefined
    server.use(
      http.post('*/api/trips/:tripId/item-analyses', async () => {
        await new Promise<void>((resolve) => (answer = resolve))
        return HttpResponse.json({
          rows: [{ ...mockItemAnalysis('배터리'), ...NOTHING, status: 'OFF' }],
        } satisfies components['schemas']['ItemAnalysesResponse'])
      }),
    )
    const { wrapper } = await open()
    await unmatched(wrapper, '배터리')
    await button(wrapper, '비슷한 품목 찾기').trigger('click')
    await vi.waitFor(() => expect(wrapper.text()).toContain('반입 조건 확인 중…'))
    await vi.waitFor(() => expect(answer).toBeDefined())
    const weight = field(wrapper, '무게 (1개) g').element
    weight.focus()
    answer!()
    await vi.waitFor(() => expect(wrapper.text()).not.toContain('반입 조건 확인 중…'))
    await flushPromises()
    expect(document.activeElement).toBe(weight)
  })

  it('기능이 꺼진 뒤 이름을 고쳐도 찾기 링크를 다시 보이지 않는다', async () => {
    const sent = captureAnalysis({ ...NOTHING, status: 'OFF' })
    const { wrapper } = await open()
    await unmatched(wrapper, '배터리')
    await press(wrapper, '비슷한 품목 찾기')
    await field(wrapper, '무엇을 챙기나요?').setValue('배터리팩')
    await vi.waitFor(() => expect(wrapper.text()).not.toContain('확인 필요'))
    await vi.waitFor(() => expect(wrapper.text()).toContain('확인 필요'))
    expect(button(wrapper, '비슷한 품목 찾기')).toBeUndefined()
    expect(sent).toHaveLength(1)
  })

  it('항공편이 없는 방은 이름 확인을 보이지 않는다', async () => {
    server.use(
      http.get('*/api/trips/:tripId/me/carriage-preview', () =>
        HttpResponse.json({ ...mockCarriagePreview('드론'), carriage: null }),
      ),
    )
    const { wrapper } = await open()
    await field(wrapper, '무엇을 챙기나요?').setValue('드론')
    await vi.waitFor(() => expect(field(wrapper, '무게 (1개) g').element.value).toBe(''))
    await new Promise((resolve) => setTimeout(resolve, PREVIEW_DELAY_MS + 50))
    await flushPromises()
    expect(wrapper.text()).not.toContain('확인 필요')
  })
})
