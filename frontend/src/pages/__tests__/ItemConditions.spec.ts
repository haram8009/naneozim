import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import { http, HttpResponse } from 'msw'
import App from '@/App.vue'
import type { components } from '@/api/schema'
import { mockCarriagePreview, mockItemAnalysis, mockMyItems, mockTripHome } from '@/mocks/handlers'
import { server } from '@/mocks/server'
import { createAppRouter } from '@/router'
import { deferred } from '@/__tests__/deferred'

type Schemas = components['schemas']
type Conditions = Schemas['ItemConditions']

let wrapper: VueWrapper | undefined
beforeEach(() =>
  server.use(
    http.get('*/api/me/ai-preferences', () =>
      HttpResponse.json({
        textEnabled: true,
        photoAcknowledged: null,
        noticeVersion: { text: 2, photo: 1 },
        available: { text: true, photo: true },
      } satisfies Schemas['AiPreferencesResponse']),
    ),
    http.post('*/api/trips/:tripId/item-analyses', async ({ request }) => {
      const { rows } = (await request.json()) as Schemas['ItemAnalysesRequest']
      return HttpResponse.json({ rows: rows.map(({ name }) => mockItemAnalysis(name)) })
    }),
  ),
)
afterEach(() => wrapper?.unmount())

async function open(path: string) {
  const router = createAppRouter(createMemoryHistory())
  wrapper = mount(App, { global: { plugins: [createPinia(), router] }, attachTo: document.body })
  await router.push(path)
  await router.isReady()
  await flushPromises()
  return { router, w: wrapper }
}
const NEW = '/trips/tokyoTrip_42/my-items/new'
const EDIT = '/trips/tokyoTrip_42/my-items/201'

const label = (w: VueWrapper, text: string) =>
  w.findAll('label').filter((l) => l.text().replace(' (넣을 수 없음)', '') === text)
const field = (w: VueWrapper, text: string) =>
  w.get<HTMLInputElement>(`[id="${label(w, text).slice(-1)[0]!.attributes('for')}"]`)
const radio = (w: VueWrapper, text: string) =>
  label(w, text).slice(-1)[0]!.get<HTMLInputElement>('input')
const button = (w: VueWrapper, text: string) => w.findAll('button').find((b) => b.text() === text)
async function press(w: VueWrapper, text: string) {
  await button(w, text)!.trigger('click')
  await flushPromises()
}
const dialog = (w: VueWrapper) => w.find('[role="dialog"]')
async function confirmSheet(w: VueWrapper) {
  await dialog(w).trigger('submit')
  await flushPromises()
}
async function enterCapacity(w: VueWrapper, mah: string, volt = '3.7') {
  await field(w, '정격 용량').setValue(mah)
  await field(w, '정격 전압').setValue(volt)
  await confirmSheet(w)
}

function captureCreate() {
  const bodies: Schemas['CreateItemRequest'][] = []
  server.use(
    http.post('*/api/trips/:tripId/items', async ({ request }) => {
      bodies.push((await request.json()) as Schemas['CreateItemRequest'])
      return HttpResponse.json(mockMyItems().items[5]!.item, { status: 201 })
    }),
  )
  return bodies
}
function capturePatch() {
  const bodies: Schemas['UpdateItemRequest'][] = []
  server.use(
    http.patch('*/api/trips/:tripId/items/:itemId', async ({ request }) => {
      bodies.push((await request.json()) as Schemas['UpdateItemRequest'])
      return HttpResponse.json(mockMyItems().items[5]!.item)
    }),
  )
  return bodies
}
/** 보조배터리(201)를 이 위치와 조건으로 저장한 내 짐. */
function savedBattery(conditions: Conditions | null, location: Schemas['ItemLocation'] = 'CABIN') {
  const response = mockMyItems()
  Object.assign(response.items[5]!.item, { conditions, location })
  server.use(http.get('*/api/trips/:tripId/me/items', () => HttpResponse.json(response)))
}
function validationsFail() {
  server.use(http.post('*/api/trips/:tripId/item-validations', () => HttpResponse.error()))
}

/** 이름과 위치를 넣고 용량을 묻는 버튼이 뜰 때까지 기다린다. */
async function typeBattery(w: VueWrapper, location = '기내') {
  await field(w, '무엇을 챙기나요?').setValue('보조배터리')
  // 위험 품목이면 위치를 비우므로 그 뒤에 고른다(#803).
  await vi.waitFor(() => expect(w.text()).toContain('어디에 넣을지 골라 주세요'))
  await radio(w, location).setValue(true)
  await vi.waitFor(() => expect(button(w, '배터리 정보 입력')).toBeDefined())
}

describe('짐 추가 · 추가 조건 (#443)', () => {
  it('추가를 누르면 용량을 먼저 묻고, 넣은 용량을 함께 저장한다', async () => {
    const bodies = captureCreate()
    const { router, w } = await open(NEW)
    await typeBattery(w)
    expect(w.text()).toContain('추가 정보 필요')
    await press(w, '추가')
    expect(dialog(w).text()).toContain('배터리 정보')
    expect(bodies).toEqual([])
    await enterCapacity(w, '10000')
    await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('my-items'))
    expect(bodies).toHaveLength(1)
    expect(bodies[0]).toMatchObject({
      location: 'CABIN',
      conditions: { batteryMah: 10000, batteryVoltage: 3.7 },
    })
  })

  it('입력 버튼으로 연 시트는 저장하지 않고 넣은 값만 보인다', async () => {
    const bodies = captureCreate()
    const { w } = await open(NEW)
    await typeBattery(w)
    await press(w, '배터리 정보 입력')
    await enterCapacity(w, '10000')
    await vi.waitFor(() => expect(w.text()).toContain('10,000 mAh · 3.7 V'))
    await vi.waitFor(() => expect(w.text()).not.toContain('추가 정보 필요'))
    expect(document.activeElement?.textContent).toContain('배터리 정보 수정')
    expect(bodies).toEqual([])
    await press(w, '추가')
    expect(dialog(w).exists()).toBe(false)
    expect(bodies[0]?.conditions).toEqual({ batteryMah: 10000, batteryVoltage: 3.7 })
  })

  it('EX-3-09 취소하면 입력을 남기고, 다시 누르면 묻지 않고 저장한다', async () => {
    const bodies = captureCreate()
    const { w } = await open(NEW)
    await typeBattery(w)
    await press(w, '추가')
    await press(w, '취소')
    expect(dialog(w).exists()).toBe(false)
    expect(document.activeElement?.textContent).toBe('추가')
    expect(field(w, '무엇을 챙기나요?').element.value).toBe('보조배터리')
    expect(bodies).toEqual([])
    await press(w, '추가')
    expect(bodies).toHaveLength(1)
    expect(bodies[0]).not.toHaveProperty('conditions')
  })

  it('잘 모르겠어요는 그대로 저장한다', async () => {
    const bodies = captureCreate()
    const { w } = await open(NEW)
    await typeBattery(w)
    await press(w, '추가')
    await press(w, '잘 모르겠어요')
    await vi.waitFor(() => expect(bodies).toHaveLength(1))
    expect(bodies[0]).not.toHaveProperty('conditions')
  })

  it('위탁에서 기내로 옮긴 뒤에도 용량을 묻는다', async () => {
    const bodies = captureCreate()
    const { w } = await open(NEW)
    await typeBattery(w, '위탁')
    await press(w, '추가')
    expect(dialog(w).text()).toContain('위탁할 수 없어요')
    await press(w, '기내로 변경')
    expect(dialog(w).text()).toContain('배터리 정보')
    expect(bodies).toEqual([])
    await enterCapacity(w, '10000')
    await vi.waitFor(() => expect(bodies).toHaveLength(1))
    expect(bodies[0]).toMatchObject({ location: 'CABIN', conditions: { batteryMah: 10000 } })
  })

  it('확인 요청이 실패하면 저장을 막지 않는다', async () => {
    validationsFail()
    const bodies = captureCreate()
    const { w } = await open(NEW)
    await field(w, '무엇을 챙기나요?').setValue('보조배터리')
    await radio(w, '기내').setValue(true)
    await vi.waitFor(() => expect(w.text()).toContain('160Wh 이하'))
    await press(w, '추가')
    await vi.waitFor(() => expect(bodies).toHaveLength(1))
  })

  it('EX-3-14 용량을 넣은 뒤 확인에 실패해도 값과 버튼을 남기고 다시 시도하게 한다', async () => {
    const { w } = await open(NEW)
    await typeBattery(w)
    await press(w, '배터리 정보 입력')
    validationsFail()
    await enterCapacity(w, '10000')
    await vi.waitFor(() => expect(w.text()).toContain('반입 조건을 확인하지 못했어요'))
    expect(w.text()).toContain('10,000 mAh · 3.7 V')
    expect(button(w, '배터리 정보 수정')).toBeDefined()
    server.resetHandlers()
    await press(w, '다시 시도')
    await vi.waitFor(() => expect(w.text()).not.toContain('반입 조건을 확인하지 못했어요'))
    expect(w.text()).not.toContain('추가 정보 필요')
  })

  it('처음부터 확인에 실패해도 다시 시도할 수 있다', async () => {
    validationsFail()
    const { w } = await open(NEW)
    await field(w, '무엇을 챙기나요?').setValue('보조배터리')
    await vi.waitFor(() => expect(button(w, '다시 시도')).toBeDefined())
    server.resetHandlers()
    await press(w, '다시 시도')
    await vi.waitFor(() => expect(button(w, '배터리 정보 입력')).toBeDefined())
  })

  it('넣은 용량을 다시 확인하는 동안 추가 정보 필요라고 하지 않는다', async () => {
    const { w } = await open(NEW)
    await typeBattery(w)
    await press(w, '배터리 정보 입력')
    const wait = deferred()
    server.use(
      http.post('*/api/trips/:tripId/item-validations', async () => {
        await wait.promise
        return HttpResponse.error()
      }),
    )
    await enterCapacity(w, '10000')
    expect(w.text()).toContain('10,000 mAh · 3.7 V')
    expect(w.text()).toContain('확인 중…')
    expect(w.text()).not.toContain('추가 정보 필요')
    wait.resolve()
  })

  it('위치를 고르지 않고 추가하면 용량만 묻고 위치는 미정으로 저장한다', async () => {
    const bodies = captureCreate()
    const { w } = await open(NEW)
    await field(w, '무엇을 챙기나요?').setValue('보조배터리')
    await vi.waitFor(() => expect(button(w, '배터리 정보 입력')).toBeDefined())
    await press(w, '추가')
    expect(dialog(w).text()).toContain('배터리 정보')
    expect(bodies).toEqual([])
    await enterCapacity(w, '10000')
    await vi.waitFor(() => expect(bodies).toHaveLength(1))
    expect(bodies[0]).toMatchObject({ conditions: { batteryMah: 10000 } })
    expect(bodies[0]).not.toHaveProperty('location')
  })

  it('위치를 고르기 전에 용량 때문에 어디에도 넣을 수 없으면 위탁이 아니라 용량 규정을 알린다', async () => {
    const { w } = await open(NEW)
    await field(w, '무엇을 챙기나요?').setValue('보조배터리')
    await vi.waitFor(() => expect(button(w, '배터리 정보 입력')).toBeDefined())
    await press(w, '배터리 정보 입력')
    await enterCapacity(w, '50000')
    await vi.waitFor(() => expect(w.text()).toContain('160Wh 이하'))
    expect(w.text()).not.toContain('위탁 수하물에 넣을 수 없어요')
    expect(w.text()).not.toContain('어디에 넣을지 골라 주세요')
  })

  it('다시 확인하는 동안 두 번 눌러도 한 번만 저장한다', async () => {
    const bodies = captureCreate()
    const { w } = await open(NEW)
    await typeBattery(w)
    await press(w, '추가')
    const wait = deferred()
    server.use(
      http.post('*/api/trips/:tripId/item-validations', async () => {
        await wait.promise
        return HttpResponse.error()
      }),
    )
    await enterCapacity(w, '10000')
    expect(button(w, '추가')!.attributes('disabled')).toBeDefined()
    await press(w, '추가')
    expect(bodies).toEqual([])
    wait.resolve()
    await vi.waitFor(() => expect(bodies).toHaveLength(1))
  })

  it('다시 확인하는 동안 화면을 떠나면 저장하지 않는다', async () => {
    const bodies = captureCreate()
    const { router, w } = await open(NEW)
    await typeBattery(w)
    await press(w, '추가')
    const wait = deferred()
    server.use(
      http.post('*/api/trips/:tripId/item-validations', async () => {
        await wait.promise
        return HttpResponse.error()
      }),
    )
    await enterCapacity(w, '10000')
    await router.push('/trips/tokyoTrip_42/my-items')
    await flushPromises()
    wait.resolve()
    await new Promise((resolve) => setTimeout(resolve, 100))
    expect(bodies).toEqual([])
  })

  it('AC-3-11 답에 따라 새로 필요한 조건이 생기면 이어서 묻는다', async () => {
    server.use(
      http.post('*/api/trips/:tripId/item-validations', async ({ request }) => {
        const { rows } = (await request.json()) as Schemas['ItemValidationsRequest']
        const { conditions } = rows[0]!
        const verdict = mockCarriagePreview('보조배터리', 1, {}).carriage!
        return HttpResponse.json({
          rows: [
            {
              clientRowId: 'form',
              savable: true,
              carriage: verdict,
              findings: [],
              allowedLocations: [],
              conditionFields: conditions?.batteryWh ? ['CONTAINER_ML'] : ['BATTERY_WH'],
              requiredFields: conditions?.batteryWh ? ['CONTAINER_ML'] : ['BATTERY_WH'],
              ruleVersion: 1,
            },
          ],
        } satisfies Schemas['ItemValidationsResponse'])
      }),
    )
    const bodies = captureCreate()
    const { w } = await open(NEW)
    await typeBattery(w)
    await press(w, '추가')
    await radio(w, 'Wh').setValue(true)
    await field(w, '정격 용량').setValue('74')
    await confirmSheet(w)
    await vi.waitFor(() => expect(dialog(w).text()).toContain('액체류 정보'))
    expect(bodies).toEqual([])
    await press(w, '잘 모르겠어요')
    await vi.waitFor(() => expect(bodies).toHaveLength(1))
    expect(bodies[0]?.conditions).toEqual({ batteryWh: 74 })
  })

  it('이름을 바꾸면 넣은 용량을 보내지 않고, 되돌리면 다시 쓴다', async () => {
    const bodies = captureCreate()
    const { w } = await open(NEW)
    await typeBattery(w)
    await press(w, '배터리 정보 입력')
    await enterCapacity(w, '10000')
    await field(w, '무엇을 챙기나요?').setValue('운동화')
    await vi.waitFor(() => expect(w.text()).not.toContain('배터리 정보'))
    await field(w, '무엇을 챙기나요?').setValue('보조배터리')
    await vi.waitFor(() => expect(w.text()).toContain('10,000 mAh · 3.7 V'))
    await field(w, '무엇을 챙기나요?').setValue('운동화')
    await press(w, '추가')
    await vi.waitFor(() => expect(bodies).toHaveLength(1))
    expect(bodies[0]).not.toHaveProperty('conditions')
  })

  it('어디에도 실을 수 없는 용량이면 서버 문구를 알리고 입력을 남긴다', async () => {
    server.use(
      http.post('*/api/trips/:tripId/items', () =>
        HttpResponse.json(
          {
            code: 'CARRIAGE_PROHIBITED',
            message: '비행기에 실을 수 없는 짐이에요.',
          } satisfies Schemas['ErrorResponse'],
          { status: 409 },
        ),
      ),
    )
    const { router, w } = await open(NEW)
    await typeBattery(w)
    await press(w, '추가')
    await enterCapacity(w, '50000')
    await vi.waitFor(() => expect(w.text()).toContain('비행기에 실을 수 없는 짐이에요.'))
    expect(router.currentRoute.value.name).toBe('my-item-create')
    expect(w.text()).toContain('50,000 mAh · 3.7 V')
  })
})

describe('짐 수정 · 추가 조건 (#443)', () => {
  it('이미 저장한 짐에 용량만 넣어 저장할 수 있다', async () => {
    savedBattery(null)
    const bodies = capturePatch()
    const { router, w } = await open(EDIT)
    await vi.waitFor(() => expect(button(w, '배터리 정보 입력')).toBeDefined())
    await press(w, '배터리 정보 입력')
    await enterCapacity(w, '20000')
    await press(w, '저장')
    await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('my-items'))
    expect(bodies).toEqual([
      { version: expect.any(Number), conditions: { batteryMah: 20000, batteryVoltage: 3.7 } },
    ])
  })

  it('저장된 용량을 보이고 다시 묻지 않으며, 바꾸지 않으면 보내지 않는다', async () => {
    savedBattery({ batteryWh: 74 })
    const bodies = capturePatch()
    const { w } = await open(EDIT)
    await vi.waitFor(() => expect(w.text()).toContain('74 Wh'))
    expect(w.text()).not.toContain('추가 정보 필요')
    await press(w, '배터리 정보 수정')
    expect(field(w, '정격 용량').element.value).toBe('74')
    await confirmSheet(w)
    await radio(w, '몸에 지님').setValue(true)
    await press(w, '저장')
    await vi.waitFor(() => expect(bodies).toHaveLength(1))
    expect(bodies).toEqual([{ version: expect.any(Number), location: 'ON_BODY' }])
  })

  it('저장된 용량을 모른다고 바꾸면 비운다', async () => {
    savedBattery({ batteryWh: 74 })
    const bodies = capturePatch()
    const { w } = await open(EDIT)
    await vi.waitFor(() => expect(w.text()).toContain('74 Wh'))
    await press(w, '배터리 정보 수정')
    await press(w, '잘 모르겠어요')
    await vi.waitFor(() => expect(w.text()).toContain('추가 정보 필요'))
    await press(w, '저장')
    await vi.waitFor(() => expect(bodies).toHaveLength(1))
    expect(bodies[0]?.conditions).toEqual({})
  })

  it('이름을 바꾸고 모른다고 하면 저장된 용량도 비운다', async () => {
    savedBattery({ batteryWh: 74 })
    const bodies = capturePatch()
    const { w } = await open(EDIT)
    await vi.waitFor(() => expect(w.text()).toContain('74 Wh'))
    await field(w, '무엇을 챙기나요?').setValue('보조배터리')
    await vi.waitFor(() => expect(button(w, '배터리 정보 입력')).toBeDefined())
    await press(w, '저장')
    await press(w, '잘 모르겠어요')
    await vi.waitFor(() => expect(bodies).toHaveLength(1))
    expect(bodies[0]).toMatchObject({ name: '보조배터리', conditions: {} })
  })

  it('저장이 충돌하면 최신 용량으로 다시 채운다', async () => {
    savedBattery(null)
    const latest = { ...mockMyItems().items[5]!.item, conditions: { batteryWh: 100 }, version: 9 }
    server.use(
      http.patch('*/api/trips/:tripId/items/:itemId', () =>
        HttpResponse.json(
          {
            code: 'ITEM_VERSION_CONFLICT',
            message: '다른 곳에서 먼저 바꿨어요.',
            latest,
          },
          { status: 409 },
        ),
      ),
    )
    const { w } = await open(EDIT)
    await vi.waitFor(() => expect(button(w, '배터리 정보 입력')).toBeDefined())
    await press(w, '배터리 정보 입력')
    await enterCapacity(w, '10000')
    await press(w, '저장')
    await vi.waitFor(() => expect(w.text()).toContain('100 Wh'))
    expect(w.text()).not.toContain('10,000 mAh')
  })
})

describe('공용 짐 · 추가 조건 (#443)', () => {
  function sharedBattery() {
    const home = mockTripHome('tokyoTrip_42')
    Object.assign(home.sharedItems[0]!, { name: '보조배터리', location: 'CABIN' })
    server.use(http.get('*/api/trips/:tripId', () => HttpResponse.json(home)))
    return home.sharedItems[0]!.id
  }

  it('공용 짐 수정에서 수량 없이 용량만 받아 저장한다', async () => {
    const id = sharedBattery()
    const bodies = capturePatch()
    const { w } = await open(`/trips/tokyoTrip_42/shared-items/${id}`)
    await vi.waitFor(() => expect(button(w, '배터리 정보 입력')).toBeDefined())
    await press(w, '배터리 정보 입력')
    await enterCapacity(w, '10000')
    await press(w, '저장하기')
    await vi.waitFor(() => expect(bodies).toHaveLength(1))
    expect(bodies[0]).toEqual({
      version: expect.any(Number),
      conditions: { batteryMah: 10000, batteryVoltage: 3.7 },
    })
  })

  it('공용 짐 추가에서도 용량을 함께 보낸다', async () => {
    const bodies = captureCreate()
    const { w } = await open('/trips/tokyoTrip_42/shared-items/new')
    await field(w, '무엇을 가져가나요?').setValue('보조배터리')
    await vi.waitFor(() => expect(button(w, '배터리 정보 입력')).toBeDefined())
    await press(w, '배터리 정보 입력')
    await enterCapacity(w, '10000')
    await press(w, '공용 짐 추가')
    await vi.waitFor(() => expect(bodies).toHaveLength(1))
    expect(bodies[0]?.conditions).toEqual({ batteryMah: 10000, batteryVoltage: 3.7 })
  })
})
