import { afterEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import { delay, http, HttpResponse } from 'msw'
import App from '@/App.vue'
import type { components } from '@/api/schema'
import { createAppRouter } from '@/router'
import { mockMyItems, mockTripHome } from '@/mocks/handlers'
import { server } from '@/mocks/server'

type Item = components['schemas']['ItemResponse']
type UpdateItemRequest = components['schemas']['UpdateItemRequest']

vi.mock('@/router/goToLogin', () => ({ goToLogin: vi.fn<(path: string) => void>() }))

let wrapper: VueWrapper | undefined
afterEach(() => wrapper?.unmount())

async function open(path = '/trips/42/shared-items/4') {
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
  return w.findAll('button').find((b) => b.text() === text)
}

/** PATCH 본문을 받아 둔다. */
function capturePatch() {
  const bodies: UpdateItemRequest[] = []
  server.use(
    http.patch('*/api/trips/:tripId/items/:itemId', async ({ request }) => {
      bodies.push((await request.json()) as UpdateItemRequest)
      return HttpResponse.json(mockTripHome(42).sharedItems[3]!)
    }),
  )
  return bodies
}

function patchFails(status: number, body: object) {
  server.use(
    http.patch('*/api/trips/:tripId/items/:itemId', () => HttpResponse.json(body, { status })),
  )
}

describe('공용 짐 수정', () => {
  it('홈의 공용 짐 줄을 누르면 그 짐으로 채운 공용 짐 수정이 열린다', async () => {
    const { router, wrapper } = await open('/trips/42')
    await wrapper
      .findAll('a')
      .find((a) => a.text().includes('헤어드라이어'))!
      .trigger('click')
    await vi.waitFor(() =>
      expect(router.currentRoute.value.fullPath).toBe('/trips/42/shared-items/4'),
    )
    await flushPromises()
    expect(wrapper.get('h1').text()).toBe('공용 짐 수정')
    expect(field(wrapper, '무엇을 가져가나요?').element.value).toBe('헤어드라이어')
    expect(field(wrapper, '무게 (kg)').element.value).toBe('0.6')
    expect(radio(wrapper, '기내').element.checked).toBe(true)
  })

  it('내 짐의 공용 짐 줄을 누르면 공용 짐 수정이 열린다', async () => {
    const { router, wrapper } = await open('/trips/42/my-items')
    const id = mockMyItems().items[0]!.item.id
    await wrapper
      .findAll('a')
      .find((a) => a.text().includes('110V 어댑터'))!
      .trigger('click')
    await vi.waitFor(() =>
      expect(router.currentRoute.value.fullPath).toBe(`/trips/42/shared-items/${id}`),
    )
  })

  it('바꾼 칸만 version과 함께 보내고 홈으로 돌아간다', async () => {
    const bodies = capturePatch()
    const { router, wrapper } = await open()
    await field(wrapper, '무엇을 가져가나요?').setValue('드라이기')
    await radio(wrapper, '위탁').setValue(true)
    await button(wrapper, '저장하기')!.trigger('click')
    await flushPromises()
    expect(bodies).toEqual([{ version: 0, name: '드라이기', location: 'CHECKED' }])
    expect(router.currentRoute.value.fullPath).toBe('/trips/42')
  })

  it('바꾼 것이 없으면 보내지 않고 홈으로 돌아간다', async () => {
    const bodies = capturePatch()
    const { router, wrapper } = await open()
    await button(wrapper, '저장하기')!.trigger('click')
    await flushPromises()
    expect(bodies).toEqual([])
    expect(router.currentRoute.value.fullPath).toBe('/trips/42')
  })

  it('저장하는 동안 저장하기를 잠근다', async () => {
    server.use(
      http.patch('*/api/trips/:tripId/items/:itemId', async () => {
        await delay('infinite')
        return HttpResponse.json({})
      }),
    )
    const { wrapper } = await open()
    await field(wrapper, '무엇을 가져가나요?').setValue('드라이기')
    await button(wrapper, '저장하기')!.trigger('click')
    await flushPromises()
    expect(button(wrapper, '저장하기')!.attributes('disabled')).toBeDefined()
  })

  it('NT16 다른 멤버가 먼저 고쳤으면 토스트를 띄우고 최신 값으로 다시 채운다', async () => {
    const latest: Item = { ...mockTripHome(42).sharedItems[3]!, name: '고데기', version: 3 }
    patchFails(409, {
      code: 'ITEM_VERSION_CONFLICT',
      message: '다른 멤버가 먼저 바꿨어요.',
      latest,
    })
    const { router, wrapper } = await open()
    await field(wrapper, '무엇을 가져가나요?').setValue('드라이기')
    await button(wrapper, '저장하기')!.trigger('click')
    await flushPromises()
    expect(wrapper.get('[role="status"]').text()).toBe('다른 멤버가 먼저 바꿨어요.')
    expect(field(wrapper, '무엇을 가져가나요?').element.value).toBe('고데기')
    expect(router.currentRoute.value.fullPath).toBe('/trips/42/shared-items/4')
  })

  it('그사이 지워진 짐이면 토스트를 띄우고 홈으로 돌아간다', async () => {
    patchFails(404, { code: 'ITEM_NOT_FOUND', message: '짐을 찾을 수 없어요.' })
    const { router, wrapper } = await open()
    await field(wrapper, '무엇을 가져가나요?').setValue('드라이기')
    await button(wrapper, '저장하기')!.trigger('click')
    await flushPromises()
    expect(wrapper.get('[role="status"]').text()).toBe('짐을 찾을 수 없어요.')
    expect(router.currentRoute.value.fullPath).toBe('/trips/42')
  })

  it('홈에 없는 짐 주소로 열면 토스트를 띄우고 홈으로 보낸다', async () => {
    const { router, wrapper } = await open('/trips/42/shared-items/999')
    expect(wrapper.get('[role="status"]').text()).toBe('짐을 찾을 수 없어요.')
    expect(router.currentRoute.value.fullPath).toBe('/trips/42')
  })
})
