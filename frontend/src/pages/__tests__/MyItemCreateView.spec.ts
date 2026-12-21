import { afterEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import { delay, http, HttpResponse } from 'msw'
import App from '@/App.vue'
import type { components } from '@/api/schema'
import { createAppRouter } from '@/router'
import { PREVIEW_DELAY_MS } from '@/composables/useCarriagePreview'
import { mockCarriagePreview, mockMyItems } from '@/mocks/handlers'
import { server } from '@/mocks/server'
import { setStepper, stepperValue } from '@/__tests__/stepper'
import { goToLogin } from '@/router/goToLogin'

type ErrorCode = components['schemas']['ErrorCode']
type CreateItemRequest = components['schemas']['CreateItemRequest']

vi.mock('@/router/goToLogin', () => ({ goToLogin: vi.fn<(path: string) => void>() }))

let wrapper: VueWrapper | undefined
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

function radio(w: VueWrapper, label: string) {
  return w
    .findAll('label')
    .find((l) => l.text() === label)!
    .get<HTMLInputElement>('input')
}

function button(w: VueWrapper, text: string) {
  return w.findAll('button').find((b) => b.text() === text)!
}

function visibility(w: VueWrapper) {
  return w.find('[role="switch"]')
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
  it('내 짐의 추가를 누르면 빈 내 짐 추가 화면이 열린다', async () => {
    const { router, wrapper } = await open('/trips/tokyoTrip_42/my-items')
    await wrapper.get('a[aria-label="짐 추가"]').trigger('click')
    await vi.waitFor(() =>
      expect(router.currentRoute.value.fullPath).toBe('/trips/tokyoTrip_42/my-items/new'),
    )
    await flushPromises()
    expect(field(wrapper, '무엇을 챙기나요?').element.value).toBe('')
    expect(stepperValue(wrapper)).toBe('1')
    expect(field(wrapper, '무게 (1개) kg').element.value).toBe('')
    expect(radio(wrapper, '개인').element.checked).toBe(true)
    expect(
      radio(wrapper, '개인').element.closest('fieldset')?.querySelector('legend')?.textContent,
    ).toBe('어떤 짐인가요?')
    expect(['기내', '위탁', '몸에 지님'].some((l) => radio(wrapper, l).element.checked)).toBe(false)
  })

  it('이름만 넣으면 개인 짐으로 보내고 무게와 위치는 서버에 맡긴 뒤 내 짐으로 돌아간다', async () => {
    const bodies = capturePost()
    const { router, wrapper } = await open()
    await field(wrapper, '무엇을 챙기나요?').setValue('  카메라 ')
    await button(wrapper, '추가').trigger('click')
    await flushPromises()
    expect(bodies).toEqual([{ category: 'PERSONAL', name: '카메라', quantity: 1 }])
    expect(router.currentRoute.value.fullPath).toBe('/trips/tokyoTrip_42/my-items')
  })

  it('NT15 넣은 무게·수량·위치와 필수 분류를 함께 보낸다', async () => {
    const bodies = capturePost()
    const { wrapper } = await open()
    await field(wrapper, '무엇을 챙기나요?').setValue('여행자 보험 증서')
    await field(wrapper, '무게 (1개) kg').setValue('0.05')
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
    await field(wrapper, '무게 (1개) kg').setValue('abc')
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

  it('NT08 멤버가 아닌 여행방이면 토스트를 띄우고 사이트 입구로 보낸다', async () => {
    createFails(404, 'TRIP_NOT_FOUND', '여행방을 찾을 수 없어요.')
    const { router, wrapper } = await open()
    await field(wrapper, '무엇을 챙기나요?').setValue('카메라')
    await button(wrapper, '추가').trigger('click')
    await flushPromises()
    expect(wrapper.get('[role="status"]').text()).toBe('여행방을 찾을 수 없어요.')
    await vi.waitFor(() => expect(router.currentRoute.value.name).not.toBe('my-item-create'))
  })

  it('NT08 멤버가 아닌 여행방 주소로 열면 넣기 전에 토스트를 띄우고 사이트 입구로 보낸다', async () => {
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
    await vi.waitFor(() => expect(router.currentRoute.value.name).not.toBe('my-item-create'))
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

/** 위치 칸 아래 반입 안내. 토스트도 status라 본문 안에서 찾는다. */
function notice(w: VueWrapper) {
  return w.get('main').find('[role="status"]')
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
    await vi.waitFor(() => expect(field(wrapper, '무게 (1개) kg').element.value).toBe('0.2'))
    expect(queries).toEqual([{ name: '보조배터리 10000mAh', quantity: '1' }])
    expect(wrapper.text()).toContain('예상')
    expect(wrapper.text()).toContain('합계 0.2 kg')
    await button(wrapper, '추가').trigger('click')
    await flushPromises()
    expect(bodies).toEqual([{ category: 'PERSONAL', name: '보조배터리 10000mAh', quantity: 1 }])
  })

  it('직접 넣은 무게는 예상 무게로 덮지 않고 보낸다', async () => {
    capturePreview()
    const bodies = capturePost()
    const { wrapper } = await open()
    await field(wrapper, '무게 (1개) kg').setValue('0.3')
    await field(wrapper, '무엇을 챙기나요?').setValue('보조배터리')
    await flushPromises()
    await new Promise((resolve) => setTimeout(resolve, PREVIEW_DELAY_MS + 50))
    await flushPromises()
    expect(field(wrapper, '무게 (1개) kg').element.value).toBe('0.3')
    expect(wrapper.text()).not.toContain('예상')
    await button(wrapper, '추가').trigger('click')
    await flushPromises()
    expect(bodies[0]).toMatchObject({ weightG: 300 })
  })

  it('NT20 합계는 무게 × 수량이다', async () => {
    const { wrapper } = await open()
    await field(wrapper, '무게 (1개) kg').setValue('0.3')
    await setStepper(wrapper, 2)
    expect(wrapper.text()).toContain('합계 0.6 kg')
  })

  it('NT26 금지된 위치를 고르면 서버 문구 상자와 기준일·출처 줄을 보인다', async () => {
    const { wrapper } = await open()
    await field(wrapper, '무엇을 챙기나요?').setValue('보조배터리')
    await vi.waitFor(() => expect(field(wrapper, '무게 (1개) kg').element.value).toBe('0.2'))
    expect(notice(wrapper).text()).toBe('')
    await radio(wrapper, '위탁').setValue(true)
    const box = notice(wrapper)
    expect(box.text()).toContain('위탁 수하물에 넣을 수 없어요')
    expect(box.text()).toContain('기준 2026-12-12 · 출처 (새 탭) · 최종 확인은 항공사에서')
    const source = box.get('a')
    expect(source.text()).toBe('출처 (새 탭)')
    expect(source.attributes('href')).toContain('jejuair.net')
    expect(source.attributes('target')).toBe('_blank')
  })

  it('NT28 규칙에 없는 이름은 위치를 고르면 상자 없이 회색 한 줄로 알린다', async () => {
    const { wrapper } = await open()
    await field(wrapper, '무엇을 챙기나요?').setValue('드론 배터리')
    await radio(wrapper, '기내').setValue(true)
    await vi.waitFor(() =>
      expect(notice(wrapper).text()).toBe(
        '반입 규칙에 없는 짐이에요. 위험한 물건이면 항공사에서 확인해 주세요.',
      ),
    )
    expect(notice(wrapper).find('a').exists()).toBe(false)
  })

  it('반입 안내 자리는 처음부터 두어 처음 뜨는 경고도 낭독기에 알린다', async () => {
    const { wrapper } = await open()
    expect(notice(wrapper).exists()).toBe(true)
    expect(notice(wrapper).text()).toBe('')
  })

  it('이름을 지우면 채웠던 예상 무게와 안내도 지운다', async () => {
    const { wrapper } = await open()
    await field(wrapper, '무엇을 챙기나요?').setValue('보조배터리')
    await radio(wrapper, '위탁').setValue(true)
    await vi.waitFor(() => expect(field(wrapper, '무게 (1개) kg').element.value).toBe('0.2'))
    await field(wrapper, '무엇을 챙기나요?').setValue('')
    expect(field(wrapper, '무게 (1개) kg').element.value).toBe('')
    expect(wrapper.text()).not.toContain('예상')
    expect(notice(wrapper).text()).toBe('')
  })

  it('이름을 바꾸면 새 판정이 오기 전에 앞 이름의 안내를 지운다', async () => {
    const { wrapper } = await open()
    await field(wrapper, '무엇을 챙기나요?').setValue('보조배터리')
    await radio(wrapper, '위탁').setValue(true)
    await vi.waitFor(() => expect(notice(wrapper).text()).not.toBe(''))
    await field(wrapper, '무엇을 챙기나요?').setValue('카메라')
    expect(notice(wrapper).text()).toBe('')
  })

  it('미리보기가 이름을 거부하면 앞 이름의 안내를 지우고 토스트는 띄우지 않는다', async () => {
    const { wrapper } = await open()
    await field(wrapper, '무엇을 챙기나요?').setValue('보조배터리')
    await radio(wrapper, '위탁').setValue(true)
    await vi.waitFor(() => expect(notice(wrapper).text()).not.toBe(''))
    previewFails(400, 'INVALID_INPUT', '짐 이름을 확인해 주세요.')
    await field(wrapper, '무엇을 챙기나요?').setValue('보조배터리<')
    await vi.waitFor(() => expect(notice(wrapper).text()).toBe(''))
    expect(wrapper.text()).not.toContain('짐 이름을 확인해 주세요.')
  })

  it('미리보기가 서버 오류로 실패하면 안내를 지우고 입력을 멈출 때마다 토스트를 띄우지는 않는다', async () => {
    const { wrapper } = await open()
    await field(wrapper, '무엇을 챙기나요?').setValue('보조배터리')
    await radio(wrapper, '위탁').setValue(true)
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

  it('NT08 미리보기에서 멤버가 아닌 여행방이면 토스트를 띄우고 사이트 입구로 보낸다', async () => {
    previewFails(404, 'TRIP_NOT_FOUND', '여행방을 찾을 수 없어요.')
    const { router, wrapper } = await open()
    await field(wrapper, '무엇을 챙기나요?').setValue('보조배터리')
    await vi.waitFor(() => expect(router.currentRoute.value.name).not.toBe('my-item-create'))
    expect(wrapper.text()).toContain('여행방을 찾을 수 없어요.')
  })

  it('검사가 필요 없는 짐은 위치를 골라도 아무것도 보이지 않는다', async () => {
    const { wrapper } = await open()
    await field(wrapper, '무엇을 챙기나요?').setValue('카메라')
    await radio(wrapper, '위탁').setValue(true)
    await vi.waitFor(() => expect(field(wrapper, '무게 (1개) kg').element.value).toBe('0.5'))
    expect(notice(wrapper).text()).toBe('')
  })
})
