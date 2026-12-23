import { afterEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import { delay, http, HttpResponse } from 'msw'
import { deferred } from '@/__tests__/deferred'
import { collectEvents } from '@/__tests__/collectEvents'
import { configureBeta, setBetaConsent, recordApplication } from '@/utils/betaEvents'
import App from '@/App.vue'
import type { components } from '@/api/schema'
import { PREVIEW_DELAY_MS } from '@/composables/useCarriagePreview'
import { createAppRouter } from '@/router'
import { mockExpenses, mockTripHome } from '@/mocks/handlers'
import { server } from '@/mocks/server'
import { goToLogin } from '@/router/goToLogin'

type Item = components['schemas']['ItemResponse']
type UpdateItemRequest = components['schemas']['UpdateItemRequest']
type TripHomeResponse = components['schemas']['TripHomeResponse']
type ErrorResponse = components['schemas']['ErrorResponse']

vi.mock('@/router/goToLogin', () => ({ goToLogin: vi.fn<(path: string) => void>() }))

let wrapper: VueWrapper | undefined
afterEach(() => wrapper?.unmount())

async function open(path = '/trips/tokyoTrip_42/shared-items/4') {
  const router = createAppRouter(createMemoryHistory())
  wrapper = mount(App, { global: { plugins: [createPinia(), router] }, attachTo: document.body })
  await router.push(path)
  await router.isReady()
  await flushPromises()
  return { router, wrapper }
}

function homeIs(change: (home: TripHomeResponse) => void) {
  const home: TripHomeResponse = mockTripHome('tokyoTrip_42')
  change(home)
  server.use(http.get('*/api/trips/:tripId', () => HttpResponse.json(home)))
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
  return w.findAll('button').find((b) => b.text() === text)
}

/** PATCH 본문을 받아 둔다. */
function capturePatch() {
  const bodies: UpdateItemRequest[] = []
  server.use(
    http.patch('*/api/trips/:tripId/items/:itemId', async ({ request }) => {
      bodies.push((await request.json()) as UpdateItemRequest)
      return HttpResponse.json(mockTripHome('tokyoTrip_42').sharedItems[3]!)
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
  it('예상 무게인 공용 짐은 무게 칸에 예상을 붙이고, 무게를 고치면 뗀다(1122:7344)', async () => {
    const { wrapper } = await open('/trips/tokyoTrip_42/shared-items/1')
    expect(field(wrapper, '무게 g').element.value).toBe('400')
    expect(wrapper.text()).toContain('예상')
    await field(wrapper, '무게 g').setValue('500')
    expect(wrapper.text()).not.toContain('예상')
  })

  it('예상 무게인 공용 짐을 열고 미리보기가 와도 무게와 예상을 그대로 둔다(가짜 응답이 홈과 같은 예상 무게)', async () => {
    const { wrapper } = await open('/trips/tokyoTrip_42/shared-items/1')
    await new Promise((resolve) => setTimeout(resolve, PREVIEW_DELAY_MS + 50))
    await flushPromises()
    expect(field(wrapper, '무게 g').element.value).toBe('400')
    expect(wrapper.text()).toContain('예상')
  })

  it('직접 넣은 무게인 공용 짐은 예상을 붙이지 않는다', async () => {
    const { wrapper } = await open()
    expect(field(wrapper, '무게 g').element.value).toBe('600')
    expect(wrapper.text()).not.toContain('예상')
  })

  it('예상 무게인 공용 짐의 이름을 바꾸면 새 예상 무게로 채우고 무게는 보내지 않는다', async () => {
    const bodies = capturePatch()
    const { wrapper } = await open('/trips/tokyoTrip_42/shared-items/1')
    await field(wrapper, '무엇을 가져가나요?').setValue('카메라')
    await vi.waitFor(() => expect(field(wrapper, '무게 g').element.value).toBe('500'))
    expect(wrapper.text()).toContain('예상')
    await button(wrapper, '저장하기')!.trigger('click')
    await flushPromises()
    expect(bodies).toEqual([{ version: 0, name: '카메라' }])
  })

  it('홈의 공용 짐 줄을 누르면 그 짐으로 채운 공용 짐 수정이 열린다', async () => {
    const { router, wrapper } = await open('/trips/tokyoTrip_42')
    await wrapper
      .findAll('a')
      .find((a) => a.text().includes('헤어드라이어'))!
      .trigger('click')
    await vi.waitFor(() =>
      expect(router.currentRoute.value.fullPath).toBe('/trips/tokyoTrip_42/shared-items/4'),
    )
    await flushPromises()
    expect(wrapper.get('h1').text()).toBe('공용 짐 수정')
    expect(field(wrapper, '무엇을 가져가나요?').element.value).toBe('헤어드라이어')
    expect(field(wrapper, '무게 g').element.value).toBe('600')
    expect(radio(wrapper, '기내').element.checked).toBe(true)
  })

  it('NT15 바꾼 칸만 version과 함께 보내고 홈으로 돌아간다', async () => {
    const bodies = capturePatch()
    const { router, wrapper } = await open()
    await field(wrapper, '무엇을 가져가나요?').setValue('드라이기')
    await radio(wrapper, '위탁').setValue(true)
    await button(wrapper, '저장하기')!.trigger('click')
    await flushPromises()
    expect(bodies).toEqual([{ version: 0, name: '드라이기', location: 'CHECKED' }])
    expect(router.currentRoute.value.fullPath).toBe('/trips/tokyoTrip_42')
  })

  it('바꾼 것이 없으면 보내지 않고 홈으로 돌아간다', async () => {
    const bodies = capturePatch()
    const { router, wrapper } = await open()
    await button(wrapper, '저장하기')!.trigger('click')
    await flushPromises()
    expect(bodies).toEqual([])
    expect(router.currentRoute.value.fullPath).toBe('/trips/tokyoTrip_42')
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

  it('다른 멤버가 먼저 고쳤으면 토스트를 띄우고 최신 값으로 다시 채운다', async () => {
    const latest: Item = {
      ...mockTripHome('tokyoTrip_42').sharedItems[3]!,
      name: '고데기',
      version: 3,
    }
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
    expect(router.currentRoute.value.fullPath).toBe('/trips/tokyoTrip_42/shared-items/4')
  })

  it('그사이 지워진 짐이면 토스트를 띄우고 홈으로 돌아간다', async () => {
    patchFails(404, { code: 'ITEM_NOT_FOUND', message: '짐을 찾을 수 없어요.' })
    const { router, wrapper } = await open()
    await field(wrapper, '무엇을 가져가나요?').setValue('드라이기')
    await button(wrapper, '저장하기')!.trigger('click')
    await flushPromises()
    expect(wrapper.get('[role="status"]').text()).toBe('짐을 찾을 수 없어요.')
    expect(router.currentRoute.value.fullPath).toBe('/trips/tokyoTrip_42')
  })

  it('로그인이 끊겼으면 이 화면으로 돌아오게 로그인으로 보낸다', async () => {
    patchFails(401, { code: 'UNAUTHENTICATED', message: '로그인이 필요해요.' })
    const { wrapper } = await open()
    await field(wrapper, '무엇을 가져가나요?').setValue('드라이기')
    await button(wrapper, '저장하기')!.trigger('click')
    await flushPromises()
    expect(goToLogin).toHaveBeenCalledWith('/trips/tokyoTrip_42/shared-items/4')
  })

  it('홈에 없는 짐 주소로 열면 토스트를 띄우고 홈으로 보낸다', async () => {
    const { router, wrapper } = await open('/trips/tokyoTrip_42/shared-items/999')
    expect(wrapper.get('[role="status"]').text()).toBe('짐을 찾을 수 없어요.')
    expect(router.currentRoute.value.fullPath).toBe('/trips/tokyoTrip_42')
  })
})

describe('내 짐에서 연 공용 짐 수정', () => {
  const fromMyItems = '/trips/tokyoTrip_42/shared-items/3?from=my-items'

  it('내 짐의 공용 짐 줄을 누르면 공용 짐 수정이 열린다', async () => {
    const { router, wrapper } = await open('/trips/tokyoTrip_42/my-items')
    await wrapper
      .findAll('a')
      .find((a) => a.text().includes('110V 어댑터'))!
      .trigger('click')
    await vi.waitFor(() => expect(router.currentRoute.value.fullPath).toBe(fromMyItems))
    await flushPromises()
    expect(field(wrapper, '무엇을 가져가나요?').element.value).toBe('110V 어댑터')
  })

  it('저장하면 내 짐으로 돌아간다', async () => {
    capturePatch()
    const { router, wrapper } = await open(fromMyItems)
    await field(wrapper, '무엇을 가져가나요?').setValue('돼지코')
    await button(wrapper, '저장하기')!.trigger('click')
    await flushPromises()
    expect(router.currentRoute.value.fullPath).toBe('/trips/tokyoTrip_42/my-items')
  })

  it('뒤로는 내 짐으로 간다', async () => {
    const { wrapper } = await open(fromMyItems)
    expect(wrapper.get('a[aria-label="뒤로"]').attributes('href')).toBe(
      '/trips/tokyoTrip_42/my-items',
    )
  })

  it('지우면 내 짐으로 돌아간다', async () => {
    const { router, wrapper } = await open(fromMyItems)
    await button(wrapper, '공용 짐 삭제')!.trigger('click')
    await button(wrapper, '지우기')!.trigger('click')
    await flushPromises()
    expect(router.currentRoute.value.fullPath).toBe('/trips/tokyoTrip_42/my-items')
  })

  it('저장하는 사이 지워진 짐이면 토스트를 띄우고 내 짐으로 돌아간다', async () => {
    patchFails(404, { code: 'ITEM_NOT_FOUND', message: '짐을 찾을 수 없어요.' })
    const { router, wrapper } = await open(fromMyItems)
    await field(wrapper, '무엇을 가져가나요?').setValue('드라이기')
    await button(wrapper, '저장하기')!.trigger('click')
    await flushPromises()
    expect(wrapper.get('[role="status"]').text()).toBe('짐을 찾을 수 없어요.')
    expect(router.currentRoute.value.fullPath).toBe('/trips/tokyoTrip_42/my-items')
  })

  it('짐을 찾을 수 없으면 토스트를 띄우고 내 짐으로 돌아간다', async () => {
    const { router, wrapper } = await open('/trips/tokyoTrip_42/shared-items/999?from=my-items')
    expect(wrapper.get('[role="status"]').text()).toBe('짐을 찾을 수 없어요.')
    expect(router.currentRoute.value.fullPath).toBe('/trips/tokyoTrip_42/my-items')
  })
})

describe('공용 짐 위치 칸', () => {
  it('평소에는 기내와 위탁 두 칸이다', async () => {
    const { wrapper } = await open()
    const place = wrapper
      .findAll('fieldset')
      .find((f) => f.get('legend').text() === '어디에 넣나요?')!
    expect(place.findAll('label').map((l) => l.text())).toEqual(['기내', '위탁'])
  })

  it('지금 위치가 몸에 지님이면 셋째 칸으로 고른 채 보인다', async () => {
    homeIs((home) => {
      home.sharedItems[3]!.location = 'ON_BODY'
    })
    const { wrapper } = await open()
    expect(radio(wrapper, '몸에 지님').element.checked).toBe(true)
    await radio(wrapper, '위탁').setValue(true)
    expect(radio(wrapper, '몸에 지님').element.checked).toBe(false)
  })

  it('몸에 지님 짐을 위탁으로 바꿔 저장하면 위치만 보낸다', async () => {
    homeIs((home) => {
      home.sharedItems[3]!.location = 'ON_BODY'
    })
    const bodies = capturePatch()
    const { wrapper } = await open()
    await radio(wrapper, '위탁').setValue(true)
    await button(wrapper, '저장하기')!.trigger('click')
    await flushPromises()
    expect(bodies).toEqual([{ version: 0, location: 'CHECKED' }])
  })

  it('몸에 지님 짐의 무게만 바꾸면 위치는 보내지 않는다', async () => {
    homeIs((home) => {
      home.sharedItems[3]!.location = 'ON_BODY'
    })
    const bodies = capturePatch()
    const { wrapper } = await open()
    await field(wrapper, '무게 g').setValue('1000')
    await button(wrapper, '저장하기')!.trigger('click')
    await flushPromises()
    expect(bodies).toEqual([{ version: 0, weightG: 1000 }])
  })
})

describe('공용 짐 삭제', () => {
  it('NT15 가져갈 사람이 있으면 시트에 담당자를 알리고, 지우면 홈으로 돌아간다', async () => {
    const deleted: string[] = []
    server.use(
      http.delete('*/api/trips/:tripId/items/:itemId', ({ params }) => {
        deleted.push(String(params.itemId))
        return new HttpResponse(null, { status: 204 })
      }),
    )
    const { router, wrapper } = await open()
    await button(wrapper, '공용 짐 삭제')!.trigger('click')
    const sheet = wrapper.get('[role="dialog"]')
    expect(sheet.text()).toContain('헤어드라이어를 지울까요?')
    expect(sheet.text()).toContain('모두의 목록에서 사라져요. 담당자는 하람이에요.')
    await button(wrapper, '지우기')!.trigger('click')
    await flushPromises()
    expect(deleted).toEqual(['4'])
    expect(router.currentRoute.value.fullPath).toBe('/trips/tokyoTrip_42')
  })

  it('가져갈 사람이 없으면 담당자를 말하지 않는다', async () => {
    const { wrapper } = await open('/trips/tokyoTrip_42/shared-items/1')
    await button(wrapper, '공용 짐 삭제')!.trigger('click')
    const text = wrapper.get('[role="dialog"]').text()
    expect(text).toContain('모두의 목록에서 사라져요.')
    expect(text).not.toContain('담당자')
  })

  it('취소하면 시트를 닫고 공용 짐 삭제 버튼으로 포커스를 돌려준다', async () => {
    const { wrapper } = await open()
    await button(wrapper, '공용 짐 삭제')!.trigger('click')
    await button(wrapper, '취소')!.trigger('click')
    await flushPromises()
    expect(wrapper.find('[role="dialog"]').exists()).toBe(false)
    expect(document.activeElement?.textContent?.trim()).toBe('공용 짐 삭제')
  })

  it('그사이 지워진 짐이면 토스트를 띄우고 홈으로 돌아간다', async () => {
    server.use(
      http.delete('*/api/trips/:tripId/items/:itemId', () =>
        HttpResponse.json(
          { code: 'ITEM_NOT_FOUND', message: '짐을 찾을 수 없어요.' },
          { status: 404 },
        ),
      ),
    )
    const { router, wrapper } = await open()
    await button(wrapper, '공용 짐 삭제')!.trigger('click')
    await button(wrapper, '지우기')!.trigger('click')
    await flushPromises()
    expect(wrapper.find('[role="dialog"]').exists()).toBe(false)
    expect(wrapper.get('[role="status"]').text()).toBe('짐을 찾을 수 없어요.')
    expect(router.currentRoute.value.fullPath).toBe('/trips/tokyoTrip_42')
  })

  it('지울 수 없는 짐이면 서버 문구를 토스트로 띄우고 시트를 닫는다', async () => {
    const message = '구매 지출을 등록한 사람과 방장만 지울 수 있어요.'
    server.use(
      http.delete('*/api/trips/:tripId/items/:itemId', () =>
        HttpResponse.json({ code: 'FORBIDDEN', message }, { status: 403 }),
      ),
    )
    const { router, wrapper } = await open()
    await button(wrapper, '공용 짐 삭제')!.trigger('click')
    await button(wrapper, '지우기')!.trigger('click')
    await flushPromises()
    expect(wrapper.find('[role="dialog"]').exists()).toBe(false)
    expect(wrapper.get('[role="status"]').text()).toBe(message)
    expect(router.currentRoute.value.fullPath).toBe('/trips/tokyoTrip_42/shared-items/4')
  })
})

/**
 * 헤어드라이어(4)에 시온이 산 30,000원 구매 지출(9)을 붙인다.
 * 등록한 사람은 결제자와 다른 하람(2)이다(log 12/02 '구매 금액 입력의 결제자').
 */
function purchased(
  canDelete: boolean,
  expense: () => Response = registeredBy(2),
  change: (item: Item) => Partial<Item> = () => ({}),
  amountWon = 30000,
) {
  homeIs((home) => {
    const item = home.sharedItems[3]!
    home.sharedItems[3] = {
      ...item,
      needsPurchase: true,
      purchaseExpense: {
        expenseId: 9,
        payerName: '시온',
        payerLeft: false,
        payerWithdrawn: false,
        amountWon,
        canDelete,
      },
      ...change(item),
    }
  })
  server.use(http.get('*/api/trips/:tripId/expenses/:expenseId', expense))
}

function registeredBy(memberId: number) {
  return () =>
    HttpResponse.json({
      id: 9,
      title: '헤어드라이어',
      amountWon: 30000,
      payerMemberId: 1,
      shareMemberIds: [1, 2, 3, 4],
      itemId: 4,
      itemName: '헤어드라이어',
      registeredByMemberId: memberId,
      canEdit: false,
      version: 0,
    } satisfies components['schemas']['ExpenseResponse'])
}

describe('공용 짐 수정 · 준비 방법', () => {
  it('지금 표시대로 고른 채 열고, 이미 있어요면 안내를 두지 않는다', async () => {
    const { wrapper } = await open()
    expect(radio(wrapper, '이미 있어요').element.checked).toBe(true)
    expect(wrapper.text()).not.toContain('새로 사야 하는 짐으로 표시돼요.')
  })

  it('NT62 담당자가 아니어도 새로 사야 해요를 골라 저장하면 표시만 보낸다', async () => {
    const bodies = capturePatch()
    const { router, wrapper } = await open()
    await radio(wrapper, '새로 사야 해요').setValue(true)
    expect(wrapper.text()).toContain('산 사람이 실제 금액을 넣으면 구매 지출로 등록돼요.')
    await button(wrapper, '저장하기')!.trigger('click')
    await flushPromises()
    expect(bodies).toEqual([{ version: 0, needsPurchase: true }])
    expect(router.currentRoute.value.fullPath).toBe('/trips/tokyoTrip_42')
  })

  it('NT62 표시를 해제해 저장하면 false를 보낸다', async () => {
    homeIs((home) => (home.sharedItems[3]!.needsPurchase = true))
    const bodies = capturePatch()
    const { wrapper } = await open()
    expect(radio(wrapper, '새로 사야 해요').element.checked).toBe(true)
    await radio(wrapper, '이미 있어요').setValue(true)
    await button(wrapper, '저장하기')!.trigger('click')
    await flushPromises()
    expect(bodies).toEqual([{ version: 0, needsPurchase: false }])
  })

  it('NT63 그사이 구매 지출이 생겼으면 토스트를 띄우고 다시 불러 지출 있음으로 바꾼다', async () => {
    patchFails(409, {
      code: 'PURCHASE_EXPENSE_EXISTS',
      message: '이미 구매 지출이 있어요. 지출을 지우면 바꿀 수 있어요.',
    })
    homeIs((home) => (home.sharedItems[3]!.needsPurchase = true))
    const { router, wrapper } = await open()
    await radio(wrapper, '이미 있어요').setValue(true)
    purchased(true)
    await button(wrapper, '저장하기')!.trigger('click')
    await flushPromises()
    expect(wrapper.get('[role="status"]').text()).toBe(
      '이미 구매 지출이 있어요. 지출을 지우면 바꿀 수 있어요.',
    )
    expect(wrapper.text()).toContain('시온 님이 30,000원에 샀어요.')
    expect(radio(wrapper, '새로 사야 해요').element.checked).toBe(true)
    expect(router.currentRoute.value.fullPath).toBe('/trips/tokyoTrip_42/shared-items/4')
  })
  it('NT63 다시 불러 지출 있음으로 바꿀 때 그사이 바뀐 다른 칸도 최신 값으로 채워 덮어쓰지 않는다', async () => {
    patchFails(409, {
      code: 'PURCHASE_EXPENSE_EXISTS',
      message: '이미 구매 지출이 있어요. 지출을 지우면 바꿀 수 있어요.',
    })
    homeIs((home) => (home.sharedItems[3]!.needsPurchase = true))
    const { wrapper } = await open()
    await radio(wrapper, '이미 있어요').setValue(true)
    homeIs((home) => {
      home.sharedItems[3] = {
        ...home.sharedItems[3]!,
        name: '드라이기',
        version: 2,
        needsPurchase: true,
        purchaseExpense: {
          expenseId: 9,
          payerName: '시온',
          payerLeft: false,
          payerWithdrawn: false,
          amountWon: 30000,
          canDelete: true,
        },
      }
    })
    await button(wrapper, '저장하기')!.trigger('click')
    await flushPromises()
    expect(field(wrapper, '무엇을 가져가나요?').element.value).toBe('드라이기')
    const bodies = capturePatch()
    await button(wrapper, '저장하기')!.trigger('click')
    await flushPromises()
    expect(bodies).toEqual([])
  })

  it('다시 불러오는 동안 저장하기를 잠그고, 다시 부르기에 실패하면 고른 값을 그대로 둔다', async () => {
    patchFails(409, {
      code: 'PURCHASE_EXPENSE_EXISTS',
      message: '이미 구매 지출이 있어요. 지출을 지우면 바꿀 수 있어요.',
    })
    const { wrapper } = await open()
    await radio(wrapper, '새로 사야 해요').setValue(true)
    const answer = deferred()
    server.use(
      http.get('*/api/trips/:tripId', async () => {
        await answer.promise
        return HttpResponse.json(null, { status: 500 })
      }),
    )
    await button(wrapper, '저장하기')!.trigger('click')
    await flushPromises()
    expect(button(wrapper, '저장하기')!.attributes('disabled')).toBeDefined()
    answer.resolve()
    await flushPromises()
    expect(button(wrapper, '저장하기')!.attributes('disabled')).toBeUndefined()
    expect(radio(wrapper, '새로 사야 해요').element.checked).toBe(true)
  })

  it('다시 불렀는데 그사이 짐이 지워졌으면 토스트를 띄우고 홈으로 돌아간다', async () => {
    patchFails(409, {
      code: 'PURCHASE_EXPENSE_EXISTS',
      message: '이미 구매 지출이 있어요. 지출을 지우면 바꿀 수 있어요.',
    })
    const { router, wrapper } = await open()
    await radio(wrapper, '새로 사야 해요').setValue(true)
    homeIs((home) => home.sharedItems.splice(3, 1))
    await button(wrapper, '저장하기')!.trigger('click')
    await flushPromises()
    expect(wrapper.get('[role="status"]').text()).toBe('짐을 찾을 수 없어요.')
    expect(router.currentRoute.value.fullPath).toBe('/trips/tokyoTrip_42')
  })
})

describe('공용 짐 수정 · 구매 지출 있음', () => {
  it('S22 산 사람이 나갔으면 이름 옆에 나감을 보인다', async () => {
    purchased(true, registeredBy(2), () => ({
      purchaseExpense: {
        expenseId: 9,
        payerName: '시온',
        payerLeft: true,
        payerWithdrawn: false,
        amountWon: 30000,
        canDelete: true,
      },
    }))
    const { wrapper } = await open()
    const fact = wrapper.findAll('p').find((p) => p.text().includes('원에 샀어요.'))!
    expect(fact.text().replace(/\s+/g, ' ')).toBe('시온 나감 님이 30,000원에 샀어요.')
  })

  it('등록자·방장에게는 산 사람과 금액, 바꿀 수 없는 이유를 보인다', async () => {
    purchased(true)
    const { wrapper } = await open()
    expect(wrapper.text()).toContain('시온 님이 30,000원에 샀어요.')
    expect(wrapper.text()).toContain('구매 지출이 있어서 준비 방법은 바꿀 수 없어요.')
    expect(wrapper.text()).toContain('지출을 지우면 바꿀 수 있어요.')
    expect(radio(wrapper, '새로 사야 해요').element.matches(':disabled')).toBe(true)
    expect(radio(wrapper, '이미 있어요').element.matches(':disabled')).toBe(true)
    const fieldset = wrapper.findAll('fieldset').find((f) => f.text().includes('준비 방법'))!
    const reason = wrapper.get(`#${fieldset.attributes('aria-describedby')}`)
    expect(reason.text()).toContain('구매 지출이 있어서 준비 방법은 바꿀 수 없어요.')
  })

  it('준비 방법 말고 다른 칸은 고쳐 저장할 수 있고 표시는 보내지 않는다', async () => {
    purchased(true)
    const bodies = capturePatch()
    const { wrapper } = await open()
    await field(wrapper, '무엇을 가져가나요?').setValue('드라이기')
    await button(wrapper, '저장하기')!.trigger('click')
    await flushPromises()
    expect(bodies).toEqual([{ version: 0, name: '드라이기' }])
  })

  it('NT49 다른 멤버에게는 공용 짐 삭제를 잠그고 등록한 사람을 알린다', async () => {
    purchased(false)
    const { wrapper } = await open()
    const remove = button(wrapper, '공용 짐 삭제')!
    expect(remove.attributes('disabled')).toBeDefined()
    const reason = wrapper.get(`#${remove.attributes('aria-describedby')}`)
    expect(reason.text()).toContain('구매 지출이 있어서 이 짐은 지울 수 없어요.')
    expect(reason.text()).toContain('지우려면 하람 님이나 방장에게 말해 주세요.')
  })

  it.each([
    ['탈퇴한 멤버', '탈퇴한 멤버가 30,000원에 샀어요.'],
    ['탈퇴한 멤버 1', '탈퇴한 멤버 1이 30,000원에 샀어요.'],
    ['탈퇴한 멤버 2', '탈퇴한 멤버 2가 30,000원에 샀어요.'],
  ])("산 사람이 '%s'면 '님'과 '나감' 없이 알린다", async (payerName, sentence) => {
    purchased(false, registeredBy(2), () => ({
      purchaseExpense: {
        expenseId: 9,
        payerName,
        payerLeft: true,
        payerWithdrawn: true,
        amountWon: 30000,
        canDelete: false,
      },
    }))
    const { wrapper } = await open()
    expect(wrapper.text().replace(/\s+/g, ' ')).toContain(sentence)
    expect(wrapper.text()).not.toContain('나감')
  })

  it.each([
    ['탈퇴했으면 방장에게만', { left: true, withdrawn: true }, '지우려면 방장에게 말해 주세요.'],
    [
      '나갔으면 등록한 사람이나 방장에게',
      { left: true, withdrawn: false },
      '지우려면 등록한 사람이나 방장에게 말해 주세요.',
    ],
  ])('등록한 사람이 %s 말하라고 안내한다', async (_name, state, sentence) => {
    purchased(false, registeredBy(9))
    const base = mockExpenses()
    server.use(
      http.get('*/api/trips/:tripId/expenses', () =>
        HttpResponse.json({
          ...base,
          members: [...base.members, { memberId: 9, name: '옛 멤버', ...state }],
        } satisfies components['schemas']['ExpenseListResponse']),
      ),
    )
    const { wrapper } = await open()
    await vi.waitFor(() => expect(wrapper.text()).toContain(sentence))
  })

  it.each([
    ['경비에도 없으면', () => HttpResponse.json(mockExpenses())],
    ['경비를 부르지 못하면', () => HttpResponse.json(null, { status: 500 })],
  ])('등록한 사람이 방을 떠났고 %s 방장에게만 말하라고 안내한다', async (_name, expenses) => {
    purchased(false, registeredBy(9))
    server.use(http.get('*/api/trips/:tripId/expenses', expenses))
    const { wrapper } = await open()
    await vi.waitFor(() => expect(wrapper.text()).toContain('지우려면 방장에게 말해 주세요.'))
  })

  it('등록한 사람을 불러오지 못하면 이름 없이 알린다', async () => {
    purchased(false, () => HttpResponse.json(null, { status: 500 }))
    const { wrapper } = await open()
    expect(wrapper.text()).toContain('지우려면 등록한 사람이나 방장에게 말해 주세요.')
  })

  it('연결이 끊겨 등록한 사람을 못 부르면 토스트 없이 이름 없이 알린다', async () => {
    purchased(false, () => HttpResponse.error())
    const { wrapper } = await open()
    expect(wrapper.text()).toContain('지우려면 등록한 사람이나 방장에게 말해 주세요.')
    expect(
      wrapper.find('[role="status"]').exists() && wrapper.get('[role="status"]').text(),
    ).toBeFalsy()
  })

  it('등록한 사람을 불러오는 동안은 안내를 비우고 삭제를 잠근다', async () => {
    const answer = deferred()
    purchased(true)
    server.use(
      http.get('*/api/trips/:tripId/expenses/:expenseId', async () => {
        await answer.promise
        return registeredBy(2)()
      }),
    )
    const { wrapper } = await open()
    expect(button(wrapper, '공용 짐 삭제')!.attributes('disabled')).toBeDefined()
    answer.resolve()
    await flushPromises()
    expect(button(wrapper, '공용 짐 삭제')!.attributes('disabled')).toBeUndefined()
  })

  it('다른 멤버도 등록한 사람을 불러온 뒤에 안내를 보인다', async () => {
    const answer = deferred()
    purchased(false)
    server.use(
      http.get('*/api/trips/:tripId/expenses/:expenseId', async () => {
        await answer.promise
        return registeredBy(2)()
      }),
    )
    const { wrapper } = await open()
    expect(wrapper.text()).not.toContain('등록한 사람이나 방장')
    answer.resolve()
    await flushPromises()
    expect(wrapper.text()).toContain('지우려면 하람 님이나 방장에게 말해 주세요.')
  })

  it('등록한 사람을 부르다 로그인이 끊겼으면 로그인으로 보낸다', async () => {
    vi.mocked(goToLogin).mockClear()
    purchased(false, () =>
      HttpResponse.json(
        { code: 'UNAUTHENTICATED', message: '로그인이 필요해요.' } satisfies ErrorResponse,
        { status: 401 },
      ),
    )
    await open()
    expect(goToLogin).toHaveBeenCalledWith('/trips/tokyoTrip_42/shared-items/4')
  })

  it('다른 멤버에게는 경비에서 지출 보기를 두지 않는다', async () => {
    purchased(false)
    const { wrapper } = await open()
    expect(wrapper.findAll('a').some((a) => a.text().includes('경비에서 지출 보기'))).toBe(false)
  })

  it('등록자·방장의 경비에서 지출 보기는 경비 화면에서 그 지출을 연다', async () => {
    purchased(true)
    const { wrapper } = await open()
    const link = wrapper.findAll('a').find((a) => a.text().includes('경비에서 지출 보기'))!
    expect(link.attributes('href')).toBe('/trips/tokyoTrip_42/expenses?expense=9')
  })

  it('다른 멤버에게는 지우면 바꿀 수 있다는 줄을 두지 않는다', async () => {
    purchased(false)
    const { wrapper } = await open()
    expect(wrapper.text()).toContain('구매 지출이 있어서 준비 방법은 바꿀 수 없어요.')
    expect(wrapper.text()).not.toContain('지출을 지우면 바꿀 수 있어요.')
  })
})

describe('#149 공용 짐 편집 대상 전환', () => {
  it('같은 방의 다른 짐을 열면 이전 삭제 확인을 닫고 새 짐만 삭제한다', async () => {
    const paths: string[] = []
    server.use(
      http.delete('*/api/trips/:tripId/items/:itemId', ({ request }) => {
        paths.push(new URL(request.url).pathname)
        return new HttpResponse(null, { status: 204 })
      }),
    )
    const { router, wrapper } = await open()
    await button(wrapper, '공용 짐 삭제')!.trigger('click')
    await router.push('/trips/tokyoTrip_42/shared-items/3')
    await flushPromises()

    expect(wrapper.find('[role="dialog"]').exists()).toBe(false)
    await button(wrapper, '공용 짐 삭제')!.trigger('click')
    await button(wrapper, '지우기')!.trigger('click')
    await flushPromises()
    expect(paths).toEqual(['/api/trips/tokyoTrip_42/items/3'])
  })

  it('다른 방으로 이동한 뒤 이전 삭제에 성공해도 현재 편집 화면에 남는다', async () => {
    const requested = deferred()
    const respond = deferred()
    server.use(
      http.delete('*/api/trips/tokyoTrip_42/items/4', async () => {
        requested.resolve()
        await respond.promise
        return new HttpResponse(null, { status: 204 })
      }),
    )
    const { router, wrapper } = await open()
    await button(wrapper, '공용 짐 삭제')!.trigger('click')
    await button(wrapper, '지우기')!.trigger('click')
    await requested.promise
    await router.push('/trips/osakaTrip_43/shared-items/3')
    await flushPromises()

    respond.resolve()
    await flushPromises()

    expect(router.currentRoute.value.fullPath).toBe('/trips/osakaTrip_43/shared-items/3')
    expect(field(wrapper, '무엇을 가져가나요?').element.value).toBe('110V 어댑터')
  })

  it('같은 짐에서 돌아갈 목록 쿼리만 바꾸면 작성 중인 이름을 유지한다', async () => {
    const { router, wrapper } = await open()
    await field(wrapper, '무엇을 가져가나요?').setValue('작성 중인 이름')
    await router.push('/trips/tokyoTrip_42/shared-items/4?from=my-items')
    await flushPromises()

    expect(field(wrapper, '무엇을 가져가나요?').element.value).toBe('작성 중인 이름')
  })

  it('같은 공용 짐 주소 끝에 슬래시가 붙어도 작성 중인 값을 저장한다', async () => {
    const bodies = capturePatch()
    const { router, wrapper } = await open()
    await field(wrapper, '무엇을 가져가나요?').setValue('작성 중인 이름')
    await router.push('/trips/tokyoTrip_42/shared-items/4/?from=my-items')
    await button(wrapper, '저장하기')!.trigger('click')
    await flushPromises()

    expect(bodies).toEqual([{ version: 0, name: '작성 중인 이름' }])
  })

  it('이전 공용 짐 화면의 늦은 조회 오류가 현재 화면을 벗어나게 하지 않는다', async () => {
    const requested = deferred()
    const respond = deferred()
    let first = true
    server.use(
      http.get('*/api/trips/tokyoTrip_42', async () => {
        if (!first) return HttpResponse.json(mockTripHome('tokyoTrip_42'))
        first = false
        requested.resolve()
        await respond.promise
        return HttpResponse.json(
          { code: 'TRIP_NOT_FOUND', message: '이전 화면의 조회 오류' },
          { status: 404 },
        )
      }),
    )
    const { router, wrapper } = await open()
    await requested.promise
    await router.push('/trips/tokyoTrip_42/shared-items/3')
    await flushPromises()

    respond.resolve()
    await flushPromises()

    expect(router.currentRoute.value.fullPath).toBe('/trips/tokyoTrip_42/shared-items/3')
    expect(field(wrapper, '무엇을 가져가나요?').element.value).toBe('110V 어댑터')
    expect(wrapper.get('[role="status"]').text()).toBe('')
  })
})

describe('공용 짐 수정 · 누가 가져갈까요?', () => {
  afterEach(() => {
    setBetaConsent(false)
    configureBeta('')
  })
  function appliedEvents() {
    homeIs((home) => {
      home.trip.startDate = '2099-01-01'
    })
    const events = collectEvents()
    recordApplication('tokyoTrip_42', crypto.randomUUID(), [4])
    return events
  }
  it('지금 담당자를 고른 채 멤버마다 가져갈 공용 짐 수를 보인다', async () => {
    const { wrapper } = await open()
    const group = wrapper.get('[role="radiogroup"]')
    expect(wrapper.get(`#${group.attributes('aria-labelledby')}`).text()).toBe('누가 가져갈까요?')
    expect(assignee(wrapper, '하람').element.checked).toBe(true)
    expect(group.text()).toContain('아직 미정가져갈 사람 없이 둬요')
    expect(group.text()).toContain('시온 (나)가져갈 공용 짐 2개')
    expect(group.text()).toContain('하람가져갈 공용 짐 1개')
  })

  it('NT30 담당자만 바꾸면 담당자만 version과 함께 보낸다', async () => {
    const events = appliedEvents()
    const bodies = capturePatch()
    const { router, wrapper } = await open()
    await assignee(wrapper, '민지').setValue(true)
    await button(wrapper, '저장하기')!.trigger('click')
    await flushPromises()
    expect(bodies).toEqual([{ version: 0, assigneeMemberId: 3 }])
    expect(events.filter((name) => name === 'reassigned')).toHaveLength(1)
    await vi.waitFor(() => expect(router.currentRoute.value.fullPath).toBe('/trips/tokyoTrip_42'))
  })

  // 짐 1은 미정, 3은 나(시온), 4는 하람이 가져간다.
  it.each([
    { from: '미정', id: 1, to: '시온', sent: ['self_assigned', 'item_edited'] },
    { from: '다른 멤버', id: 4, to: '시온', sent: ['self_assigned', 'item_edited'] },
    { from: '미정', id: 1, to: '민지', sent: ['item_edited'] },
    { from: '나', id: 3, to: '민지', sent: ['item_edited'] },
    { from: '나', id: 3, to: '아직 미정', sent: ['item_edited'] },
  ])('담당자를 $from에서 $to(으)로 바꾸면 $sent를 센다', async ({ id, to, sent }) => {
    const events = collectEvents()
    capturePatch()
    const { wrapper } = await open(`/trips/tokyoTrip_42/shared-items/${id}`)
    await assignee(wrapper, to).setValue(true)
    await button(wrapper, '저장하기')!.trigger('click')
    await vi.waitFor(() => expect(events).toContain('item_edited'))
    expect(events).toEqual(sent)
  })

  it('이미 내가 맡은 짐의 다른 칸만 고치면 직접 맡기로 세지 않는다', async () => {
    const events = collectEvents()
    capturePatch()
    const { wrapper } = await open('/trips/tokyoTrip_42/shared-items/3')
    await field(wrapper, '무엇을 가져가나요?').setValue('돼지코')
    await button(wrapper, '저장하기')!.trigger('click')
    await vi.waitFor(() => expect(events).toContain('item_edited'))
    expect(events).toEqual(['item_edited'])
  })

  it('저장에 실패하면 직접 맡기를 세지 않고, 다시 저장해 성공하면 한 번 센다', async () => {
    const events = collectEvents()
    capturePatch()
    server.use(
      http.patch(
        '*/api/trips/:tripId/items/:itemId',
        () => HttpResponse.json({ code: 'INTERNAL_ERROR', message: '오류' }, { status: 500 }),
        { once: true },
      ),
    )
    const { wrapper } = await open()
    await assignee(wrapper, '시온').setValue(true)
    await button(wrapper, '저장하기')!.trigger('click')
    await vi.waitFor(() => expect(wrapper.get('[role="status"]').text()).not.toBe(''))
    expect(events).toEqual([])
    await button(wrapper, '저장하기')!.trigger('click')
    await vi.waitFor(() => expect(events).toContain('item_edited'))
    expect(events).toEqual(['self_assigned', 'item_edited'])
  })

  it.each([
    { now: '민지', assigneeMemberId: 3, sent: ['self_assigned', 'item_edited'] },
    { now: '나', assigneeMemberId: 1, sent: ['item_edited'] },
  ])(
    '충돌하면 세지 않고, 다시 저장하면 최신 담당자($now)와 견준다',
    async ({ assigneeMemberId, sent }) => {
      const events = collectEvents()
      const bodies = capturePatch()
      const latest: Item = {
        ...mockTripHome('tokyoTrip_42').sharedItems[3]!,
        assigneeMemberId,
        version: 3,
      }
      server.use(
        http.patch(
          '*/api/trips/:tripId/items/:itemId',
          () =>
            HttpResponse.json(
              { code: 'ITEM_VERSION_CONFLICT', message: '다른 멤버가 먼저 바꿨어요.', latest },
              { status: 409 },
            ),
          { once: true },
        ),
      )
      const { wrapper } = await open()
      await assignee(wrapper, '시온').setValue(true)
      await button(wrapper, '저장하기')!.trigger('click')
      await vi.waitFor(() =>
        expect(wrapper.get('[role="status"]').text()).toBe('다른 멤버가 먼저 바꿨어요.'),
      )
      expect(events).toEqual([])
      await assignee(wrapper, '시온').setValue(true)
      await field(wrapper, '무엇을 가져가나요?').setValue('드라이기')
      await button(wrapper, '저장하기')!.trigger('click')
      await vi.waitFor(() => expect(events).toContain('item_edited'))
      expect(bodies[0]!.version).toBe(3)
      expect(events).toEqual(sent)
    },
  )

  it('저장하는 동안 다른 여행방으로 옮겨도 보낸 담당자로 한 번 센다', async () => {
    const events = collectEvents()
    const respond = deferred()
    server.use(
      http.patch('*/api/trips/:tripId/items/:itemId', async () => {
        await respond.promise
        return HttpResponse.json(mockTripHome('tokyoTrip_42').sharedItems[3]!)
      }),
    )
    const { router, wrapper } = await open()
    await assignee(wrapper, '시온').setValue(true)
    await button(wrapper, '저장하기')!.trigger('click')
    // 요청이 떠난 뒤 고른 값은 보낸 값이 아니다.
    await assignee(wrapper, '민지').setValue(true)
    await router.push('/trips/otherTrip_42')
    await flushPromises()
    expect(events).toEqual([])
    respond.resolve()
    await vi.waitFor(() => expect(events).toContain('item_edited'))
    expect(events).toEqual(['self_assigned', 'item_edited'])
    expect(router.currentRoute.value.fullPath).toBe('/trips/otherTrip_42')
  })

  it('아직 미정을 고르고 저장하면 묻지 않고 담당을 비운다', async () => {
    const bodies = capturePatch()
    const { router, wrapper } = await open()
    await assignee(wrapper, '아직 미정').setValue(true)
    await button(wrapper, '저장하기')!.trigger('click')
    await flushPromises()
    expect(wrapper.find('[role="dialog"]').exists()).toBe(false)
    expect(bodies).toEqual([{ version: 0, assigneeMemberId: null }])
    expect(router.currentRoute.value.fullPath).toBe('/trips/tokyoTrip_42')
  })

  it('다른 사람을 골랐다가 지금 담당자로 되돌리면 담당자를 보내지 않는다', async () => {
    const bodies = capturePatch()
    const { wrapper } = await open()
    await assignee(wrapper, '민지').setValue(true)
    await assignee(wrapper, '하람').setValue(true)
    await field(wrapper, '무엇을 가져가나요?').setValue('드라이기')
    await button(wrapper, '저장하기')!.trigger('click')
    await flushPromises()
    expect(bodies).toEqual([{ version: 0, name: '드라이기' }])
  })

  it('이름과 담당자를 함께 바꾸면 한 번에 보낸다', async () => {
    const bodies = capturePatch()
    const { wrapper } = await open()
    await field(wrapper, '무엇을 가져가나요?').setValue('드라이기')
    await assignee(wrapper, '시온').setValue(true)
    await button(wrapper, '저장하기')!.trigger('click')
    await flushPromises()
    expect(bodies).toEqual([{ version: 0, name: '드라이기', assigneeMemberId: 1 }])
  })

  it('다른 멤버가 먼저 담당자를 바꿨으면 최신 담당자로 다시 고른다', async () => {
    const events = appliedEvents()
    const latest: Item = {
      ...mockTripHome('tokyoTrip_42').sharedItems[3]!,
      assigneeMemberId: 4,
      version: 2,
    }
    patchFails(409, {
      code: 'ITEM_VERSION_CONFLICT',
      message: '다른 멤버가 먼저 바꿨어요.',
      latest,
    })
    const { wrapper } = await open()
    await assignee(wrapper, '민지').setValue(true)
    await button(wrapper, '저장하기')!.trigger('click')
    await flushPromises()
    expect(wrapper.get('[role="status"]').text()).toBe('다른 멤버가 먼저 바꿨어요.')
    expect(assignee(wrapper, '준호').element.checked).toBe(true)
    expect(events).toEqual(['distribution_applied'])
  })
})

describe('공용 짐 삭제 · 구매 지출 있음', () => {
  it('NT51 등록자·방장은 지출도 함께 지워진다는 확인을 받고 짐과 지출을 지운다', async () => {
    purchased(true)
    const deleted: string[] = []
    server.use(
      http.delete('*/api/trips/:tripId/items/:itemId', ({ params }) => {
        deleted.push(String(params.itemId))
        return new HttpResponse(null, { status: 204 })
      }),
    )
    const { router, wrapper } = await open()
    await button(wrapper, '공용 짐 삭제')!.trigger('click')
    const sheet = wrapper.get('[role="dialog"]')
    expect(sheet.text()).toContain('헤어드라이어를 지울까요?')
    expect(sheet.text()).toContain(
      '모두의 목록에서 사라지고, 하람 님이 등록한 구매 지출 30,000원도 함께 지워져요.',
    )
    expect(sheet.text()).toContain('담당자는 하람이에요.')
    expect(button(wrapper, '지우기')).toBeUndefined()
    await button(wrapper, '짐과 지출 지우기')!.trigger('click')
    await flushPromises()
    expect(deleted).toEqual(['4'])
    expect(router.currentRoute.value.fullPath).toBe('/trips/tokyoTrip_42')
  })

  it('등록한 사람을 불러오지 못하면 시트에 이름 없이 알린다', async () => {
    purchased(true, () => HttpResponse.json(null, { status: 500 }))
    const { wrapper } = await open()
    await button(wrapper, '공용 짐 삭제')!.trigger('click')
    expect(wrapper.get('[role="dialog"]').text()).toContain(
      '모두의 목록에서 사라지고, 구매 지출 30,000원도 함께 지워져요.',
    )
  })

  it('그사이 지울 수 없게 됐으면 서버 문구를 띄우고 다시 불러 잠근다', async () => {
    purchased(true)
    const message = '구매 지출을 등록한 사람과 방장만 지울 수 있어요.'
    const { wrapper } = await open()
    purchased(false)
    server.use(
      http.delete('*/api/trips/:tripId/items/:itemId', () =>
        HttpResponse.json({ code: 'FORBIDDEN', message } satisfies ErrorResponse, { status: 403 }),
      ),
    )
    await button(wrapper, '공용 짐 삭제')!.trigger('click')
    await button(wrapper, '짐과 지출 지우기')!.trigger('click')
    await flushPromises()
    expect(wrapper.get('[role="status"]').text()).toBe(message)
    const remove = button(wrapper, '공용 짐 삭제')!
    expect(remove.attributes('disabled')).toBeDefined()
    // 잠긴 버튼은 포커스를 받지 못하니 이유로 포커스를 옮긴다.
    expect(document.activeElement?.id).toBe(remove.attributes('aria-describedby'))
  })

  it('그사이 지울 수 없게 돼 다시 불러도 고치던 칸은 남긴다', async () => {
    purchased(true)
    const { wrapper } = await open()
    purchased(false)
    server.use(
      http.delete('*/api/trips/:tripId/items/:itemId', () =>
        HttpResponse.json(
          { code: 'FORBIDDEN', message: '지울 수 없어요.' } satisfies ErrorResponse,
          { status: 403 },
        ),
      ),
    )
    await field(wrapper, '무엇을 가져가나요?').setValue('드라이기')
    await button(wrapper, '공용 짐 삭제')!.trigger('click')
    await button(wrapper, '짐과 지출 지우기')!.trigger('click')
    await flushPromises()
    expect(button(wrapper, '공용 짐 삭제')!.attributes('disabled')).toBeDefined()
    expect((field(wrapper, '무엇을 가져가나요?').element as HTMLInputElement).value).toBe(
      '드라이기',
    )
  })
})

type CreateExpenseRequest = components['schemas']['CreateExpenseRequest']

/** 포커스가 간 요소의 글자. body면 빈 글자다. */
function focusedText() {
  const active = document.activeElement
  return active && active !== document.body ? (active.textContent ?? '') : ''
}

/** 구매 지출 등록 요청을 모은다. answers가 있으면 n번째 요청에 그 응답을 준다. */
function captureExpense(answers: (() => Response)[] = []) {
  const sent: { body: CreateExpenseRequest; key: string | null }[] = []
  server.use(
    http.post('*/api/trips/:tripId/expenses', async ({ request }) => {
      const body = (await request.json()) as CreateExpenseRequest
      sent.push({ body, key: request.headers.get('Idempotency-Key') })
      const answer = answers[sent.length - 1]
      if (answer) return answer()
      // 등록되면 홈에 구매 지출이 붙는다.
      purchased(true, registeredBy(1), () => ({}), body.amountWon)
      return HttpResponse.json(
        {
          id: 9,
          title: body.title,
          amountWon: body.amountWon,
          payerMemberId: body.payerMemberId,
          shareMemberIds: body.shareMemberIds,
          itemId: body.itemId ?? null,
          itemName: '헤어드라이어',
          registeredByMemberId: 1,
          canEdit: true,
          version: 0,
        } satisfies components['schemas']['ExpenseResponse'],
        { status: 201 },
      )
    }),
  )
  return sent
}

function purchaseLink(w: VueWrapper) {
  return w.findAll('button').find((b) => b.text().includes('샀어요, 금액 입력하기'))
}

function sheet(w: VueWrapper) {
  return w.findAll('[role="dialog"]').find((d) => d.find('h2').text() === '구매 금액 입력')
}

async function enterAmount(w: VueWrapper, amount: string) {
  const input = field(w, '금액')
  input.element.value = amount
  await input.trigger('input')
}

/** 시트 안 칩 묶음(legend)에서 이름이 name인 칩. */
function chip(w: VueWrapper, legend: string, name: string) {
  return sheet(w)!
    .findAll('fieldset')
    .find((f) => f.get('legend').text().startsWith(legend))!
    .findAll('label')
    .find((l) => l.text().includes(name))!
    .get<HTMLInputElement>('input')
}

describe('공용 짐 수정 · 샀어요', () => {
  it('구매 지출이 없으면 이미 있어요여도 샀어요 링크를 보인다', async () => {
    const { wrapper } = await open()
    expect(radio(wrapper, '이미 있어요').element.checked).toBe(true)
    expect(purchaseLink(wrapper)).toBeDefined()
  })

  it('구매 지출이 있으면 샀어요 링크가 없다', async () => {
    purchased(true)
    const { wrapper } = await open()
    expect(purchaseLink(wrapper)).toBeUndefined()
  })

  it('구매 금액 입력은 짐 이름을 고정하고 결제자는 나, 나눌 사람은 전원으로 연다', async () => {
    const { wrapper } = await open()
    await purchaseLink(wrapper)!.trigger('click')
    const item = field(wrapper, '무엇을 샀나요?')
    expect(item.element.value).toBe('헤어드라이어 (공용 짐)')
    expect(item.element.disabled).toBe(true)
    expect(chip(wrapper, '누가 냈나요?', '시온').element.checked).toBe(true)
    for (const name of ['시온', '하람', '민지', '준호'])
      expect(chip(wrapper, '나눌 사람', name).element.checked).toBe(true)
  })

  it('NT48 금액을 넣어 등록하면 짐과 version을 실어 보내고 지출 있음으로 바꾼다', async () => {
    const sent = captureExpense()
    const { wrapper } = await open()
    await field(wrapper, '무엇을 가져가나요?').setValue('드라이기')
    await purchaseLink(wrapper)!.trigger('click')
    await enterAmount(wrapper, '20000')
    await button(wrapper, '지출 등록')!.trigger('click')
    await flushPromises()
    expect(sent.map(({ body }) => body)).toEqual([
      {
        title: '헤어드라이어',
        amountWon: 20000,
        payerMemberId: 1,
        shareMemberIds: [1, 2, 3, 4],
        itemId: 4,
        itemVersion: 0,
      },
    ])
    expect(sent[0]!.key).toBeTruthy()
    expect(sheet(wrapper)).toBeUndefined()
    expect(wrapper.text()).toContain('시온 님이 20,000원에 샀어요.')
    // 연 링크는 사라졌으니 산 사람 안내로 포커스를 옮긴다.
    expect(focusedText()).toContain('시온 님이 20,000원에 샀어요.')
    // 고치던 칸은 그대로 둔다.
    expect(field(wrapper, '무엇을 가져가나요?').element.value).toBe('드라이기')
  })

  it('결제자를 다른 멤버로 골라 보낼 수 있다', async () => {
    const sent = captureExpense()
    const { wrapper } = await open()
    await purchaseLink(wrapper)!.trigger('click')
    await enterAmount(wrapper, '20000')
    await chip(wrapper, '누가 냈나요?', '하람').setValue(true)
    await button(wrapper, '지출 등록')!.trigger('click')
    await flushPromises()
    expect(sent[0]!.body.payerMemberId).toBe(2)
  })

  it('보내는 동안 지출 등록을 잠근다', async () => {
    server.use(
      http.post('*/api/trips/:tripId/expenses', async () => {
        await delay('infinite')
        return HttpResponse.json({})
      }),
    )
    const { wrapper } = await open()
    await purchaseLink(wrapper)!.trigger('click')
    await enterAmount(wrapper, '20000')
    await button(wrapper, '지출 등록')!.trigger('click')
    await flushPromises()
    expect(button(wrapper, '지출 등록')!.attributes('disabled')).toBeDefined()
  })

  it('NT49 실패한 뒤 다시 보내도 같은 멱등키를 쓴다', async () => {
    const sent = captureExpense([() => HttpResponse.json(null, { status: 500 })])
    const { wrapper } = await open()
    await purchaseLink(wrapper)!.trigger('click')
    await enterAmount(wrapper, '20000')
    await button(wrapper, '지출 등록')!.trigger('click')
    await flushPromises()
    expect(sheet(wrapper)).toBeDefined()
    await button(wrapper, '지출 등록')!.trigger('click')
    await flushPromises()
    expect(sent).toHaveLength(2)
    expect(sent[1]!.key).toBe(sent[0]!.key)
  })

  it('NT64 그사이 짐이 바뀌었으면 토스트를 띄우고 최신 짐으로 채운 뒤 최신 version으로 다시 보낸다', async () => {
    const latest: Item = {
      ...mockTripHome('tokyoTrip_42').sharedItems[3]!,
      name: '고데기',
      version: 5,
    }
    const sent = captureExpense([
      () =>
        HttpResponse.json(
          { code: 'ITEM_VERSION_CONFLICT', message: '다른 멤버가 먼저 바꿨어요.', latest },
          { status: 409 },
        ),
    ])
    const { wrapper } = await open()
    await field(wrapper, '무게 g').setValue('800')
    await purchaseLink(wrapper)!.trigger('click')
    await enterAmount(wrapper, '20000')
    await button(wrapper, '지출 등록')!.trigger('click')
    await flushPromises()
    expect(wrapper.get('[role="status"]').text()).toBe('다른 멤버가 먼저 바꿨어요.')
    expect(field(wrapper, '무엇을 가져가나요?').element.value).toBe('고데기')
    // 보내지 않은 내 수정은 남긴다(log 12/14 '샀어요로 등록한 뒤').
    expect(field(wrapper, '무게 g').element.value).toBe('800')
    expect(sheet(wrapper)).toBeDefined()
    await button(wrapper, '지출 등록')!.trigger('click')
    await flushPromises()
    expect(sent[1]!.body).toMatchObject({ title: '고데기', itemVersion: 5 })
    expect(sent[1]!.key).not.toBe(sent[0]!.key)
  })

  it('NT49 그사이 다른 사람이 먼저 샀으면 토스트를 띄우고 시트를 닫아 지출 있음으로 바꾼다', async () => {
    captureExpense([
      () => {
        purchased(false)
        return HttpResponse.json(
          {
            code: 'PURCHASE_EXPENSE_EXISTS',
            message: '이미 구매 지출이 있어요. 지출을 지우면 바꿀 수 있어요.',
          } satisfies ErrorResponse,
          { status: 409 },
        )
      },
    ])
    const { wrapper } = await open()
    await purchaseLink(wrapper)!.trigger('click')
    await enterAmount(wrapper, '20000')
    await button(wrapper, '지출 등록')!.trigger('click')
    await flushPromises()
    expect(wrapper.get('[role="status"]').text()).toBe(
      '이미 구매 지출이 있어요. 지출을 지우면 바꿀 수 있어요.',
    )
    expect(sheet(wrapper)).toBeUndefined()
    expect(wrapper.text()).toContain('시온 님이 30,000원에 샀어요.')
  })

  it('Esc를 누르면 보내지 않고 닫고 샀어요로 포커스를 돌려준다', async () => {
    const sent = captureExpense()
    const { wrapper } = await open()
    await purchaseLink(wrapper)!.trigger('click')
    await sheet(wrapper)!.trigger('keydown', { key: 'Escape' })
    await flushPromises()
    expect(sheet(wrapper)).toBeUndefined()
    expect(sent).toEqual([])
    expect(document.activeElement).toBe(purchaseLink(wrapper)!.element)
  })

  it('먼저 산 사람이 있어 다시 불러도 남이 고친 칸은 최신 값으로, 내가 고친 칸만 남긴다', async () => {
    captureExpense([
      () => {
        // 그사이 민지(3)가 담당을 가져가고 먼저 샀다.
        purchased(false, registeredBy(3), () => ({ assigneeMemberId: 3, version: 4 }))
        return HttpResponse.json(
          {
            code: 'PURCHASE_EXPENSE_EXISTS',
            message: '이미 구매 지출이 있어요.',
          } satisfies ErrorResponse,
          { status: 409 },
        )
      },
    ])
    const bodies = capturePatch()
    const { wrapper } = await open()
    await field(wrapper, '무엇을 가져가나요?').setValue('드라이기')
    await purchaseLink(wrapper)!.trigger('click')
    await enterAmount(wrapper, '20000')
    await button(wrapper, '지출 등록')!.trigger('click')
    await flushPromises()
    expect(focusedText()).toContain('시온 님이 30,000원에 샀어요.')
    expect(assignee(wrapper, '민지').element.checked).toBe(true)
    await button(wrapper, '저장하기')!.trigger('click')
    await flushPromises()
    expect(bodies).toEqual([{ version: 4, name: '드라이기' }])
  })

  it('짐 충돌의 최신 짐에 이미 구매 지출이 있으면 시트를 닫는다', async () => {
    const latest: Item = {
      ...mockTripHome('tokyoTrip_42').sharedItems[3]!,
      version: 5,
      needsPurchase: true,
      purchaseExpense: {
        expenseId: 9,
        payerName: '하람',
        payerLeft: false,
        payerWithdrawn: false,
        amountWon: 25000,
        canDelete: false,
      },
    }
    captureExpense([
      () =>
        HttpResponse.json(
          { code: 'ITEM_VERSION_CONFLICT', message: '다른 멤버가 먼저 바꿨어요.', latest },
          { status: 409 },
        ),
    ])
    const { wrapper } = await open()
    await purchaseLink(wrapper)!.trigger('click')
    await enterAmount(wrapper, '20000')
    await button(wrapper, '지출 등록')!.trigger('click')
    await flushPromises()
    expect(sheet(wrapper)).toBeUndefined()
    expect(wrapper.text()).toContain('하람 님이 25,000원에 샀어요.')
  })

  it('등록한 뒤 다시 부르지 못하면 등록 응답으로 지출 있음을 보인다', async () => {
    const { wrapper } = await open()
    server.use(http.get('*/api/trips/:tripId', () => HttpResponse.json(null, { status: 500 })))
    captureExpense([
      () =>
        HttpResponse.json(
          {
            id: 9,
            title: '헤어드라이어',
            amountWon: 20000,
            payerMemberId: 1,
            shareMemberIds: [1, 2, 3, 4],
            itemId: 4,
            itemName: '헤어드라이어',
            registeredByMemberId: 1,
            canEdit: true,
            version: 0,
          } satisfies components['schemas']['ExpenseResponse'],
          { status: 201 },
        ),
    ])
    await purchaseLink(wrapper)!.trigger('click')
    await enterAmount(wrapper, '20000')
    await button(wrapper, '지출 등록')!.trigger('click')
    await flushPromises()
    expect(sheet(wrapper)).toBeUndefined()
    expect(wrapper.text()).toContain('시온 님이 20,000원에 샀어요.')
    expect(purchaseLink(wrapper)).toBeUndefined()
  })

  it('그사이 짐이 지워졌으면 토스트를 띄우고 홈으로 돌아간다', async () => {
    captureExpense([
      () =>
        HttpResponse.json(
          { code: 'ITEM_NOT_FOUND', message: '짐을 찾을 수 없어요.' } satisfies ErrorResponse,
          { status: 404 },
        ),
    ])
    const { router, wrapper } = await open()
    await purchaseLink(wrapper)!.trigger('click')
    await enterAmount(wrapper, '20000')
    await button(wrapper, '지출 등록')!.trigger('click')
    await flushPromises()
    expect(wrapper.get('[role="status"]').text()).toBe('짐을 찾을 수 없어요.')
    expect(router.currentRoute.value.fullPath).toBe('/trips/tokyoTrip_42')
  })

  it('서버가 입력을 거부하면 서버 문구를 띄우고 시트를 둔다', async () => {
    captureExpense([
      () =>
        HttpResponse.json(
          { code: 'INVALID_INPUT', message: '금액을 확인해 주세요.' } satisfies ErrorResponse,
          { status: 400 },
        ),
    ])
    const { wrapper } = await open()
    await purchaseLink(wrapper)!.trigger('click')
    await enterAmount(wrapper, '20000')
    await button(wrapper, '지출 등록')!.trigger('click')
    await flushPromises()
    expect(wrapper.get('[role="status"]').text()).toBe('금액을 확인해 주세요.')
    expect(sheet(wrapper)).toBeDefined()
  })

  it('등록하다 로그인이 끊겼으면 로그인으로 보낸다', async () => {
    vi.mocked(goToLogin).mockClear()
    captureExpense([
      () =>
        HttpResponse.json(
          { code: 'UNAUTHENTICATED', message: '로그인이 필요해요.' } satisfies ErrorResponse,
          { status: 401 },
        ),
    ])
    const { wrapper } = await open()
    await purchaseLink(wrapper)!.trigger('click')
    await enterAmount(wrapper, '20000')
    await button(wrapper, '지출 등록')!.trigger('click')
    await flushPromises()
    expect(goToLogin).toHaveBeenCalledWith('/trips/tokyoTrip_42/shared-items/4')
  })
})
