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
import { goToLogin } from '@/router/goToLogin'

type ErrorCode = components['schemas']['ErrorCode']
type CreateItemRequest = components['schemas']['CreateItemRequest']

vi.mock('@/router/goToLogin', () => ({ goToLogin: vi.fn<(path: string) => void>() }))

let wrapper: VueWrapper | undefined
afterEach(() => {
  wrapper?.unmount()
  vi.mocked(goToLogin).mockClear()
})

async function open(path = '/trips/42/my-items/new') {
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
    const { router, wrapper } = await open('/trips/42/my-items')
    await wrapper.get('a[aria-label="짐 추가"]').trigger('click')
    await vi.waitFor(() =>
      expect(router.currentRoute.value.fullPath).toBe('/trips/42/my-items/new'),
    )
    await flushPromises()
    expect(field(wrapper, '이름').element.value).toBe('')
    expect(field(wrapper, '수량').element.value).toBe('1')
    expect(field(wrapper, '무게 (1개) kg').element.value).toBe('')
    expect(radio(wrapper, '개인').element.checked).toBe(true)
    expect(['기내', '위탁', '몸에 지님'].some((l) => radio(wrapper, l).element.checked)).toBe(false)
  })

  it('이름만 넣으면 개인 짐으로 보내고 무게와 위치는 서버에 맡긴 뒤 내 짐으로 돌아간다', async () => {
    const bodies = capturePost()
    const { router, wrapper } = await open()
    await field(wrapper, '이름').setValue('  카메라 ')
    await button(wrapper, '추가').trigger('click')
    await flushPromises()
    expect(bodies).toEqual([{ category: 'PERSONAL', name: '카메라', quantity: 1 }])
    expect(router.currentRoute.value.fullPath).toBe('/trips/42/my-items')
  })

  it('NT15 넣은 무게·수량·위치와 필수 분류를 함께 보낸다', async () => {
    const bodies = capturePost()
    const { wrapper } = await open()
    await field(wrapper, '이름').setValue('여행자 보험 증서')
    await field(wrapper, '무게 (1개) kg').setValue('0.05')
    await field(wrapper, '수량').setValue('2')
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
    await field(wrapper, '이름').setValue('카메라')
    await visibility(wrapper).trigger('click')
    await button(wrapper, '추가').trigger('click')
    await flushPromises()
    expect(bodies).toEqual([{ category: 'PERSONAL', name: '카메라', quantity: 1, visible: true }])
  })

  it('필수 짐에는 공개 칸이 없고 켜 두었던 공개도 보내지 않는다', async () => {
    const bodies = capturePost()
    const { wrapper } = await open()
    await field(wrapper, '이름').setValue('여권 사본')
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
    await field(wrapper, '이름').setValue('카메라')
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
    await field(wrapper, '이름').setValue('카메라')
    await button(wrapper, '추가').trigger('click')
    await flushPromises()
    expect(button(wrapper, '추가').attributes('disabled')).toBeDefined()
  })

  it('서버가 입력을 거부하면 문구를 토스트로 띄우고 넣은 값을 그대로 둔다', async () => {
    createFails(400, 'INVALID_INPUT', '입력값을 확인해 주세요.')
    const { router, wrapper } = await open()
    await field(wrapper, '이름').setValue('카메라')
    await button(wrapper, '추가').trigger('click')
    await flushPromises()
    expect(wrapper.get('[role="status"]').text()).toBe('입력값을 확인해 주세요.')
    expect(field(wrapper, '이름').element.value).toBe('카메라')
    expect(router.currentRoute.value.fullPath).toBe('/trips/42/my-items/new')
    expect(button(wrapper, '추가').attributes('disabled')).toBeUndefined()
  })

  it('로그인이 끊겼으면 이 화면으로 돌아오게 로그인으로 보낸다', async () => {
    createFails(401, 'UNAUTHENTICATED', '로그인이 필요해요.')
    const { wrapper } = await open()
    await field(wrapper, '이름').setValue('카메라')
    await button(wrapper, '추가').trigger('click')
    await flushPromises()
    expect(goToLogin).toHaveBeenCalledWith('/trips/42/my-items/new')
  })

  it('NT08 멤버가 아닌 여행방이면 토스트를 띄우고 사이트 입구로 보낸다', async () => {
    createFails(404, 'TRIP_NOT_FOUND', '여행방을 찾을 수 없어요.')
    const { router, wrapper } = await open()
    await field(wrapper, '이름').setValue('카메라')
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
    await field(wrapper, '이름').setValue('카메라')
    await wrapper.get('a[aria-label="뒤로"]').trigger('click')
    await flushPromises()
    expect(bodies).toEqual([])
    expect(router.currentRoute.value.fullPath).toBe('/trips/42/my-items')
  })
})

describe('내 짐 추가 · 예상 무게와 반입 안내', () => {
  it('NT20 합계는 무게 × 수량이다', async () => {
    const { wrapper } = await open()
    await field(wrapper, '무게 (1개) kg').setValue('0.3')
    await field(wrapper, '수량').setValue('2')
    expect(wrapper.text()).toContain('합계 0.6 kg')
  })
})
