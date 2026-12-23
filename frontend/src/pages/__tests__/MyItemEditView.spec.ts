import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import { delay, http, HttpResponse } from 'msw'
import { deferred } from '@/__tests__/deferred'
import App from '@/App.vue'
import type { components } from '@/api/schema'
import { createAppRouter } from '@/router'
import {
  mockCarriagePreview,
  mockItemAnalysis,
  mockItemValidation,
  mockMyItems,
} from '@/mocks/handlers'
import { server } from '@/mocks/server'
import { setStepper, stepperValue } from '@/__tests__/stepper'
import { goToLogin } from '@/router/goToLogin'

type ErrorCode = components['schemas']['ErrorCode']
type UpdateItemRequest = components['schemas']['UpdateItemRequest']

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
    http.post('*/api/trips/:tripId/item-analyses', async ({ request }) => {
      const { rows } = (await request.json()) as components['schemas']['ItemAnalysesRequest']
      return HttpResponse.json({ rows: rows.map(({ name }) => mockItemAnalysis(name)) })
    }),
  ),
)
afterEach(() => {
  wrapper?.unmount()
  vi.mocked(goToLogin).mockClear()
})

/** 201 보조배터리 10000mAh(개인), 101 여권(필수). */
async function open(path = '/trips/tokyoTrip_42/my-items/201') {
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

/** [비슷한 품목 찾기]를 누르고 분석이 끝나기를 기다린다. */
async function find(w: VueWrapper) {
  await button(w, '비슷한 품목 찾기').trigger('click')
  await vi.waitFor(() => expect(w.text()).not.toContain('반입 조건 확인 중…'))
  await flushPromises()
}

/** 보조배터리(201)를 공개로 바꾼 내 짐 응답. */
function personalItemVisible() {
  const response = mockMyItems()
  response.items[5]!.item.visible = true
  server.use(http.get('*/api/trips/:tripId/me/items', () => HttpResponse.json(response)))
}

/** PATCH 본문을 받아 둔다. */
function capturePatch() {
  const bodies: UpdateItemRequest[] = []
  server.use(
    http.patch('*/api/trips/:tripId/items/:itemId', async ({ request }) => {
      bodies.push((await request.json()) as UpdateItemRequest)
      return HttpResponse.json(mockMyItems().items[5]!.item)
    }),
  )
  return bodies
}

function itemFails(
  method: 'patch' | 'delete',
  status: number,
  code: ErrorCode,
  message: string,
  latest?: unknown,
) {
  server.use(
    http[method]('*/api/trips/:tripId/items/:itemId', () =>
      HttpResponse.json({ code, message, latest }, { status }),
    ),
  )
}

/** 위치 칸 아래 반입 안내 자리. 이름 확인 자리가 앞에 있어 마지막 상태 자리를 고른다. */
function notice(w: VueWrapper) {
  const all = w.get('main').findAll('[role="status"]')
  return all[all.length - 1]!
}

describe('내 짐 수정', () => {
  it('내 짐 줄을 누르면 지금 값이 채워진 수정 화면이 열린다', async () => {
    const { router, wrapper } = await open('/trips/tokyoTrip_42/my-items')
    await wrapper
      .findAll('a')
      .find((a) => a.text().includes('보조배터리 10000mAh'))!
      .trigger('click')
    await vi.waitFor(() =>
      expect(router.currentRoute.value.fullPath).toBe('/trips/tokyoTrip_42/my-items/201'),
    )
    await flushPromises()
    expect(field(wrapper, '무엇을 챙기나요?').element.value).toBe('보조배터리 10000mAh')
    expect(stepperValue(wrapper)).toBe('1')
    expect(field(wrapper, '무게 (1개) g').element.value).toBe('200')
    expect(wrapper.text()).not.toContain('어떤 짐인가요?')
    expect(radio(wrapper, '기내').element.checked).toBe(true)
  })

  it('바꾼 칸만 받아 둔 version과 함께 보내고 내 짐으로 돌아간다', async () => {
    const bodies = capturePatch()
    const { router, wrapper } = await open()
    await field(wrapper, '무엇을 챙기나요?').setValue('보조배터리 20000mAh')
    await radio(wrapper, '위탁').setValue(true)
    await button(wrapper, '저장').trigger('click')
    await flushPromises()
    expect(bodies).toEqual([{ version: 0, name: '보조배터리 20000mAh', location: 'CHECKED' }])
    expect(router.currentRoute.value.fullPath).toBe('/trips/tokyoTrip_42/my-items')
  })

  it('무게 칸을 비우고 저장하면 무게를 보내지 않는다', async () => {
    const bodies = capturePatch()
    const { wrapper } = await open()
    await field(wrapper, '무게 (1개) g').setValue('')
    await setStepper(wrapper, 2)
    await button(wrapper, '저장').trigger('click')
    await flushPromises()
    expect(bodies).toEqual([{ version: 0, quantity: 2 }])
  })

  it('넣은 무게를 그램 그대로 보낸다', async () => {
    const bodies = capturePatch()
    const { wrapper } = await open()
    await field(wrapper, '무게 (1개) g').setValue('350')
    await button(wrapper, '저장').trigger('click')
    await flushPromises()
    expect(bodies).toEqual([{ version: 0, weightG: 350 }])
  })

  it('이름이 비었거나 무게가 숫자가 아니면 저장할 수 없다', async () => {
    const { wrapper } = await open()
    await field(wrapper, '무엇을 챙기나요?').setValue('  ')
    expect(wrapper.text()).toContain('이름을 1~20자로 적어 주세요')
    expect(button(wrapper, '저장').attributes('disabled')).toBeDefined()
    await field(wrapper, '무엇을 챙기나요?').setValue('보조배터리')
    await field(wrapper, '무게 (1개) g').setValue('-1')
    expect(button(wrapper, '저장').attributes('disabled')).toBeDefined()
  })

  it('저장하는 동안 저장 버튼을 잠근다', async () => {
    server.use(
      http.patch('*/api/trips/:tripId/items/:itemId', async () => {
        await delay('infinite')
        return HttpResponse.json({})
      }),
    )
    const { wrapper } = await open()
    await setStepper(wrapper, 3)
    await button(wrapper, '저장').trigger('click')
    await flushPromises()
    expect(button(wrapper, '저장').attributes('disabled')).toBeDefined()
  })

  it.each([
    ['NT15a', '101'],
    ['NT15b', '201'],
  ])('%s 수정 화면 %s에는 분류 선택이 없고 수량만 저장한다', async (_, id) => {
    const bodies = capturePatch()
    const { wrapper } = await open('/trips/tokyoTrip_42/my-items/' + id)
    expect(wrapper.findAll('label').map((l) => l.text())).not.toContain('개인')
    expect(wrapper.findAll('label').map((l) => l.text())).not.toContain('필수')
    await setStepper(wrapper, 3)
    await button(wrapper, '저장').trigger('click')
    await flushPromises()
    expect(bodies).toEqual([{ version: 0, quantity: 3 }])
  })

  it('필수 짐에는 이름 변경 안내를 유지하고 분류 전환 안내를 숨긴다', async () => {
    const { wrapper } = await open('/trips/tokyoTrip_42/my-items/101')
    expect(wrapper.text()).toContain('이름을 바꾸면 모두의 목록에서 바뀌어요.')
    expect(wrapper.text()).toContain('수량과 무게는 내 것만 바뀌어요.')
    expect(wrapper.text()).not.toContain('개인으로 바꾸면')
  })

  it('개인 짐에는 필수 짐 안내를 보여 주지 않는다', async () => {
    const { wrapper } = await open()
    expect(wrapper.text()).not.toContain('이름을 바꾸면 모두의 목록에서 바뀌어요.')
    expect(wrapper.text()).not.toContain('개인으로 바꾸면')
  })

  it('개인 짐은 저장된 공개 여부로 공개 칸을 채운다', async () => {
    personalItemVisible()
    const { wrapper } = await open()
    expect(visibility(wrapper).attributes('aria-checked')).toBe('true')
    expect(wrapper.text()).toContain('이름과 무게가 동행자에게 보여요.')
  })

  it('공개만 바꾸면 공개 여부만 version과 함께 보낸다', async () => {
    const bodies = capturePatch()
    const { wrapper } = await open()
    expect(visibility(wrapper).attributes('aria-checked')).toBe('false')
    await visibility(wrapper).trigger('click')
    await button(wrapper, '저장').trigger('click')
    await flushPromises()
    expect(bodies).toEqual([{ version: 0, visible: true }])
  })

  it('개인 짐에는 공개 여부만 바꾸면 확정이 유지된다고 알린다', async () => {
    const { wrapper } = await open()
    expect(wrapper.text()).toContain('공개 여부만 바꾸면 확정은 유지돼요')
  })

  it('필수 짐에는 공개 칸과 확정 유지 안내가 없다', async () => {
    const { wrapper } = await open('/trips/tokyoTrip_42/my-items/101')
    expect(visibility(wrapper).exists()).toBe(false)
    expect(wrapper.text()).not.toContain('공개 여부만 바꾸면 확정은 유지돼요')
  })

  it('충돌하면 최신 공개 여부로 다시 채운다', async () => {
    const latest = { ...mockMyItems().items[5]!.item, visible: true, version: 3 }
    itemFails('patch', 409, 'ITEM_VERSION_CONFLICT', '다른 멤버가 먼저 바꿨어요.', latest)
    const { wrapper } = await open()
    await setStepper(wrapper, 4)
    await button(wrapper, '저장').trigger('click')
    await flushPromises()
    expect(visibility(wrapper).attributes('aria-checked')).toBe('true')
  })

  it('다른 멤버가 먼저 바꿨으면 토스트를 띄우고 최신 값과 version으로 다시 채운다', async () => {
    const latest = { ...mockMyItems().items[5]!.item, name: '보조배터리', quantity: 2, version: 3 }
    itemFails('patch', 409, 'ITEM_VERSION_CONFLICT', '다른 멤버가 먼저 바꿨어요.', latest)
    const { router, wrapper } = await open()
    await setStepper(wrapper, 4)
    await button(wrapper, '저장').trigger('click')
    await flushPromises()
    expect(wrapper.get('[role="status"]').text()).toBe('다른 멤버가 먼저 바꿨어요.')
    expect(field(wrapper, '무엇을 챙기나요?').element.value).toBe('보조배터리')
    expect(stepperValue(wrapper)).toBe('2')
    expect(router.currentRoute.value.fullPath).toBe('/trips/tokyoTrip_42/my-items/201')

    const bodies = capturePatch()
    await setStepper(wrapper, 4)
    await button(wrapper, '저장').trigger('click')
    await flushPromises()
    expect(bodies).toEqual([{ version: 3, quantity: 4 }])
  })

  it('NT16 이미 지워졌거나 고칠 수 없는 짐이면 토스트를 띄우고 내 짐으로 돌아간다', async () => {
    itemFails('patch', 404, 'ITEM_NOT_FOUND', '짐을 찾을 수 없어요.')
    const { router, wrapper } = await open()
    await setStepper(wrapper, 2)
    await button(wrapper, '저장').trigger('click')
    await flushPromises()
    expect(wrapper.get('[role="status"]').text()).toBe('짐을 찾을 수 없어요.')
    expect(router.currentRoute.value.fullPath).toBe('/trips/tokyoTrip_42/my-items')
  })

  it('저장하다 로그인이 끊겼으면 이 화면으로 돌아오게 로그인으로 보낸다', async () => {
    itemFails('patch', 401, 'UNAUTHENTICATED', '로그인이 필요해요.')
    const { wrapper } = await open()
    await setStepper(wrapper, 2)
    await button(wrapper, '저장').trigger('click')
    await flushPromises()
    expect(goToLogin).toHaveBeenCalledWith('/trips/tokyoTrip_42/my-items/201')
  })

  it('내 짐에 없는 짐 주소를 열면 토스트를 띄우고 내 짐으로 돌아간다', async () => {
    const { router, wrapper } = await open('/trips/tokyoTrip_42/my-items/999')
    expect(wrapper.get('[role="status"]').text()).toBe('짐을 찾을 수 없어요.')
    expect(router.currentRoute.value.fullPath).toBe('/trips/tokyoTrip_42/my-items')
  })

  it('뒤로를 누르면 저장하지 않고 내 짐으로 돌아간다', async () => {
    const bodies = capturePatch()
    const { router, wrapper } = await open()
    await setStepper(wrapper, 2)
    await wrapper.get('a[aria-label="뒤로"]').trigger('click')
    await flushPromises()
    expect(bodies).toEqual([])
    expect(router.currentRoute.value.fullPath).toBe('/trips/tokyoTrip_42/my-items')
  })
})

describe('내 짐 삭제', () => {
  function captureDelete() {
    const paths: string[] = []
    server.use(
      http.delete('*/api/trips/:tripId/items/:itemId', ({ request }) => {
        paths.push(new URL(request.url).pathname)
        return new HttpResponse(null, { status: 204 })
      }),
    )
    return paths
  }

  it('개인 짐을 지우기 전에 확정이 풀린다고 묻고, 지우면 내 짐으로 돌아간다', async () => {
    const paths = captureDelete()
    const { router, wrapper } = await open()
    await button(wrapper, '짐 삭제').trigger('click')
    const dialog = wrapper.get('[role="dialog"]')
    expect(dialog.text()).toContain('보조배터리 10000mAh를 지울까요?')
    expect(dialog.text()).toContain('내 짐에서 사라져요. 목록을 확정했다면 확정이 풀려요.')
    await button(wrapper, '지우기').trigger('click')
    await flushPromises()
    expect(paths).toEqual(['/api/trips/tokyoTrip_42/items/201'])
    expect(router.currentRoute.value.fullPath).toBe('/trips/tokyoTrip_42/my-items')
  })

  it('NT15 필수 짐을 지우기 전에 다른 멤버의 체크도 사라진다고 알린다', async () => {
    const { wrapper } = await open('/trips/tokyoTrip_42/my-items/101')
    await button(wrapper, '짐 삭제').trigger('click')
    const dialog = wrapper.get('[role="dialog"]')
    expect(dialog.text()).toContain('여권을 지울까요?')
    expect(dialog.text()).toContain('모두의 필수 목록에서 사라져요.')
    expect(dialog.text()).toContain('다른 멤버가 이미 체크했어도 함께 사라져요.')
  })

  it('취소하면 지우지 않고 수정 화면에 남는다', async () => {
    const paths = captureDelete()
    const { router, wrapper } = await open()
    await button(wrapper, '짐 삭제').trigger('click')
    await button(wrapper, '취소').trigger('click')
    await flushPromises()
    expect(wrapper.find('[role="dialog"]').exists()).toBe(false)
    expect(paths).toEqual([])
    expect(router.currentRoute.value.fullPath).toBe('/trips/tokyoTrip_42/my-items/201')
  })

  it('NT16 이미 지워졌거나 지울 수 없는 짐이면 토스트를 띄우고 내 짐으로 돌아간다', async () => {
    itemFails('delete', 404, 'ITEM_NOT_FOUND', '짐을 찾을 수 없어요.')
    const { router, wrapper } = await open()
    await button(wrapper, '짐 삭제').trigger('click')
    await button(wrapper, '지우기').trigger('click')
    await flushPromises()
    expect(wrapper.get('[role="status"]').text()).toBe('짐을 찾을 수 없어요.')
    expect(router.currentRoute.value.fullPath).toBe('/trips/tokyoTrip_42/my-items')
  })

  it('시트는 제목과 함께 본문을 읽힌다', async () => {
    const { wrapper } = await open('/trips/tokyoTrip_42/my-items/101')
    await button(wrapper, '짐 삭제').trigger('click')
    const dialog = wrapper.get('[role="dialog"]')
    const body = wrapper.get(`#${dialog.attributes('aria-describedby')}`)
    expect(body.text()).toContain('다른 멤버가 이미 체크했어도 함께 사라져요.')
  })

  it('지울 권한이 없으면 문구를 토스트로 띄우고 수정 화면에 남는다', async () => {
    itemFails('delete', 403, 'FORBIDDEN', '권한이 없어요.')
    const { router, wrapper } = await open()
    await button(wrapper, '짐 삭제').trigger('click')
    await button(wrapper, '지우기').trigger('click')
    await flushPromises()
    expect(wrapper.get('[role="status"]').text()).toBe('권한이 없어요.')
    expect(wrapper.find('[role="dialog"]').exists()).toBe(false)
    expect(router.currentRoute.value.fullPath).toBe('/trips/tokyoTrip_42/my-items/201')
  })

  it('시트를 닫으면 포커스를 짐 삭제 버튼으로 돌려준다', async () => {
    const { wrapper } = await open()
    await button(wrapper, '짐 삭제').trigger('click')
    expect(document.activeElement?.textContent?.trim()).toBe('취소')
    await button(wrapper, '취소').trigger('click')
    await flushPromises()
    expect(document.activeElement?.textContent?.trim()).toBe('짐 삭제')
  })

  it('시트가 열린 동안 뒤 화면은 누르거나 옮겨 갈 수 없다', async () => {
    const { wrapper } = await open()
    await button(wrapper, '짐 삭제').trigger('click')
    expect(wrapper.get('main').attributes('inert')).toBeDefined()
    expect(wrapper.get('header').attributes('inert')).toBeDefined()
  })

  it('이름 확인 시트가 열린 동안에도 뒤 화면을 막는다', async () => {
    const { wrapper } = await open()
    await field(wrapper, '무엇을 챙기나요?').setValue('배터리')
    await vi.waitFor(() => expect(wrapper.text()).toContain('확인 필요'))
    await find(wrapper)
    expect(wrapper.find('[role="dialog"]').text()).toContain('이 품목으로 확인')
    expect(wrapper.get('main').find('[role="dialog"]').exists()).toBe(false)
    expect(wrapper.get('main').attributes('inert')).toBeDefined()
    expect(wrapper.get('header').attributes('inert')).toBeDefined()
    await button(wrapper, '취소').trigger('click')
    await flushPromises()
    expect(wrapper.get('main').attributes('inert')).toBeUndefined()
    expect(wrapper.get('header').attributes('inert')).toBeUndefined()
    expect(document.activeElement?.textContent?.trim()).toBe('비슷한 품목 찾기')
  })

  it('지우는 동안은 시트를 닫을 수 없다', async () => {
    server.use(
      http.delete('*/api/trips/:tripId/items/:itemId', async () => {
        await delay('infinite')
        return new HttpResponse(null, { status: 204 })
      }),
    )
    const { wrapper } = await open()
    await button(wrapper, '짐 삭제').trigger('click')
    await button(wrapper, '지우기').trigger('click')
    await button(wrapper, '취소').trigger('click')
    await wrapper.get('[role="dialog"]').trigger('keydown', { key: 'Escape' })
    expect(wrapper.find('[role="dialog"]').exists()).toBe(true)
    expect(button(wrapper, '취소').attributes('disabled')).toBeDefined()
  })
})

describe('내 짐 수정 · 그 밖의 경우', () => {
  it('서버가 입력을 거부하면 문구를 토스트로 띄우고 고치던 값을 그대로 둔다', async () => {
    itemFails('patch', 400, 'INVALID_INPUT', '입력값을 확인해 주세요.')
    const { router, wrapper } = await open()
    await setStepper(wrapper, 5)
    await button(wrapper, '저장').trigger('click')
    await flushPromises()
    expect(wrapper.get('[role="status"]').text()).toBe('입력값을 확인해 주세요.')
    expect(stepperValue(wrapper)).toBe('5')
    expect(router.currentRoute.value.fullPath).toBe('/trips/tokyoTrip_42/my-items/201')
  })

  it('저장하는 동안은 짐 삭제를 누를 수 없다', async () => {
    server.use(
      http.patch('*/api/trips/:tripId/items/:itemId', async () => {
        await delay('infinite')
        return HttpResponse.json({})
      }),
    )
    const { wrapper } = await open()
    await setStepper(wrapper, 3)
    await button(wrapper, '저장').trigger('click')
    expect(button(wrapper, '짐 삭제').attributes('disabled')).toBeDefined()
  })
})

describe('#149 내 짐 편집 대상 전환', () => {
  it('같은 방의 다른 짐을 열면 새 대상의 값으로 채우고 그 짐에 저장한다', async () => {
    const paths: string[] = []
    server.use(
      http.patch('*/api/trips/:tripId/items/:itemId', ({ request }) => {
        paths.push(new URL(request.url).pathname)
        return HttpResponse.json(mockMyItems().items[2]!.item)
      }),
    )
    const { router, wrapper } = await open()
    await field(wrapper, '무엇을 챙기나요?').setValue('저장하지 않은 이름')
    await router.push('/trips/tokyoTrip_42/my-items/101')
    await flushPromises()
    const loadedName = field(wrapper, '무엇을 챙기나요?').element.value

    await field(wrapper, '무엇을 챙기나요?').setValue('새 여권')
    await button(wrapper, '저장').trigger('click')
    await flushPromises()
    expect(paths).toEqual(['/api/trips/tokyoTrip_42/items/101'])
    expect(loadedName).toBe('여권')
  })

  it('같은 짐에 다시 돌아와도 이전 편집 화면의 저장 충돌을 표시하지 않는다', async () => {
    const requested = deferred()
    const respond = deferred()
    server.use(
      http.patch('*/api/trips/tokyoTrip_42/items/201', async () => {
        requested.resolve()
        await respond.promise
        return HttpResponse.json(
          {
            code: 'ITEM_VERSION_CONFLICT',
            message: '이전 화면의 저장 충돌',
            latest: { ...mockMyItems().items[5]!.item, name: '이전 요청의 최신 값' },
          },
          { status: 409 },
        )
      }),
    )
    const { router, wrapper } = await open()
    await field(wrapper, '무엇을 챙기나요?').setValue('이전 입력')
    await button(wrapper, '저장').trigger('click')
    await requested.promise
    await router.push('/trips/osakaTrip_43/my-items/201')
    await router.push('/trips/tokyoTrip_42/my-items/201')
    await flushPromises()
    await field(wrapper, '무엇을 챙기나요?').setValue('현재 입력')

    respond.resolve()
    await flushPromises()

    expect(field(wrapper, '무엇을 챙기나요?').element.value).toBe('현재 입력')
    expect(wrapper.get('[role="status"]').text()).toBe('')
  })
})

describe('내 짐 수정 · 예상 무게와 반입 안내', () => {
  afterEach(() => localStorage.clear())

  /** 반입 미리보기에 간 질의를 모은다. 응답은 기본 가짜 응답과 같다. */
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

  it('NT26 지금 위치의 반입 안내를 보이고, 미리보기의 개수 합계에서 이 짐을 뺀다', async () => {
    const queries = capturePreview()
    const { wrapper } = await open()
    await radio(wrapper, '위탁').setValue(true)
    await vi.waitFor(() => expect(notice(wrapper).text()).toContain('위탁 수하물에 넣을 수 없어요'))
    expect(queries[0]).toEqual({ name: '보조배터리 10000mAh', quantity: '1', excludeItemId: '201' })
  })

  it('예상 무게인 짐은 예상을 붙이고, 이름을 바꿔 예상 무게가 바뀌어도 무게는 보내지 않는다', async () => {
    capturePreview()
    const bodies = capturePatch()
    const { wrapper } = await open()
    expect(wrapper.text()).toContain('예상')
    await field(wrapper, '무엇을 챙기나요?').setValue('운동화')
    await vi.waitFor(() => expect(field(wrapper, '무게 (1개) g').element.value).toBe('500'))
    await button(wrapper, '저장').trigger('click')
    await flushPromises()
    expect(bodies).toEqual([{ version: 0, name: '운동화' }])
  })

  it('예상 무게인 짐의 이름을 규칙에 없는 이름으로 바꾸면 무게 칸을 비우고 무게는 보내지 않는다', async () => {
    capturePreview()
    const bodies = capturePatch()
    const { wrapper } = await open()
    await field(wrapper, '무엇을 챙기나요?').setValue('드론 배터리')
    await vi.waitFor(() => expect(field(wrapper, '무게 (1개) g').element.value).toBe(''))
    await button(wrapper, '저장').trigger('click')
    await flushPromises()
    expect(bodies).toEqual([{ version: 0, name: '드론 배터리' }])
  })

  it('직접 넣은 무게가 있던 짐은 무게 칸을 비워도 예상 무게로 채우지 않는다', async () => {
    const response = mockMyItems()
    Object.assign(response.items[5]!.item, { weightG: 300, weightEstimated: false })
    server.use(http.get('*/api/trips/:tripId/me/items', () => HttpResponse.json(response)))
    const queries = capturePreview()
    const bodies = capturePatch()
    const { wrapper } = await open()
    expect(field(wrapper, '무게 (1개) g').element.value).toBe('300')
    expect(wrapper.text()).not.toContain('예상')
    await field(wrapper, '무게 (1개) g').setValue('')
    await setStepper(wrapper, 2)
    await vi.waitFor(() => expect(queries[queries.length - 1]).toMatchObject({ quantity: '2' }))
    await new Promise((resolve) => setTimeout(resolve, 50))
    await flushPromises()
    expect(field(wrapper, '무게 (1개) g').element.value).toBe('')
    await button(wrapper, '저장').trigger('click')
    await flushPromises()
    expect(bodies).toEqual([{ version: 0, quantity: 2 }])
  })

  it('NT105 사전에 없는 이름으로 고치면 고른 품목으로 미리 보고 이름은 그대로 두고 그 품목으로 저장한다', async () => {
    const queries = capturePreview()
    const bodies = capturePatch()
    const { wrapper } = await open()
    await field(wrapper, '무엇을 챙기나요?').setValue('배터리')
    await vi.waitFor(() => expect(wrapper.text()).toContain('확인 필요'))
    await find(wrapper)
    await button(wrapper, '이 품목으로 확인').trigger('click')
    await vi.waitFor(() => expect(wrapper.text()).toContain('보조배터리로 확인했어요'))
    await vi.waitFor(() =>
      expect(queries[queries.length - 1]).toMatchObject({
        name: '보조배터리',
        excludeItemId: '201',
      }),
    )
    // 예상 무게인 짐이라 고른 품목의 예상 무게를 채우고 보내지 않는다(log 12/22 N05).
    await vi.waitFor(() => expect(field(wrapper, '무게 (1개) g').element.value).toBe('200'))
    expect(wrapper.text()).toContain('예상')
    await button(wrapper, '저장').trigger('click')
    await flushPromises()
    expect(bodies[0]).toMatchObject({ name: '배터리', catalogItemId: 2301 })
    expect(bodies[0]).not.toHaveProperty('weightG')
  })

  /** 이름을 '배터리'로 고치고 이름 확인에서 보조배터리(2301)를 고른다. */
  async function pickBattery(wrapper: VueWrapper) {
    await field(wrapper, '무엇을 챙기나요?').setValue('배터리')
    await vi.waitFor(() => expect(wrapper.text()).toContain('확인 필요'))
    await find(wrapper)
    await button(wrapper, '이 품목으로 확인').trigger('click')
    await vi.waitFor(() => expect(wrapper.text()).toContain('보조배터리로 확인했어요'))
  }

  it('NT105 고른 뒤 이름을 다른 이름으로 고치면 고른 품목 없이 저장한다', async () => {
    const bodies = capturePatch()
    const { wrapper } = await open()
    await pickBattery(wrapper)
    await field(wrapper, '무엇을 챙기나요?').setValue('배터리팩')
    await vi.waitFor(() => expect(wrapper.text()).toContain('확인 필요'))
    await button(wrapper, '저장').trigger('click')
    await flushPromises()
    expect(bodies[0]).toMatchObject({ name: '배터리팩' })
    expect(bodies[0]).not.toHaveProperty('catalogItemId')
  })

  it('고른 품목을 서버가 거부하면 문구를 토스트로 띄우고 고친 값을 그대로 둔다', async () => {
    itemFails('patch', 400, 'INVALID_INPUT', '입력값을 확인해 주세요.')
    const { router, wrapper } = await open()
    await pickBattery(wrapper)
    await button(wrapper, '저장').trigger('click')
    await flushPromises()
    expect(wrapper.text()).toContain('입력값을 확인해 주세요.')
    expect(field(wrapper, '무엇을 챙기나요?').element.value).toBe('배터리')
    expect(wrapper.text()).toContain('보조배터리로 확인했어요')
    expect(router.currentRoute.value.fullPath).toBe('/trips/tokyoTrip_42/my-items/201')
  })

  it('충돌해 최신 값으로 다시 채우면 이름이 같아도 고른 품목을 잊는다', async () => {
    // 다른 멤버가 품목을 고르지 않고 같은 이름으로 고친 짐.
    const latest = {
      ...mockMyItems().items[5]!.item,
      name: '배터리',
      catalogItem: null,
      version: 3,
    }
    itemFails('patch', 409, 'ITEM_VERSION_CONFLICT', '다른 멤버가 먼저 바꿨어요.', latest)
    const { wrapper } = await open()
    await pickBattery(wrapper)
    await button(wrapper, '저장').trigger('click')
    await flushPromises()
    expect(wrapper.text()).toContain('다른 멤버가 먼저 바꿨어요.')
    expect(wrapper.text()).not.toContain('보조배터리로 확인했어요')
    const bodies = capturePatch()
    await setStepper(wrapper, 2)
    await button(wrapper, '저장').trigger('click')
    await flushPromises()
    expect(bodies).toEqual([{ version: 3, quantity: 2 }])
  })

  /** 201을 이름 확인에서 보조배터리(2301)를 골라 '배터리'로 저장한 짐으로 바꾼다. 무게는 그 품목의 예상 무게다. */
  function savedWithPick(more: Partial<components['schemas']['ItemResponse']> = {}) {
    const response = mockMyItems()
    Object.assign(response.items[5]!.item, {
      name: '배터리',
      catalogItem: { catalogItemId: 2301, name: '보조배터리' },
      weightG: 200,
      weightEstimated: true,
      ...more,
    })
    server.use(http.get('*/api/trips/:tripId/me/items', () => HttpResponse.json(response)))
  }

  it('NT105 고른 품목으로 저장한 짐을 열면 그 품목으로 확인한 상태로 연다', async () => {
    savedWithPick()
    const queries = capturePreview()
    const bodies = capturePatch()
    const { wrapper } = await open()
    await vi.waitFor(() => expect(wrapper.text()).toContain('보조배터리로 확인했어요'))
    expect(wrapper.text()).not.toContain('확인 필요')
    await vi.waitFor(() =>
      expect(queries[queries.length - 1]).toMatchObject({ name: '보조배터리' }),
    )
    await vi.waitFor(() => expect(field(wrapper, '무게 (1개) g').element.value).toBe('200'))
    expect(field(wrapper, '무엇을 챙기나요?').element.value).toBe('배터리')
    // 이미 저장된 품목이라 바꾼 칸만 보낸다.
    await setStepper(wrapper, 2)
    await vi.waitFor(() =>
      expect(queries[queries.length - 1]).toEqual({
        name: '보조배터리',
        quantity: '2',
        excludeItemId: '201',
      }),
    )
    await button(wrapper, '저장').trigger('click')
    await flushPromises()
    expect(bodies).toEqual([{ version: 0, quantity: 2 }])
  })

  it.each(['NONE', 'OFF'] as const)(
    'NT106 저장된 짐의 이름을 바꾼 뒤 %s 응답을 받으면 이전 품목 없이 새 이름을 저장한다',
    async (status) => {
      savedWithPick()
      const bodies = capturePatch()
      const requests: unknown[] = []
      server.use(
        http.post('*/api/trips/:tripId/item-analyses', async ({ request }) => {
          requests.push(await request.json())
          const row = {
            ...mockItemAnalysis('드론'),
            status,
            catalogItem: null,
            candidates: [],
            unitWeightG: null,
            weightSource: 'UNKNOWN',
          } satisfies components['schemas']['ItemAnalysis']
          return HttpResponse.json({ rows: [row] })
        }),
      )
      const { wrapper } = await open()
      await vi.waitFor(() => expect(wrapper.text()).toContain('보조배터리로 확인했어요'))
      await field(wrapper, '무엇을 챙기나요?').setValue('드론')
      await vi.waitFor(() => expect(wrapper.text()).toContain('확인 필요'))
      await button(wrapper, '비슷한 품목 찾기').trigger('click')
      await flushPromises()
      await vi.waitFor(() => expect(wrapper.text()).not.toContain('반입 조건 확인 중'))
      expect(requests).toEqual([
        { rows: [{ clientRowId: 'item', name: '드론', quantity: 1, excludeItemId: 201 }] },
      ])
      const noMatch = status === 'NONE'
      expect(wrapper.text().includes('비슷한 품목을 찾지 못했어요.')).toBe(noMatch)
      expect(wrapper.text().includes('비슷한 품목 찾기')).toBe(noMatch)
      if (noMatch) await button(wrapper, '그대로 두기').trigger('click')
      expect(wrapper.text()).toContain('확인 필요')
      await button(wrapper, '저장').trigger('click')
      await flushPromises()
      expect(bodies).toEqual([{ version: 0, name: '드론' }])
    },
  )

  it('NT105 이름만으로 품목을 찾는 짐은 표준명이 달라도 고른 상태로 열지 않는다', async () => {
    const queries = capturePreview()
    const { wrapper } = await open()
    await vi.waitFor(() => expect(queries.length).toBeGreaterThan(0))
    await flushPromises()
    expect(wrapper.text()).not.toContain('보조배터리로 확인했어요')
    expect(queries.every((q) => q.name === '보조배터리 10000mAh')).toBe(true)
  })

  it('NT105 고른 품목으로 저장한 짐의 이름을 고치면 그 품목을 잊는다', async () => {
    savedWithPick()
    capturePreview()
    const bodies = capturePatch()
    const { wrapper } = await open()
    await vi.waitFor(() => expect(wrapper.text()).toContain('보조배터리로 확인했어요'))
    await field(wrapper, '무엇을 챙기나요?').setValue('배터리팩')
    await vi.waitFor(() => expect(wrapper.text()).toContain('확인 필요'))
    expect(wrapper.text()).not.toContain('보조배터리로 확인했어요')
    await button(wrapper, '저장').trigger('click')
    await flushPromises()
    expect(bodies[0]).toMatchObject({ name: '배터리팩' })
    expect(bodies[0]).not.toHaveProperty('catalogItemId')
  })

  it('NT105 충돌의 최신 짐에 고른 품목이 있으면 그 품목으로 확인한 상태로 다시 채운다', async () => {
    const latest = {
      ...mockMyItems().items[5]!.item,
      name: '배터리',
      catalogItem: { catalogItemId: 2301, name: '보조배터리' },
      version: 3,
    }
    itemFails('patch', 409, 'ITEM_VERSION_CONFLICT', '다른 멤버가 먼저 바꿨어요.', latest)
    const { wrapper } = await open()
    await setStepper(wrapper, 2)
    await button(wrapper, '저장').trigger('click')
    await flushPromises()
    expect(wrapper.text()).toContain('다른 멤버가 먼저 바꿨어요.')
    expect(field(wrapper, '무엇을 챙기나요?').element.value).toBe('배터리')
    await vi.waitFor(() => expect(wrapper.text()).toContain('보조배터리로 확인했어요'))
    expect(wrapper.text()).not.toContain('확인 필요')
  })

  it('NT105 미리보기 조건이 그대로인 충돌에서도 최신 짐의 고른 품목으로 다시 채운다', async () => {
    const response = mockMyItems()
    Object.assign(response.items[5]!.item, { name: '배터리', catalogItem: null })
    server.use(http.get('*/api/trips/:tripId/me/items', () => HttpResponse.json(response)))
    const latest = {
      ...response.items[5]!.item,
      catalogItem: { catalogItemId: 2301, name: '보조배터리' },
      version: 3,
    }
    itemFails('patch', 409, 'ITEM_VERSION_CONFLICT', '다른 멤버가 먼저 바꿨어요.', latest)
    const { wrapper } = await open()
    await vi.waitFor(() => expect(wrapper.text()).toContain('확인 필요'))
    await radio(wrapper, '위탁').setValue(true)
    await button(wrapper, '저장').trigger('click')
    await flushPromises()
    expect(wrapper.text()).toContain('다른 멤버가 먼저 바꿨어요.')
    await vi.waitFor(() => expect(wrapper.text()).toContain('보조배터리로 확인했어요'))
  })

  it('NT105 고친 이름을 저장된 이름으로 되돌리면 저장된 품목으로 다시 보인다', async () => {
    savedWithPick()
    capturePreview()
    const { wrapper } = await open()
    await vi.waitFor(() => expect(wrapper.text()).toContain('보조배터리로 확인했어요'))
    await field(wrapper, '무엇을 챙기나요?').setValue('배터리팩')
    await vi.waitFor(() => expect(wrapper.text()).toContain('확인 필요'))
    await field(wrapper, '무엇을 챙기나요?').setValue('배터리')
    await vi.waitFor(() => expect(wrapper.text()).toContain('보조배터리로 확인했어요'))
  })

  it('NT105 고른 품목으로 저장한 짐을 열고 바꾸기를 누르면 바로 찾아 후보를 보인다', async () => {
    savedWithPick()
    const { wrapper } = await open()
    await vi.waitFor(() => expect(wrapper.text()).toContain('보조배터리로 확인했어요'))
    await button(wrapper, '바꾸기').trigger('click')
    await vi.waitFor(() => expect(wrapper.find('[role="dialog"]').exists()).toBe(true))
    expect(wrapper.get('[role="dialog"]').text()).toContain('보조배터리')
  })

  /** 고른 품목으로 저장한 짐을 열어 [바꾸기] → '잘 모르겠어요'로 확인한다. */
  async function unpick(wrapper: VueWrapper) {
    await vi.waitFor(() => expect(wrapper.text()).toContain('보조배터리로 확인했어요'))
    await button(wrapper, '바꾸기').trigger('click')
    await vi.waitFor(() => expect(wrapper.find('[role="dialog"]').exists()).toBe(true))
    await radio(wrapper, '잘 모르겠어요').setValue(true)
    await button(wrapper, '이 품목으로 확인').trigger('click')
    await vi.waitFor(() => expect(wrapper.text()).toContain('비슷한 품목을 찾지 못했어요.'))
  }

  it('고른 품목으로 저장한 짐을 잘 모르겠어요로 바꾸면 품목을 비워 저장한다', async () => {
    savedWithPick()
    const bodies = capturePatch()
    const { wrapper } = await open()
    await unpick(wrapper)
    await button(wrapper, '저장').trigger('click')
    await vi.waitFor(() => expect(bodies).toHaveLength(1))
    expect(bodies[0]).toMatchObject({ version: 0, catalogItemId: null })
    expect(bodies[0]).not.toHaveProperty('name')
  })

  it('품목을 비우면 AI 무게가 없을 때 옛 품목의 예상 무게도 비운다', async () => {
    savedWithPick()
    server.use(
      http.post('*/api/trips/:tripId/item-analyses', async ({ request }) => {
        const { rows } = (await request.json()) as components['schemas']['ItemAnalysesRequest']
        return HttpResponse.json({
          rows: rows.map(({ name }) => ({
            ...mockItemAnalysis(name),
            unitWeightG: null,
            weightSource: 'UNKNOWN',
          })),
        })
      }),
    )
    const { wrapper } = await open()
    await unpick(wrapper)
    await vi.waitFor(() => expect(field(wrapper, '무게 (1개) g').element.value).toBe(''))
  })

  it('품목을 비워도 직접 넣은 무게는 남고 옛 품목의 조건은 확인에 쓰지 않는다', async () => {
    savedWithPick({ weightG: 300, weightEstimated: false, conditions: { batteryWh: 37 } })
    const rows: components['schemas']['ItemValidationRow'][] = []
    server.use(
      http.post('*/api/trips/:tripId/item-validations', async ({ request }) => {
        const body = (await request.json()) as components['schemas']['ItemValidationsRequest']
        rows.push(...body.rows)
        return HttpResponse.json({ rows: body.rows.map(mockItemValidation) })
      }),
    )
    const bodies = capturePatch()
    const { wrapper } = await open()
    await vi.waitFor(() =>
      expect(rows[rows.length - 1]).toMatchObject({ conditions: { batteryWh: 37 } }),
    )
    const before = rows.length
    await unpick(wrapper)
    expect(field(wrapper, '무게 (1개) g').element.value).toBe('300')
    await button(wrapper, '저장').trigger('click')
    await vi.waitFor(() => expect(bodies).toHaveLength(1))
    expect(bodies[0]).toEqual({ version: 0, catalogItemId: null })
    expect(rows.slice(before).every((row) => row.conditions === undefined)).toBe(true)
  })

  it('품목을 비운 뒤 이름을 고치면 이름만 보낸다', async () => {
    savedWithPick()
    const bodies = capturePatch()
    const { wrapper } = await open()
    await unpick(wrapper)
    await field(wrapper, '무엇을 챙기나요?').setValue('배터리팩')
    await vi.waitFor(() => expect(wrapper.text()).toContain('확인 필요'))
    await button(wrapper, '저장').trigger('click')
    await vi.waitFor(() => expect(bodies).toHaveLength(1))
    expect(bodies[0]).toMatchObject({ name: '배터리팩' })
    expect(bodies[0]).not.toHaveProperty('catalogItemId')
  })

  it('NT105 항공편이 없는 방에서는 고른 품목으로 저장한 짐도 이름 확인 없이 연다', async () => {
    savedWithPick()
    const queries: string[] = []
    server.use(
      http.get('*/api/trips/:tripId/me/carriage-preview', ({ request }) => {
        queries.push(new URL(request.url).searchParams.get('name') ?? '')
        return HttpResponse.json({
          catalogMatched: false,
          estimatedWeightG: null,
          restricted: false,
          carriage: null,
        } satisfies components['schemas']['CarriagePreviewResponse'])
      }),
    )
    const { wrapper } = await open()
    await vi.waitFor(() => expect(queries.length).toBeGreaterThan(0))
    await new Promise((resolve) => setTimeout(resolve, 400))
    await flushPromises()
    expect(wrapper.text()).not.toContain('보조배터리로 확인했어요')
    expect(queries.every((name) => name === '배터리')).toBe(true)
  })

  it('NT105 이름 바꾸기에 동의하면 표준명과 고른 품목을 함께 저장한다', async () => {
    const bodies = capturePatch()
    const { wrapper } = await open()
    await field(wrapper, '무엇을 챙기나요?').setValue('배터리')
    await vi.waitFor(() => expect(wrapper.text()).toContain('확인 필요'))
    await find(wrapper)
    await wrapper.get('[role="dialog"] input[type="checkbox"]').setValue(true)
    await button(wrapper, '이 품목으로 확인').trigger('click')
    await flushPromises()
    expect(field(wrapper, '무엇을 챙기나요?').element.value).toBe('보조배터리')
    await button(wrapper, '저장').trigger('click')
    await flushPromises()
    expect(bodies).toEqual([{ version: 0, name: '보조배터리', catalogItemId: 2301 }])
  })

  it('기능이 꺼진 뒤 이름을 고쳐도 찾기 링크를 다시 보이지 않는다', async () => {
    let sent = 0
    server.use(
      http.post('*/api/trips/:tripId/item-analyses', () => {
        sent += 1
        return HttpResponse.json({
          rows: [
            {
              ...mockItemAnalysis('배터리'),
              status: 'OFF',
              candidates: [],
              unitWeightG: null,
              weightSource: 'UNKNOWN',
            },
          ],
        } satisfies components['schemas']['ItemAnalysesResponse'])
      }),
    )
    const { wrapper } = await open()
    await field(wrapper, '무엇을 챙기나요?').setValue('배터리')
    await vi.waitFor(() => expect(wrapper.text()).toContain('확인 필요'))
    await find(wrapper)
    await field(wrapper, '무엇을 챙기나요?').setValue('배터리팩')
    await vi.waitFor(() => expect(wrapper.text()).not.toContain('확인 필요'))
    await vi.waitFor(() => expect(wrapper.text()).toContain('확인 필요'))
    expect(wrapper.findAll('button').some((b) => b.text() === '비슷한 품목 찾기')).toBe(false)
    expect(sent).toBe(1)
  })
})
