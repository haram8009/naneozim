import { afterEach, describe, expect, it, onTestFinished, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { LONG_PRESS_MS } from '@/composables/useLongPressDrag'
import { createPinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import { delay, http, HttpResponse } from 'msw'
import type { components } from '@/api/schema'
import App from '@/App.vue'
import ProgressBar from '@/components/atoms/progress-bar/ProgressBar.vue'
import { createAppRouter } from '@/router'
import { mockMyItems } from '@/mocks/handlers'
import { server } from '@/mocks/server'
import { goToLogin } from '@/router/goToLogin'

type ErrorCode = components['schemas']['ErrorCode']
type ErrorResponse = components['schemas']['ErrorResponse']
type MyItemsResponse = components['schemas']['MyItemsResponse']
type UpdateItemRequest = components['schemas']['UpdateItemRequest']

vi.mock('@/router/goToLogin', () => ({ goToLogin: vi.fn<(path: string) => void>() }))

let wrapper: VueWrapper | undefined
afterEach(() => {
  wrapper?.unmount()
  vi.mocked(goToLogin).mockClear()
})

async function open(path = '/trips/tokyoTrip_42/my-items') {
  const router = createAppRouter(createMemoryHistory())
  wrapper = mount(App, { global: { plugins: [createPinia(), router] }, attachTo: document.body })
  await router.push(path)
  await router.isReady()
  await flushPromises()
  return { router, wrapper }
}

function myItemsAre(body: MyItemsResponse) {
  server.use(http.get('*/api/trips/:tripId/me/items', () => HttpResponse.json(body)))
}

function myItemsFail(status: number, code: ErrorCode, message: string) {
  server.use(
    http.get('*/api/trips/:tripId/me/items', () =>
      HttpResponse.json({ code, message } satisfies ErrorResponse, { status }),
    ),
  )
}

/** 이름이 붙은 칸(region)과 그 이름. 이름은 aria-labelledby가 가리키는 글자다. */
function regions(w: VueWrapper) {
  return w.findAll('section[aria-labelledby]').map((el) => {
    const id = el.attributes('aria-labelledby')
    return { name: w.get(`[id="${id}"]`).text(), el }
  })
}

/** 이름이 name으로 시작하는 칸. */
function region(w: VueWrapper, name: string) {
  const found = regions(w).find((r) => r.name.startsWith(name))
  if (!found) throw new Error(`'${name}' 칸이 없어요`)
  return found.el
}

/** 공용·필수·개인 묶음 제목. */
function groupHeadings(w: VueWrapper) {
  return regions(w)
    .map((r) => r.name)
    .filter((name) => /^(공용|필수|개인) /.test(name))
}

/** 이름으로 짐 줄을 찾는다. */
function row(w: VueWrapper, name: string) {
  return w.findAll('li').find((li) => li.text().includes(name))
}

describe('내 짐 · 종류별', () => {
  it('짐 수와 공용·필수·개인 묶음을 차례로 보여 준다', async () => {
    const { wrapper } = await open()
    expect(wrapper.text()).toContain('짐 9개')
    expect(groupHeadings(wrapper)).toEqual(['공용 2개', '필수 3개', '개인 4개'])
  })

  it('짐 줄 보조 글씨에 위치와 무게를 보여 준다', async () => {
    const { wrapper } = await open()
    expect(row(wrapper, '110V 어댑터')!.text()).toContain('기내 · 0.1 kg')
    expect(row(wrapper, '여권')!.text()).toContain('몸에 지님 · 예상 0.1 kg')
    expect(row(wrapper, '옷')!.text()).toContain('위탁 · 예상 2 kg')
  })

  it('무게를 모르는 짐은 위치만 보여 준다', async () => {
    const body: MyItemsResponse = mockMyItems()
    body.items[3]!.item.weightG = null
    myItemsAre(body)
    const { wrapper } = await open()
    const text = row(wrapper, '상비약')!.text()
    expect(text).toContain('위탁')
    expect(text).not.toContain('kg')
  })

  it('위치를 아직 고르지 않은 위험 품목은 무게만 보여 준다', async () => {
    const body: MyItemsResponse = mockMyItems()
    body.items[5]!.item.location = null
    myItemsAre(body)
    const { wrapper } = await open()
    const sub = row(wrapper, '보조배터리 10000mAh')!
      .findAll('span')
      .map((s) => s.text())
    expect(sub).toContain('예상 0.2 kg')
  })

  it('챙겼는지를 짐 이름이 붙은 체크 상자로 알린다', async () => {
    const { wrapper } = await open()
    const box = (name: string) =>
      row(wrapper, name)!.get<HTMLInputElement>(`input[type="checkbox"][aria-label="${name}"]`)
    expect(box('여권').element.checked).toBe(true)
    expect(box('상비약').element.checked).toBe(false)
  })

  it('짐이 없는 묶음은 보여 주지 않는다', async () => {
    const body: MyItemsResponse = mockMyItems()
    body.items = body.items.filter(({ item }) => item.category !== 'PERSONAL')
    myItemsAre(body)
    const { wrapper } = await open()
    expect(wrapper.text()).toContain('짐 5개')
    expect(groupHeadings(wrapper)).toEqual(['공용 2개', '필수 3개'])
  })

  it('불러오는 동안은 내용 없이 아래 탭만 보인다', async () => {
    server.use(
      http.get('*/api/trips/:tripId/me/items', async () => {
        await delay('infinite')
        return HttpResponse.json({})
      }),
    )
    const { wrapper } = await open()
    expect(wrapper.text()).not.toContain('짐 9개')
    expect(wrapper.find('h2').exists()).toBe(false)
    expect(wrapper.get('nav').text()).toContain('내 짐')
  })

  it('NT08 멤버가 아닌 여행방이면 토스트를 띄우고 내 여행으로 보낸다', async () => {
    myItemsFail(404, 'TRIP_NOT_FOUND', '여행방을 찾을 수 없어요.')
    const { router, wrapper } = await open()
    expect(wrapper.get('[role="status"]').text()).toBe('여행방을 찾을 수 없어요.')
    await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('trips'))
  })

  it('NT08 로그인이 끊겼으면 이 화면으로 돌아오게 로그인으로 보낸다', async () => {
    myItemsFail(401, 'UNAUTHENTICATED', '로그인이 필요해요.')
    await open()
    expect(goToLogin).toHaveBeenCalledWith('/trips/tokyoTrip_42/my-items')
  })

  it('그 밖의 오류는 서버 문구를 토스트로 띄운다', async () => {
    myItemsFail(500, 'INTERNAL_ERROR', '잠시 후 다시 시도해 주세요.')
    const { router, wrapper } = await open()
    expect(wrapper.get('[role="status"]').text()).toBe('잠시 후 다시 시도해 주세요.')
    expect(router.currentRoute.value.fullPath).toBe('/trips/tokyoTrip_42/my-items')
  })
})

describe('내 짐 · 맨 위 요약', () => {
  it('챙긴 개수와 확정 상태를 보이고 퍼센트는 진행 막대로 전달한다', async () => {
    const { wrapper } = await open()
    const summary = region(wrapper, '챙긴 짐')
    expect(summary.text()).toContain('9개 중 5개 챙김')
    expect(summary.text()).not.toContain('%')
    expect(summary.text()).toContain('확정 전')
    expect(summary.get('[role="progressbar"]').attributes('aria-valuenow')).toBe('55')
  })

  it('목록을 확정했으면 확정함 칩을 보여 준다', async () => {
    const body: MyItemsResponse = mockMyItems()
    body.confirmedAt = '2026-12-10T09:00:00Z'
    myItemsAre(body)
    const { wrapper } = await open()
    const text = region(wrapper, '챙긴 짐').text()
    expect(text).toContain('확정함')
    expect(text).not.toContain('확정 전')
  })

  it('짐이 없으면 빈 목록임을 안내한다', async () => {
    const body: MyItemsResponse = mockMyItems()
    body.items = []
    myItemsAre(body)
    const { wrapper } = await open()
    const text = region(wrapper, '챙긴 짐').text()
    expect(text).toContain('아직 짐이 없어요')
    expect(text).not.toContain('%')
  })
})

describe('내 짐 · 내 가방 칸', () => {
  function bagCard(w: VueWrapper) {
    return region(w, '내 가방')
  }

  it('기내·위탁 합계와 허용량을 보여 준다', async () => {
    const { wrapper } = await open()
    const text = bagCard(wrapper).text()
    expect(text).toContain('내 가방')
    expect(text).toContain('허용량 수정')
    expect(text).toContain('기내')
    expect(text).toContain('0.6 / 7 kg')
    expect(text).toContain('위탁')
    expect(text).toContain('3.5 / 15 kg')
    expect(text).not.toContain('넘음')
  })

  it('허용량을 넘은 줄에 넘은 무게를 붙인다', async () => {
    const body: MyItemsResponse = mockMyItems()
    body.bag = { cabinTotalG: 600, checkedTotalG: 16200, cabinOverG: 0, checkedOverG: 1200 }
    myItemsAre(body)
    const { wrapper } = await open()
    const text = bagCard(wrapper).text()
    expect(text).toContain('16.2 / 15 kg')
    expect(text).toContain('1.2 kg 넘음')
    expect(text.match(/넘음/g)).toHaveLength(1)
  })

  it('허용량을 넘은 줄의 막대는 끝까지 채워 넘음으로 칠한다', async () => {
    const body: MyItemsResponse = mockMyItems()
    body.bag = { cabinTotalG: 600, checkedTotalG: 16200, cabinOverG: 0, checkedOverG: 1200 }
    myItemsAre(body)
    const { wrapper } = await open()
    const bars = wrapper
      .findAllComponents(ProgressBar)
      .filter((bar) => bagCard(wrapper).element.contains(bar.element))
      .map((bar) => ({ value: bar.props('value'), tone: bar.props('tone') }))
    expect(bars).toEqual([
      { value: expect.closeTo(8.57, 2), tone: 'brand' },
      { value: 100, tone: 'danger' },
    ])
  })

  it('허용량을 넣지 않았으면 허용량 넣기 안내를 보여 준다', async () => {
    const body: MyItemsResponse = mockMyItems()
    body.baggage = null
    myItemsAre(body)
    const { wrapper } = await open()
    const text = bagCard(wrapper).text()
    expect(text).toContain('비행기를 타면 수하물 허용량을 넣어 주세요.')
    expect(text).toContain('허용량 넣기')
    expect(text).toContain("비행기를 안 타면 '허용량 넣기'에서 '항공편 없음'을 골라요.")
    expect(text).not.toContain('허용량 수정')
    expect(text).not.toContain('기내')
  })

  it('허용량이 비어 온 줄은 그리지 않는다', async () => {
    const body: MyItemsResponse = mockMyItems()
    body.baggage = {
      noFlight: false,
      cabinAllowanceG: null,
      checkedAllowanceG: 15000,
      bagWeightG: 0,
    }
    myItemsAre(body)
    const { wrapper } = await open()
    const text = bagCard(wrapper).text()
    expect(text).not.toContain('기내')
    expect(text).toContain('3.5 / 15 kg')
  })

  it('위탁 허용량이 0kg이면 위탁 줄을 그리지 않는다', async () => {
    const body: MyItemsResponse = mockMyItems()
    body.baggage = { noFlight: false, cabinAllowanceG: 7000, checkedAllowanceG: 0, bagWeightG: 0 }
    myItemsAre(body)
    const { wrapper } = await open()
    const text = bagCard(wrapper).text()
    expect(text).toContain('0.6 / 7 kg')
    expect(text).not.toContain('위탁')
  })

  it('항공편 없음이면 막대 대신 한 줄을 보여 준다', async () => {
    const body: MyItemsResponse = mockMyItems()
    body.baggage = { noFlight: true, cabinAllowanceG: null, checkedAllowanceG: null, bagWeightG: 0 }
    myItemsAre(body)
    const { wrapper } = await open()
    const text = bagCard(wrapper).text()
    expect(text).toContain('항공편 없음 · 무게 제한 없이 챙겨요')
    expect(text).not.toContain('기내')
    const link = bagCard(wrapper)
      .findAll('a')
      .find((a) => a.text().includes('허용량 수정'))
    expect(link?.attributes('href')).toBe('/trips/tokyoTrip_42/my-items/baggage')
  })

  it('허용량 수정 링크의 이름에는 꺾쇠 기호를 읽히지 않는다', async () => {
    const { wrapper } = await open()
    const link = bagCard(wrapper)
      .findAll('a')
      .find((a) => a.text().includes('허용량 수정'))
    expect(link?.get('[aria-hidden="true"]').text()).toBe('›')
  })

  it('허용량 수정을 누르면 수하물 허용량 화면이 열린다', async () => {
    const { router, wrapper } = await open()
    const link = bagCard(wrapper)
      .findAll('a')
      .find((a) => a.text().includes('허용량 수정'))
    expect(link?.attributes('href')).toBe('/trips/tokyoTrip_42/my-items/baggage')
    await link!.trigger('click')
    await vi.waitFor(() =>
      expect(router.currentRoute.value.fullPath).toBe('/trips/tokyoTrip_42/my-items/baggage'),
    )
  })

  it('허용량이 없으면 허용량 넣기를 눌러 수하물 허용량 화면이 열린다', async () => {
    const body: MyItemsResponse = mockMyItems()
    body.baggage = null
    myItemsAre(body)
    const { router, wrapper } = await open()
    const link = bagCard(wrapper)
      .findAll('a')
      .find((a) => a.text() === '허용량 넣기')
    expect(link?.attributes('href')).toBe('/trips/tokyoTrip_42/my-items/baggage')
    await link!.trigger('click')
    await vi.waitFor(() =>
      expect(router.currentRoute.value.fullPath).toBe('/trips/tokyoTrip_42/my-items/baggage'),
    )
  })
})

/** 보조배터리(6번째 줄)를 위탁에 둔 응답. 위탁은 금지, 기내·몸에 지님은 조건부 허용. */
function batteryInChecked(): MyItemsResponse {
  const body: MyItemsResponse = mockMyItems()
  const battery = body.items[5]!
  battery.item.location = 'CHECKED'
  const verdict = (result: components['schemas']['CarriageResult']) => ({
    result,
    note: null,
    sourceUrl: null,
    effectiveDate: null,
    reasons: [],
  })
  battery.carriage = {
    CABIN: verdict('LIMITED'),
    CHECKED: verdict('FORBIDDEN'),
    ON_BODY: verdict('LIMITED'),
  }
  return body
}

describe('내 짐 · 줄의 문제 표시', () => {
  it('입력 조건을 충족한 보조배터리는 조건 경고 대신 위치와 무게를 보여 준다', async () => {
    const body = batteryInChecked()
    body.items[5]!.item.location = 'CABIN'
    body.confirmWarnings = [{ type: 'CARRIAGE_LIMITED', itemId: body.items[0]!.item.id }]
    myItemsAre(body)
    const { wrapper } = await open()
    const text = row(wrapper, '보조배터리 10000mAh')!.text()
    expect(text).not.toContain('조건이 있어요')
    expect(text).toContain('기내 · 예상 0.2 kg')
  })

  it('금지된 위치에 둔 짐은 보조 글씨 대신 넣을 수 없다고 보여 준다', async () => {
    myItemsAre(batteryInChecked())
    const { wrapper } = await open()
    const text = row(wrapper, '보조배터리 10000mAh')!.text()
    expect(text).toContain('위탁에 넣을 수 없어요')
    expect(text).not.toContain('예상 0.2 kg')
  })

  it('위치를 고르지 않아 막힌 위험 품목은 위치를 고르라고 보여 준다', async () => {
    const body = batteryInChecked()
    body.items[5]!.item.location = null
    body.confirmBlockers = [{ type: 'LOCATION_REQUIRED', itemId: body.items[5]!.item.id }]
    myItemsAre(body)
    const { wrapper } = await open()
    expect(row(wrapper, '보조배터리 10000mAh')!.text()).toContain('어디에 넣을지 골라 주세요')
  })

  it('항공편 없음이면 반입 문제를 보여 주지 않는다', async () => {
    const body = batteryInChecked()
    body.items[5]!.carriage = null
    body.baggage = { noFlight: true, cabinAllowanceG: null, checkedAllowanceG: null, bagWeightG: 0 }
    myItemsAre(body)
    const { wrapper } = await open()
    expect(row(wrapper, '보조배터리 10000mAh')!.text()).toContain('위탁 · 예상 0.2 kg')
  })
})

/** 가방별 묶음 제목. */
function bagHeadings(w: VueWrapper) {
  return regions(w)
    .map((r) => r.name)
    .filter((name) => /^(위치 고르기|기내|위탁|몸에 지님) /.test(name))
}

async function chooseView(w: VueWrapper, label: '종류별' | '가방별') {
  const radio = w
    .findAll('label')
    .find((l) => l.text() === label)!
    .get('input')
  await radio.setValue(true)
  await flushPromises()
}

describe('내 짐 · 보기 바꾸기', () => {
  it('처음에는 종류별 보기가 골라져 있다', async () => {
    const { wrapper } = await open()
    const radios = wrapper.get('fieldset').findAll('input[type="radio"]')
    expect(radios.map((r) => (r.element as HTMLInputElement).checked)).toEqual([true, false])
    expect(wrapper.get('fieldset legend').text()).toBe('보기')
  })

  it('가방별을 고르면 기내·위탁·몸에 지님 묶음에 개수와 합계를 쓴다', async () => {
    const { wrapper } = await open()
    await chooseView(wrapper, '가방별')
    expect(bagHeadings(wrapper)).toEqual([
      '기내 4개 · 0.6 kg',
      '위탁 4개 · 3.5 kg',
      '몸에 지님 1개 · 무게 제외',
    ])
    expect(groupHeadings(wrapper)).toEqual([])
  })

  it('가방별 보기의 보조 글씨는 분류와 무게다(개인 짐은 무게만)', async () => {
    const { wrapper } = await open()
    await chooseView(wrapper, '가방별')
    expect(row(wrapper, '110V 어댑터')!.text()).toContain('공용 · 0.1 kg')
    expect(row(wrapper, '여권')!.text()).toContain('필수 · 예상 0.1 kg')
    const sub = row(wrapper, '운동화')!.text()
    expect(sub).toContain('예상 0.5 kg')
    expect(sub).not.toContain('개인')
  })

  it('위치를 고르지 않은 짐은 맨 위 위치 고르기 묶음에 둔다', async () => {
    const body = batteryInChecked()
    body.items[5]!.item.location = null
    myItemsAre(body)
    const { wrapper } = await open()
    await chooseView(wrapper, '가방별')
    expect(bagHeadings(wrapper)[0]).toBe('위치 고르기 1개')
  })

  it('항공편 없음이면 위치 없는 짐을 맨 아래 위치 없음 묶음에 둔다', async () => {
    const body = batteryInChecked()
    body.items[5]!.item.location = null
    body.items[5]!.carriage = null
    body.baggage = { noFlight: true, cabinAllowanceG: null, checkedAllowanceG: null, bagWeightG: 0 }
    myItemsAre(body)
    const { wrapper } = await open()
    await chooseView(wrapper, '가방별')
    expect(wrapper.text()).not.toContain('위치 고르기')
    const names = regions(wrapper).map((r) => r.name)
    expect(names[names.length - 1]).toBe('위치 없음 1개')
  })

  it('가방별에서도 줄의 문제를 같게 보여 준다', async () => {
    myItemsAre(batteryInChecked())
    const { wrapper } = await open()
    await chooseView(wrapper, '가방별')
    expect(row(wrapper, '보조배터리 10000mAh')!.text()).toContain('위탁에 넣을 수 없어요')
  })

  it('종류별로 돌아오면 공용·필수·개인 묶음이 다시 보인다', async () => {
    const { wrapper } = await open()
    await chooseView(wrapper, '가방별')
    await chooseView(wrapper, '종류별')
    expect(groupHeadings(wrapper)).toEqual(['공용 2개', '필수 3개', '개인 4개'])
  })
})

/** 이름으로 버튼을 찾는다. */
function button(w: VueWrapper, name: string) {
  const found = w.findAll('button').find((b) => b.text() === name)
  if (!found) throw new Error(`'${name}' 버튼이 없어요`)
  return found
}

/** 내 짐 GET을 부른 횟수를 센다. 매번 body()를 돌려준다. */
function countMyItems(body: () => MyItemsResponse) {
  const count = { value: 0 }
  server.use(
    http.get('*/api/trips/:tripId/me/items', () => {
      count.value += 1
      return HttpResponse.json(body())
    }),
  )
  return count
}

describe('내 짐 · 바로 고치기', () => {
  it('금지된 줄의 기내로를 누르면 기내로 옮기고 목록을 다시 부른다', async () => {
    const gets = countMyItems(batteryInChecked)
    const patches: { itemId: string; body: UpdateItemRequest }[] = []
    server.use(
      http.patch('*/api/trips/:tripId/items/:itemId', async ({ request, params }) => {
        patches.push({
          itemId: String(params.itemId),
          body: (await request.json()) as UpdateItemRequest,
        })
        return HttpResponse.json(mockMyItems().items[5]!.item)
      }),
    )
    const { wrapper } = await open()
    await row(wrapper, '보조배터리 10000mAh')!.get('button').trigger('click')
    await flushPromises()
    expect(patches).toEqual([{ itemId: '201', body: { version: 0, location: 'CABIN' } }])
    expect(gets.value).toBe(2)
    // 버튼은 문제가 사라지며 없어지므로 포커스를 그 줄의 이름 링크로 옮긴다.
    expect(document.activeElement).toBe(row(wrapper, '보조배터리 10000mAh')!.get('a').element)
  })

  it('기내로 버튼의 이름에 짐 이름을 붙인다', async () => {
    myItemsAre(batteryInChecked())
    const { wrapper } = await open()
    expect(row(wrapper, '보조배터리 10000mAh')!.get('button').attributes('aria-label')).toBe(
      '보조배터리 10000mAh 기내로 옮기기',
    )
  })

  it('짐이 먼저 바뀌었으면 서버 문구를 토스트로 띄우고 다시 부른다', async () => {
    const gets = countMyItems(batteryInChecked)
    server.use(
      http.patch('*/api/trips/:tripId/items/:itemId', () =>
        HttpResponse.json(
          {
            code: 'ITEM_VERSION_CONFLICT',
            message: '다른 멤버가 먼저 바꿨어요.',
            latest: mockMyItems().items[5]!.item,
          },
          { status: 409 },
        ),
      ),
    )
    const { wrapper } = await open()
    await row(wrapper, '보조배터리 10000mAh')!.get('button').trigger('click')
    await flushPromises()
    expect(wrapper.get('[role="status"]').text()).toBe('다른 멤버가 먼저 바꿨어요.')
    expect(gets.value).toBe(2)
  })
  it('짐을 옮기다 로그인이 끊겼으면 로그인으로 보내고 다시 부르지 않는다', async () => {
    const gets = countMyItems(batteryInChecked)
    server.use(
      http.patch('*/api/trips/:tripId/items/:itemId', () =>
        HttpResponse.json(
          { code: 'UNAUTHENTICATED', message: '로그인이 필요해요.' } satisfies ErrorResponse,
          { status: 401 },
        ),
      ),
    )
    const { wrapper } = await open()
    await row(wrapper, '보조배터리 10000mAh')!.get('button').trigger('click')
    await flushPromises()
    expect(goToLogin).toHaveBeenCalledTimes(1)
    expect(gets.value).toBe(1)
  })
})

/** 확정 요청을 기록한다. */
function recordConfirmation() {
  const calls: string[] = []
  server.use(
    http.post('*/api/trips/:tripId/me/confirmation', () => {
      calls.push('POST')
      return HttpResponse.json({ confirmedAt: '2026-12-13T09:00:00Z' })
    }),
    http.delete('*/api/trips/:tripId/me/confirmation', () => {
      calls.push('DELETE')
      return new HttpResponse(null, { status: 204 })
    }),
  )
  return calls
}

function withWarnings(): MyItemsResponse {
  const body = batteryInChecked()
  body.warningVersion = 'review-2'
  body.items[5]!.carriage!.CHECKED.result = 'NEEDS_REVIEW'
  body.bag.checkedOverG = 800
  body.confirmWarnings = [
    { type: 'CARRIAGE_NEEDS_REVIEW', itemId: 201 },
    { type: 'OVERWEIGHT', itemId: null },
  ]
  return body
}

/** 스크롤한 요소를 모은다. jsdom에는 scrollIntoView가 없어 테스트 동안만 둔다. */
function watchScroll() {
  const scrolled: Element[] = []
  Element.prototype.scrollIntoView = function (this: Element) {
    scrolled.push(this)
  }
  onTestFinished(() => {
    delete (Element.prototype as Partial<Element>).scrollIntoView
  })
  return scrolled
}

function sheet(w: VueWrapper) {
  return w.find('[role="dialog"]')
}

describe('내 짐 · 목록 확정', () => {
  it('확인할 짐이 없으면 목록 확정을 눌러 바로 확정하고 다시 부른다', async () => {
    const calls = recordConfirmation()
    const gets = countMyItems(mockMyItems)
    const { wrapper } = await open()
    await button(wrapper, '목록 확정').trigger('click')
    await flushPromises()
    expect(sheet(wrapper).exists()).toBe(false)
    expect(calls).toEqual(['POST'])
    expect(gets.value).toBe(2)
  })

  it('NT22 NT58 확인할 짐이 있으면 시트에 짐마다 이유를 보이고 그대로 확정으로 확정한다', async () => {
    const calls = recordConfirmation()
    myItemsAre(withWarnings())
    const { wrapper } = await open()
    await button(wrapper, '목록 확정').trigger('click')
    expect(calls).toEqual([])
    const dialog = sheet(wrapper)
    expect(dialog.get('h2').text()).toBe('확인할 짐이 2개 있어요')
    expect(dialog.findAll('li').map((li) => li.text())).toEqual([
      '보조배터리 10000mAh확인 필요',
      '위탁0.8 kg 넘어요',
    ])
    expect(dialog.text()).toContain('그대로 확정해도 나중에 고칠 수 있어요.')
    await button(wrapper, '그대로 확정').trigger('click')
    await flushPromises()
    expect(calls).toEqual(['POST'])
    expect(sheet(wrapper).exists()).toBe(false)
  })

  it('시트를 취소하면 확정하지 않고 목록 확정 버튼으로 포커스를 돌려준다', async () => {
    const calls = recordConfirmation()
    myItemsAre(withWarnings())
    const { wrapper } = await open()
    await button(wrapper, '목록 확정').trigger('click')
    expect(wrapper.get('main').attributes('inert')).toBeDefined()
    await button(wrapper, '취소').trigger('click')
    await flushPromises()
    expect(sheet(wrapper).exists()).toBe(false)
    expect(calls).toEqual([])
    expect(document.activeElement).toBe(button(wrapper, '목록 확정').element)
  })

  it('NT21 NT27 위치를 건너뛰어도 확정되지 않고 다시 열어 수정할 수 있다', async () => {
    const calls = recordConfirmation()
    const body = batteryInChecked()
    body.items[5]!.item.location = null
    body.confirmBlockers = [{ type: 'LOCATION_REQUIRED', itemId: 201 }]
    myItemsAre(body)
    const { wrapper, router } = await open()
    await button(wrapper, '목록 확정').trigger('click')
    await button(wrapper, '하나씩 정리하기').trigger('click')
    await button(wrapper, '건너뛰기').trigger('click')
    expect(sheet(wrapper).text()).toContain('미해결')
    expect(sheet(wrapper).text()).not.toContain('그대로 확정')
    expect(calls).toEqual([])
    await sheet(wrapper).get('li button').trigger('click')
    await button(wrapper, '짐 수정하기').trigger('click')
    await vi.waitFor(() => expect(router.currentRoute.value.params.itemId).toBe('201'), {
      timeout: 5000,
    })
    await flushPromises()
    const changes: unknown[] = []
    server.use(
      http.patch('*/api/trips/:tripId/items/:itemId', async ({ request }) => {
        changes.push(await request.json())
        body.items[5]!.item.location = 'CABIN'
        body.confirmBlockers = []
        return HttpResponse.json(body.items[5]!.item)
      }),
    )
    const cabin = wrapper.findAll('label').find((label) => label.text() === '기내')!
    await cabin.get('input').setValue(true)
    await button(wrapper, '저장').trigger('click')
    await vi.waitFor(() => expect(sheet(wrapper).text()).toContain('정리 끝'))
    expect(changes).toEqual([{ version: body.items[5]!.item.version, location: 'CABIN' }])
    expect(calls).toEqual([])
  })

  it('NT22 경고를 직접 승인하면 확인한 버전을 보낸다', async () => {
    myItemsAre(withWarnings())
    const approvals: unknown[] = []
    server.use(
      http.post('*/api/trips/:tripId/me/confirmation', async ({ request }) => {
        approvals.push(await request.text())
        return HttpResponse.json({ confirmedAt: '2026-12-13T09:00:00Z' })
      }),
    )
    const { wrapper } = await open()
    await button(wrapper, '목록 확정').trigger('click')
    await button(wrapper, '그대로 확정').trigger('click')
    await flushPromises()
    expect(approvals).toEqual([JSON.stringify({ warningVersion: 'review-2' })])
  })

  async function assignAfterConfirmation(impact: '차단' | '경고' | '영향 없음') {
    const body: MyItemsResponse = mockMyItems()
    const shared = body.items.shift()!
    body.confirmedAt = '2026-12-10T09:00:00Z'
    myItemsAre(body)
    const approvals: string[] = []
    server.use(
      http.post('*/api/trips/:tripId/me/confirmation', async ({ request }) => {
        approvals.push(await request.text())
        body.confirmedAt = '2026-12-13T09:00:00Z'
        return HttpResponse.json({ confirmedAt: body.confirmedAt })
      }),
    )
    const { wrapper } = await open()
    expect(wrapper.text()).toContain('확정 취소')
    expect(wrapper.text()).not.toContain(shared.item.name)
    body.items.unshift(shared)
    const itemId = shared.item.id
    if (impact === '차단') {
      body.confirmedAt = null
      shared.item.location = null
      body.confirmBlockers = [{ type: 'LOCATION_REQUIRED', itemId }]
    } else if (impact === '경고') {
      body.confirmedAt = null
      body.confirmWarnings = [{ type: 'CARRIAGE_NEEDS_REVIEW', itemId }]
      body.warningVersion = 'assigned'
    }
    document.dispatchEvent(new Event('visibilitychange'))
    await flushPromises()
    expect(wrapper.text()).toContain(shared.item.name)
    expect(approvals).toEqual([])
    return { wrapper, shared, approvals }
  }

  it('NT24 영향 없는 공용 짐을 배정받으면 확정을 유지한다', async () => {
    const { wrapper } = await assignAfterConfirmation('영향 없음')
    expect(wrapper.text()).toContain('확정 취소')
    expect(wrapper.text()).not.toContain('확인할 짐 보기')
  })

  it('NT24 배정받은 공용 짐의 위치가 필요하면 확정이 풀리고 재확정이 막힌다', async () => {
    const { wrapper, shared, approvals } = await assignAfterConfirmation('차단')
    expect(wrapper.text()).not.toContain('확정 취소')
    await button(wrapper, '목록 확정').trigger('click')
    expect(sheet(wrapper).text()).toContain(shared.item.name)
    expect(sheet(wrapper).text()).not.toContain('그대로 확정')
    expect(approvals).toEqual([])
  })

  it('NT24 배정으로 생긴 경고를 다시 승인하고 확정 후에도 열어 본다', async () => {
    const { wrapper, shared, approvals } = await assignAfterConfirmation('경고')
    expect(wrapper.text()).not.toContain('확정 취소')
    await button(wrapper, '목록 확정').trigger('click')
    expect(sheet(wrapper).text()).toContain(shared.item.name)
    expect(approvals).toEqual([])
    await button(wrapper, '그대로 확정').trigger('click')
    await flushPromises()
    expect(approvals).toEqual([JSON.stringify({ warningVersion: 'assigned' })])
    expect(wrapper.text()).toContain('확정 취소')
    await button(wrapper, '확인할 짐 보기').trigger('click')
    expect(sheet(wrapper).text()).toContain(shared.item.name)
    expect(sheet(wrapper).text()).not.toContain('그대로 확정')
    await button(wrapper, '닫기').trigger('click')
    await flushPromises()
    expect(document.activeElement).toBe(button(wrapper, '확인할 짐 보기').element)
  })

  it('합산 수량 초과로 확정이 막히면 허용 수량과 출처를 열어 본다', async () => {
    const body = batteryInChecked()
    body.confirmBlockers = [{ type: 'CARRIAGE_FORBIDDEN', itemId: 201 }]
    body.items[5]!.carriage!.CHECKED.reasons = [
      {
        code: 'QUANTITY_EXCEEDED',
        totalQuantity: 5,
        maxQuantity: 3,
        note: '수량 제한',
        effectiveDate: '2026-12-01',
        sourceUrl: 'https://example.org/rule',
      },
    ]
    myItemsAre(body)
    const { wrapper } = await open()
    await button(wrapper, '목록 확정').trigger('click')
    await button(wrapper, '하나씩 정리하기').trigger('click')
    expect(sheet(wrapper).text()).toContain('허용 3개 · 2개 초과')
    expect(sheet(wrapper).get('a').attributes('href')).toBe('https://example.org/rule')
    expect(sheet(wrapper).text()).not.toContain('그대로 확정')
  })

  it('허용량이 없어 막혔으면 내 가방 칸으로 스크롤한다', async () => {
    recordConfirmation()
    const body: MyItemsResponse = mockMyItems()
    body.baggage = null
    body.confirmBlockers = [{ type: 'BAGGAGE_MISSING', itemId: null }]
    myItemsAre(body)
    const scrolled = watchScroll()
    const { wrapper } = await open()
    await button(wrapper, '목록 확정').trigger('click')
    expect(scrolled).toEqual([region(wrapper, '내 가방').element])
  })

  it('NT70 항공편 없음이면 위치 없는 위험 품목이 있어도 바로 확정한다', async () => {
    const calls = recordConfirmation()
    const body = batteryInChecked()
    body.items[5]!.item.location = null
    body.items[5]!.carriage = null
    body.baggage = { noFlight: true, cabinAllowanceG: null, checkedAllowanceG: null, bagWeightG: 0 }
    myItemsAre(body)
    const { wrapper } = await open()
    await button(wrapper, '목록 확정').trigger('click')
    await flushPromises()
    expect(calls).toEqual(['POST'])
  })

  it('확정하는 사이 막는 것이 생기면 서버 문구를 띄우고 다시 불러 그 줄로 스크롤한다', async () => {
    const gets = countMyItems(mockMyItems)
    server.use(
      http.post('*/api/trips/:tripId/me/confirmation', () =>
        HttpResponse.json(
          {
            code: 'CONFIRMATION_BLOCKED',
            message: '확정할 수 없어요.',
            latest: [{ type: 'WEIGHT_MISSING', itemId: 202 }],
          },
          { status: 409 },
        ),
      ),
    )
    const scrolled = watchScroll()
    const { wrapper } = await open()
    await button(wrapper, '목록 확정').trigger('click')
    await flushPromises()
    expect(wrapper.get('[role="status"]').text()).toBe('확정할 수 없어요.')
    expect(gets.value).toBe(2)
    expect(scrolled).toEqual([row(wrapper, '옷')!.element])
  })

  it('확정하다 로그인이 끊겼으면 로그인으로 보내고 다시 부르지 않는다', async () => {
    const gets = countMyItems(mockMyItems)
    server.use(
      http.post('*/api/trips/:tripId/me/confirmation', () =>
        HttpResponse.json(
          { code: 'UNAUTHENTICATED', message: '로그인이 필요해요.' } satisfies ErrorResponse,
          { status: 401 },
        ),
      ),
    )
    const { wrapper } = await open()
    await button(wrapper, '목록 확정').trigger('click')
    await flushPromises()
    expect(goToLogin).toHaveBeenCalledTimes(1)
    expect(gets.value).toBe(1)
  })

  it('시트가 열린 사이 다시 불러 확인할 짐이 없어지면 확정하지 않고 시트를 닫는다', async () => {
    const calls = recordConfirmation()
    let body = withWarnings()
    server.use(http.get('*/api/trips/:tripId/me/items', () => HttpResponse.json(body)))
    const { wrapper } = await open()
    await button(wrapper, '목록 확정').trigger('click')
    expect(sheet(wrapper).exists()).toBe(true)
    body = mockMyItems()
    // 탭이 숨었다 다시 보이면 바로 다시 부른다(ADR 0005).
    const visibility = vi.spyOn(document, 'visibilityState', 'get')
    visibility.mockReturnValue('hidden')
    document.dispatchEvent(new Event('visibilitychange'))
    visibility.mockReturnValue('visible')
    document.dispatchEvent(new Event('visibilitychange'))
    await flushPromises()
    visibility.mockRestore()
    expect(sheet(wrapper).exists()).toBe(false)
    expect(calls).toEqual([])
  })

  it('확정이 그 밖의 오류로 끝나면 토스트를 띄우고 포커스를 목록 확정으로 돌려준다', async () => {
    server.use(
      http.post('*/api/trips/:tripId/me/confirmation', () =>
        HttpResponse.json(
          {
            code: 'INTERNAL_ERROR',
            message: '잠시 후 다시 시도해 주세요.',
          } satisfies ErrorResponse,
          { status: 500 },
        ),
      ),
    )
    myItemsAre(withWarnings())
    const { wrapper } = await open()
    await button(wrapper, '목록 확정').trigger('click')
    await button(wrapper, '그대로 확정').trigger('click')
    await flushPromises()
    expect(wrapper.get('[role="status"]').text()).toBe('잠시 후 다시 시도해 주세요.')
    expect(document.activeElement).toBe(button(wrapper, '목록 확정').element)
  })

  it('그대로 확정하면 같은 자리 버튼이 확정 취소가 되고 포커스가 그 버튼에 남는다', async () => {
    let confirmedAt: string | null = null
    server.use(
      http.get('*/api/trips/:tripId/me/items', () =>
        HttpResponse.json({ ...withWarnings(), confirmedAt }),
      ),
      http.post('*/api/trips/:tripId/me/confirmation', () => {
        confirmedAt = '2026-12-13T09:00:00Z'
        return HttpResponse.json({ confirmedAt })
      }),
    )
    const { wrapper } = await open()
    await button(wrapper, '목록 확정').trigger('click')
    await button(wrapper, '그대로 확정').trigger('click')
    await flushPromises()
    expect(document.activeElement).toBe(button(wrapper, '확정 취소').element)
  })

  it('확정하는 동안 목록 확정을 다시 누를 수 없다', async () => {
    server.use(
      http.post('*/api/trips/:tripId/me/confirmation', async () => {
        await delay('infinite')
        return HttpResponse.json({})
      }),
    )
    const { wrapper } = await open()
    await button(wrapper, '목록 확정').trigger('click')
    await flushPromises()
    expect(button(wrapper, '목록 확정').attributes('disabled')).toBeDefined()
  })

  it('확정한 뒤에는 같은 자리의 확정 취소로 확정을 풀고 다시 부른다', async () => {
    const calls = recordConfirmation()
    const confirmed = (): MyItemsResponse => ({
      ...mockMyItems(),
      confirmedAt: '2026-12-13T09:00:00Z',
    })
    const gets = countMyItems(confirmed)
    const { wrapper } = await open()
    expect(wrapper.findAll('button').some((b) => b.text() === '목록 확정')).toBe(false)
    await button(wrapper, '확정 취소').trigger('click')
    await flushPromises()
    expect(calls).toEqual(['DELETE'])
    expect(gets.value).toBe(2)
  })
})

const HINT = '짐을 꾹 눌러 다른 가방으로 옮길 수 있어요'

describe('내 짐 · 꾹 눌러 끌어 옮기기', () => {
  /** 손가락 아래 칸. null이면 칸 밖. */
  let pointed: string | null = null
  const original = document.elementFromPoint
  afterEach(() => {
    pointed = null
    document.elementFromPoint = original
    vi.useRealTimers()
    localStorage.clear()
  })

  function pointer(type: string) {
    window.dispatchEvent(
      new PointerEvent(type, { clientX: 50, clientY: 50, button: 0, isPrimary: true }),
    )
  }

  /** 짐 줄을 꾹 눌러 든다. 손을 떼지 않는다. */
  async function lift(w: VueWrapper, name: string) {
    document.elementFromPoint = () =>
      pointed ? document.querySelector(`[data-drop-location="${pointed}"]`) : document.body
    vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'] })
    row(w, name)!
      .get('a')
      .element.dispatchEvent(
        new PointerEvent('pointerdown', {
          clientX: 50,
          clientY: 50,
          button: 0,
          isPrimary: true,
          bubbles: true,
        }),
      )
    vi.advanceTimersByTime(LONG_PRESS_MS)
    await flushPromises()
  }

  /** 든 짐을 location 칸 위로 옮겨 놓는다. */
  async function dropOn(location: string | null) {
    pointed = location
    pointer('pointermove')
    pointer('pointerup')
    vi.runOnlyPendingTimers()
    vi.useRealTimers()
    await flushPromises()
  }

  function patchesTo() {
    const patches: { itemId: string; body: UpdateItemRequest }[] = []
    server.use(
      http.patch('*/api/trips/:tripId/items/:itemId', async ({ request, params }) => {
        patches.push({
          itemId: String(params.itemId),
          body: (await request.json()) as UpdateItemRequest,
        })
        return HttpResponse.json(mockMyItems().items[5]!.item)
      }),
    )
    return patches
  }

  it('꾹 누르면 위쪽 요약 자리에 놓을 곳 세 칸이 뜨고 줄은 제자리에서 들린다', async () => {
    myItemsAre(batteryInChecked())
    const { wrapper } = await open()
    await lift(wrapper, '보조배터리 10000mAh')
    expect(wrapper.text()).toContain('어느 가방에 넣을까요?')
    expect(wrapper.findAll('[data-drop-location]')).toHaveLength(3)
    expect(wrapper.find('h1').exists()).toBe(false)
    expect(wrapper.findComponent(ProgressBar).exists()).toBe(false)
    expect(wrapper.text()).not.toContain('종류별')
    expect(row(wrapper, '보조배터리 10000mAh')!.attributes('data-lifted')).toBe('true')
    await dropOn(null)
  })

  it('놓을 곳 칸마다 놓으면 바뀌는 것을 미리 보인다', async () => {
    myItemsAre(batteryInChecked())
    const { wrapper } = await open()
    await lift(wrapper, '보조배터리 10000mAh')
    const zones = wrapper.findAll('[data-drop-location]').map((zone) => zone.text())
    expect(zones[1]).toContain('지금 여기')
    expect(zones[2]).toContain('무게에서')
    await dropOn(null)
  })

  it('칸에 놓으면 그 위치로 옮기고 다시 부른 뒤 놓을 곳 칸을 거둔다', async () => {
    const gets = countMyItems(batteryInChecked)
    const patches = patchesTo()
    const { wrapper } = await open()
    await lift(wrapper, '보조배터리 10000mAh')
    await dropOn('CABIN')
    expect(patches).toEqual([{ itemId: '201', body: { version: 0, location: 'CABIN' } }])
    expect(gets.value).toBe(2)
    expect(wrapper.find('[data-drop-location]').exists()).toBe(false)
    expect(wrapper.find('h1').text()).toBe('내 짐')
  })

  it('위탁 불가 짐도 위탁 칸에 놓으면 옮기고 줄에 경고가 남는다', async () => {
    const inCabin = batteryInChecked()
    inCabin.items[5]!.item.location = 'CABIN'
    const gets = countMyItems(() => (gets.value === 1 ? inCabin : batteryInChecked()))
    const patches = patchesTo()
    const { wrapper } = await open()
    await lift(wrapper, '보조배터리 10000mAh')
    await dropOn('CHECKED')
    expect(patches).toEqual([{ itemId: '201', body: { version: 0, location: 'CHECKED' } }])
    expect(row(wrapper, '보조배터리 10000mAh')!.text()).toContain('위탁에 넣을 수 없어요')
  })

  it('든 사이 다시 부른 응답에서 짐이 빠지면 위쪽 요약이 돌아온다', async () => {
    myItemsAre(batteryInChecked())
    const { wrapper } = await open()
    await lift(wrapper, '보조배터리 10000mAh')
    const body = batteryInChecked()
    body.items.splice(5, 1)
    myItemsAre(body)
    document.dispatchEvent(new Event('visibilitychange'))
    await flushPromises()
    expect(wrapper.find('[data-drop-location]').exists()).toBe(false)
    expect(wrapper.find('h1').text()).toBe('내 짐')
    expect(wrapper.findComponent(ProgressBar).exists()).toBe(true)
    await dropOn(null)
  })

  it('확정 취소 요청 중에는 꾹 눌러도 들지 않는다', async () => {
    const body = batteryInChecked()
    body.confirmedAt = '2026-12-14T01:00:00Z'
    myItemsAre(body)
    let finish = () => {}
    server.use(
      http.delete(
        '*/api/trips/:tripId/me/confirmation',
        () =>
          new Promise<Response>((resolve) => {
            finish = () => resolve(new HttpResponse(null, { status: 204 }))
          }),
      ),
    )
    const { wrapper } = await open()
    await button(wrapper, '확정 취소').trigger('click')
    await lift(wrapper, '보조배터리 10000mAh')
    expect(wrapper.find('[data-drop-location]').exists()).toBe(false)
    await dropOn(null)
    finish()
    await flushPromises()
  })

  it('가방별 보기에만 꾹 누르기 안내 줄이 있고 끄는 동안은 숨는다', async () => {
    myItemsAre(batteryInChecked())
    const { wrapper } = await open()
    expect(wrapper.text()).not.toContain(HINT)
    await chooseView(wrapper, '가방별')
    expect(wrapper.text()).toContain(HINT)
    await lift(wrapper, '보조배터리 10000mAh')
    expect(wrapper.text()).not.toContain(HINT)
    await dropOn(null)
    expect(wrapper.text()).toContain(HINT)
  })

  it('항공편 없음이면 끌 수 없어 가방별 보기에도 안내 줄이 없다', async () => {
    const body: MyItemsResponse = mockMyItems()
    body.baggage = { noFlight: true, cabinAllowanceG: null, checkedAllowanceG: null, bagWeightG: 0 }
    myItemsAre(body)
    const { wrapper } = await open()
    await chooseView(wrapper, '가방별')
    expect(wrapper.text()).not.toContain(HINT)
  })

  it('한 번 끌어 옮기면 이 기기에서는 안내 줄을 다시 띄우지 않는다', async () => {
    myItemsAre(batteryInChecked())
    patchesTo()
    const first = await open()
    await chooseView(first.wrapper, '가방별')
    await lift(first.wrapper, '보조배터리 10000mAh')
    await dropOn('CABIN')
    expect(first.wrapper.text()).not.toContain(HINT)
    first.wrapper.unmount()
    const again = await open()
    await chooseView(again.wrapper, '가방별')
    expect(again.wrapper.text()).not.toContain(HINT)
  })

  it('지금 칸에 놓으면 옮기지 않는다', async () => {
    myItemsAre(batteryInChecked())
    const patches = patchesTo()
    const { wrapper } = await open()
    await lift(wrapper, '보조배터리 10000mAh')
    await dropOn('CHECKED')
    expect(patches).toEqual([])
  })

  it('칸 밖에 놓으면 옮기지 않고 위쪽 요약이 돌아온다', async () => {
    myItemsAre(batteryInChecked())
    const patches = patchesTo()
    const { wrapper } = await open()
    await lift(wrapper, '보조배터리 10000mAh')
    await dropOn(null)
    expect(patches).toEqual([])
    expect(wrapper.findComponent(ProgressBar).exists()).toBe(true)
  })

  it('가방별 보기에서도 꾹 눌러 옮긴다', async () => {
    myItemsAre(batteryInChecked())
    const patches = patchesTo()
    const { wrapper } = await open()
    await chooseView(wrapper, '가방별')
    await lift(wrapper, '보조배터리 10000mAh')
    await dropOn('ON_BODY')
    expect(patches).toEqual([{ itemId: '201', body: { version: 0, location: 'ON_BODY' } }])
  })

  it('NT23 확정한 뒤 끌면 옮기면 확정이 풀린다고 알린다', async () => {
    const body = batteryInChecked()
    body.confirmedAt = '2026-12-14T01:00:00Z'
    myItemsAre(body)
    const { wrapper } = await open()
    await lift(wrapper, '보조배터리 10000mAh')
    expect(wrapper.get('[data-drop-location="CABIN"]').text()).toContain('옮기면 확정이 풀려요')
    await dropOn(null)
  })

  it('항공편 없음이면 꾹 눌러도 들지 않는다', async () => {
    const body: MyItemsResponse = mockMyItems()
    body.baggage = { noFlight: true, cabinAllowanceG: null, checkedAllowanceG: null, bagWeightG: 0 }
    myItemsAre(body)
    const { wrapper } = await open()
    await lift(wrapper, '보조배터리 10000mAh')
    expect(wrapper.find('[data-drop-location]').exists()).toBe(false)
    await dropOn(null)
  })

  it('짐이 먼저 바뀌었으면 서버 문구를 토스트로 띄우고 다시 부른다', async () => {
    const gets = countMyItems(batteryInChecked)
    server.use(
      http.patch('*/api/trips/:tripId/items/:itemId', () =>
        HttpResponse.json(
          { code: 'ITEM_VERSION_CONFLICT', message: '다른 멤버가 먼저 바꿨어요.' },
          { status: 409 },
        ),
      ),
    )
    const { wrapper } = await open()
    await lift(wrapper, '보조배터리 10000mAh')
    await dropOn('CABIN')
    expect(document.body.textContent).toContain('다른 멤버가 먼저 바꿨어요.')
    expect(gets.value).toBe(2)
  })
})

it('사진 설정 조회가 실패해도 내 짐에서 다시 불러올 수 있다', async () => {
  server.use(http.get('*/api/me/ai-preferences', () => HttpResponse.error(), { once: true }))
  const { wrapper: w } = await open()
  expect(w.text()).toContain('사진 설정을 불러오지 못했어요.')
  await button(w, '다시 불러오기').trigger('click')
  await flushPromises()
  expect(w.find('[aria-label="사진으로 확인"]').exists()).toBe(true)
})

it('분석 중에도 미리보기를 유지하고 취소하면 사진을 해제한다', async () => {
  server.use(
    http.post('*/api/trips/:tripId/items/recognize', async () => {
      await delay(250)
      return HttpResponse.json({ analysisId: null, rows: [], unavailableReason: null })
    }),
  )
  const { wrapper: w } = await analyzePhoto((view) => {
    expect(view.get('[role="dialog"]').text()).toContain('사진 확인')
    expect(view.get('img[alt="분석할 사진"]').attributes('src')).toBe('blob:preview')
    expect(button(view, '다시 촬영하기').exists()).toBe(true)
    expect(button(view, '다른 사진 선택').exists()).toBe(true)
  })
  expect(w.text()).toContain('사진 분석 중')
  expect(w.text()).toContain('사진 속 짐을 찾고 있어요')
  expect(w.get('img[alt="분석할 사진"]').attributes('src')).toBe('blob:preview')
  await button(w, '분석 취소').trigger('click')
  expect(URL.revokeObjectURL).toHaveBeenCalledWith('blob:preview')
  expect(w.find('[role="dialog"]').exists()).toBe(false)
})

it('검토에서는 상태별로 묶고 편집을 취소하면 원래 항목을 유지한다', async () => {
  const { wrapper: w } = await analyzePhoto()
  await vi.waitFor(() => expect(w.text()).toContain('총 2종을 찾았어요'))
  expect(w.text()).toContain('체크할 짐')
  expect(w.text()).toContain('확인이 필요한 짐')
  expect(w.get('[aria-label="사진 속 짐 확인"]').text()).not.toContain('수량 확인')
  expect(w.find('[aria-label="인식 이름"]').exists()).toBe(false)
  await button(w, '정보 입력').trigger('click')
  await w.get('[aria-label="인식 이름"]').setValue('수건')
  await button(w, '취소').trigger('click')
  expect(w.get('[role="dialog"]').text()).toContain('양말')
  await button(w, '빠진 물품 추가').trigger('click')
  await w.get('[aria-label="인식 이름"]').setValue('선크림')
  await button(w, '결과에 추가').trigger('click')
  expect(w.text()).toContain('새로 등록할 짐')
  expect(w.text()).toContain('2종만 반영하기')
  let sent: components['schemas']['ScanConfirmRequest'] | undefined
  server.use(
    http.post('*/api/trips/:tripId/items/scan-confirm', async ({ request }) => {
      sent = (await request.json()) as components['schemas']['ScanConfirmRequest']
      return HttpResponse.error()
    }),
  )
  await button(w, '2종만 반영하기').trigger('click')
  await vi.waitFor(() => expect(w.text()).toContain('신규 짐 보관 위치'))
  await button(w, '2건 적용').trigger('click')
  await vi.waitFor(() =>
    expect(sent?.rows[1]).toMatchObject({ name: '선크림', allowDuplicate: false }),
  )
})

it('자동 매칭을 해제하고 다른 짐을 선택하면 새로 선택한 짐만 반영한다', async () => {
  const { wrapper: w } = await analyzePhoto()
  await vi.waitFor(() => expect(w.text()).toContain('총 2종을 찾았어요'))
  await w.get('[aria-label="옷 수정"]').trigger('click')
  const [auto, other] = w
    .findAll<HTMLInputElement>('input[type=checkbox]')
    .filter((input) => input.element.closest('[role=dialog]'))
  expect(auto!.element.checked).toBe(true)
  await auto!.setValue(false)
  expect(auto!.element.checked).toBe(false)
  await other!.setValue(true)
  await button(w, '수정 완료').trigger('click')
  expect(w.text()).toContain('1종만 반영하기')
})

it('이미 확인한 짐도 수량을 다시 바꾸면 재확인한다', async () => {
  const { wrapper: w } = await analyzePhoto()
  await vi.waitFor(() => expect(w.text()).toContain('총 2종을 찾았어요'))
  await w.get('[aria-label="옷 수정"]').trigger('click')
  await w.get('[aria-label="하나 늘리기"]').trigger('click')
  await button(w, '수정 완료').trigger('click')
  await button(w, '정보 입력').trigger('click')
  await button(w, '1개 모두 체크').trigger('click')
  await w.get('[aria-label="옷 수정"]').trigger('click')
  await w.get('[aria-label="하나 늘리기"]').trigger('click')
  await button(w, '수정 완료').trigger('click')
  expect(w.text()).toContain('확인하지 않은 2종은 제외돼요')
})

async function showAnalysisError(reason: PhotoReason, message: string) {
  server.use(
    http.post(
      '*/api/trips/:tripId/items/recognize',
      () =>
        HttpResponse.json({
          analysisId: null,
          rows: [],
          unavailableReason: reason,
        } satisfies components['schemas']['PhotoAnalysisResponse']),
      { once: true },
    ),
  )
  const { wrapper: w } = await analyzePhoto()
  await vi.waitFor(() => expect(w.text()).toContain(message))
  expect(w.get('img[alt="분석할 사진"]').attributes('src')).toBe('blob:preview')
  return w
}

it('사진에서 짐을 찾지 못하면 직접 등록과 다시 촬영을 제공한다', async () => {
  const w = await showAnalysisError(null, '짐을 찾지 못했어요')
  expect(w.get('[role="alert"]').text()).toContain('물건이 겹치지 않게')
  expect(w.get('[role="dialog"]:not([inert]) a').attributes('href')).toBe(
    '/trips/tokyoTrip_42/my-items/new',
  )
  const click = vi.spyOn(w.get<HTMLInputElement>('input[capture]').element, 'click')
  await button(w, '다시 촬영').trigger('click')
  expect(click).toHaveBeenCalledOnce()
})

it('사진 분석 오류 후 같은 사진으로 다시 시도한다', async () => {
  const w = await showAnalysisError('ERROR', '사진을 분석하지 못했어요')
  await button(w, '다시 시도').trigger('click')
  await vi.waitFor(() => expect(w.text()).toContain('사진 속 짐 확인'))
})

type PhotoReason = components['schemas']['PhotoAnalysisResponse']['unavailableReason']
function photoUnavailable(reason: PhotoReason) {
  server.use(
    http.post('*/api/trips/:tripId/items/recognize', () =>
      HttpResponse.json({
        analysisId: null,
        rows: [],
        unavailableReason: reason,
      } satisfies components['schemas']['PhotoAnalysisResponse']),
    ),
  )
}

describe.each([
  ['DAILY_LIMIT', '오늘 사진 10장을 모두 확인했어요', '한국 시간 자정부터 다시 쓸 수 있어요.'],
  ['BUDGET', '지금은 사진 확인을 쓸 수 없어요', '직접 체크하거나 나중에 다시 시도해 주세요.'],
  ['DISABLED', '지금은 사진 확인을 쓸 수 없어요', '직접 체크하거나 나중에 다시 시도해 주세요.'],
] as const)('사진 확인을 쓸 수 없을 때 (%s)', (reason, title, description) => {
  it.each(['닫기', '직접 체크하기'])('이유를 알리고 [%s]로 내 짐에 돌아간다', async (label) => {
    photoUnavailable(reason)
    const { wrapper: w, router } = await analyzePhoto()
    await vi.waitFor(() => expect(w.text()).toContain(title))
    expect(w.findAll('[role="dialog"]')).toHaveLength(1)
    expect(w.text()).toContain(description)
    expect(w.findAll('button').map((b) => b.text())).not.toContain('다시 시도')
    expect(document.activeElement?.textContent?.trim()).toBe('직접 체크하기')
    await button(w, label).trigger('click')
    await flushPromises()
    expect(w.find('[role="dialog"]').exists()).toBe(false)
    expect(router.currentRoute.value.name).toBe('my-items')
    expect(document.activeElement).toBe(w.get('[aria-label="사진으로 확인"]').element)
  })
})

it('그사이 서버가 사진 확인을 꺼 두었으면 사진을 보내지 않고 알린다', async () => {
  let sent = 0
  server.use(
    http.post('*/api/trips/:tripId/items/recognize', () => {
      sent++
      return HttpResponse.error()
    }),
  )
  const { wrapper: w } = await analyzePhoto(() => {
    server.use(
      http.get('*/api/me/ai-preferences', () =>
        HttpResponse.json({
          textEnabled: null,
          photoAcknowledged: true,
          noticeVersion: { text: 1, photo: 1 },
          available: { text: true, photo: false },
        } satisfies components['schemas']['AiPreferencesResponse']),
      ),
    )
  })
  await vi.waitFor(() => expect(w.text()).toContain('지금은 사진 확인을 쓸 수 없어요'))
  expect(sent).toBe(0)
})

it('그사이 다른 기기에서 거절했으면 사진 보내기를 다시 묻는다', async () => {
  let declined = false
  server.use(
    http.get('*/api/me/ai-preferences', () =>
      HttpResponse.json({
        textEnabled: null,
        photoAcknowledged: !declined,
        noticeVersion: { text: 1, photo: 1 },
        available: { text: true, photo: true },
      } satisfies components['schemas']['AiPreferencesResponse']),
    ),
    http.post('*/api/trips/:tripId/items/recognize', () => {
      declined = true
      return HttpResponse.json({
        analysisId: null,
        rows: [],
        unavailableReason: 'DECLINED',
      } satisfies components['schemas']['PhotoAnalysisResponse'])
    }),
  )
  const { wrapper: w } = await analyzePhoto(undefined, false)
  await vi.waitFor(() => expect(w.text()).toContain('사진 속 짐을 찾아볼까요?'))
  expect(w.findAll('[role="dialog"]')).toHaveLength(1)
  await button(w, '허용하기').trigger('click')
  // 고른 사진은 남아 있어 다시 고르지 않고 보낸다.
  await vi.waitFor(() => expect(button(w, '이 사진으로 짐 확인하기').exists()).toBe(true))
  expect(w.find('[role="alert"]').exists()).toBe(false)
})

function photoFails(status: number, code: ErrorCode) {
  server.use(
    http.post('*/api/trips/:tripId/items/recognize', () =>
      HttpResponse.json(
        {
          code,
          message: '접근할 수 없어요.',
        } satisfies ErrorResponse,
        { status },
      ),
    ),
  )
}

it('사진 분석 중 로그인이 끊기면 로그인으로 보낸다', async () => {
  photoFails(401, 'UNAUTHENTICATED')
  await analyzePhoto()
  await vi.waitFor(() => expect(goToLogin).toHaveBeenCalledWith('/trips/tokyoTrip_42/my-items'))
})

it('사진 분석 중 여행방 접근을 잃으면 내 여행으로 보낸다', async () => {
  photoFails(404, 'TRIP_NOT_FOUND')
  const { router } = await analyzePhoto()
  await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('trips'))
})

it('사진을 확인한 뒤에만 보내고 검토에서 지워도 내 짐에는 남긴다', async () => {
  const sent = vi.fn<(body: FormData) => void>()
  server.use(
    http.post('*/api/trips/:tripId/items/recognize', async ({ request }) => {
      sent(await request.formData())
      return HttpResponse.json({
        analysisId: '12345678-1234-4234-8234-123456789abc',
        unavailableReason: null,
        rows: [
          { name: '옷', quantity: 2, uncertain: false, candidates: [{ itemId: 202, version: 0 }] },
        ],
      } satisfies components['schemas']['PhotoAnalysisResponse'])
    }),
  )
  const { wrapper: w } = await analyzePhoto(() => expect(sent).not.toHaveBeenCalled())
  await vi.waitFor(() => expect(w.text()).toContain('확인이 필요한 짐'))
  expect(sent).toHaveBeenCalledOnce()
  const form = sent.mock.calls[0]![0]
  expect([...form.keys()].sort()).toEqual(['confirmed', 'image'])
  expect(form.get('confirmed')).toBe('true')
  expect((form.get('image') as File).name).toBe('photo.jpg')
  await button(w, '정보 입력').trigger('click')
  await button(w, '건너뛰기').trigger('click')
  expect(w.text()).toContain('건너뜀')
  await button(w, '정보 입력').trigger('click')
  await button(w, '1개 모두 체크').trigger('click')
  expect(w.text()).toContain('체크할 짐')
  await w.get('[aria-label="옷 수정"]').trigger('click')
  await w.get('[aria-label="하나 줄이기"]').trigger('click')
  await w.get('[aria-label="인식 이름"]').setValue('손수건')
  await w.get('[aria-label="새로운 짐으로 등록"]').setValue(true)
  await button(w, '수정 완료').trigger('click')
  expect(w.text()).toContain('새로 등록할 짐')
  await w.get('[aria-label="손수건 삭제"]').trigger('click')
  expect(button(w, '0종 반영하기').attributes('disabled')).toBeDefined()
  expect(row(w, '옷')).toBeDefined()
})

describe('사진 전송 안내', () => {
  type Preferences = components['schemas']['AiPreferencesResponse']
  function photoChoice(photoAcknowledged: boolean | null) {
    const saved: unknown[] = []
    const preferences: Preferences = {
      textEnabled: null,
      photoAcknowledged,
      noticeVersion: { text: 2, photo: 1 },
      available: { text: true, photo: true },
    }
    server.use(
      http.get('*/api/me/ai-preferences', () => HttpResponse.json(preferences)),
      http.patch('*/api/me/ai-preferences', async ({ request }) => {
        const body = (await request.json()) as components['schemas']['UpdateAiPreferencesRequest']
        saved.push(body)
        preferences.photoAcknowledged = body.enabled
        return HttpResponse.json(preferences)
      }),
    )
    return saved
  }
  async function openPhoto() {
    const { wrapper: w } = await open()
    await w.get('[aria-label="사진으로 확인"]').trigger('click')
    return w
  }

  it.each([null, false])(
    '허용하지 않았으면 사진을 고르기 전에 무엇을 어디로 보내는지 알린다 (%s)',
    async (choice) => {
      const saved = photoChoice(choice)
      const w = await openPhoto()
      const text = w.get('[role="dialog"]').text()
      expect(text).toContain('사진 속 짐을 찾아볼까요?')
      expect(text).toContain('사진에서 짐의 이름과 개수를 찾아요.')
      expect(text).toContain('선택한 사진 1장')
      expect(text).toContain('OpenAI')
      expect(text).toContain('여행 정보와 짐 목록은 보내지 않아요.')
      expect(w.find('input[capture]').exists()).toBe(false)
      expect(saved).toEqual([])
    },
  )

  it('[허용하기]를 누르면 허용을 저장하고 사진 선택으로 넘어간다', async () => {
    const saved = photoChoice(null)
    const w = await openPhoto()
    await button(w, '허용하기').trigger('click')
    await vi.waitFor(() => expect(w.text()).toContain('사진 선택'))
    expect(saved).toEqual([{ channel: 'PHOTO', enabled: true, noticeVersion: 1 }])
    expect(document.activeElement?.textContent).toBe('사진 선택')
  })

  it('[허용 안 함]을 누르면 거절을 저장하고 내 짐으로 돌아간다', async () => {
    const saved = photoChoice(null)
    const w = await openPhoto()
    await button(w, '허용 안 함').trigger('click')
    await vi.waitFor(() => expect(w.find('[role="dialog"]').exists()).toBe(false))
    expect(saved).toEqual([{ channel: 'PHOTO', enabled: false, noticeVersion: 1 }])
    expect(document.activeElement).toBe(w.get('[aria-label="사진으로 확인"]').element)
  })

  it('Esc로 닫으면 선택을 저장하지 않는다', async () => {
    const saved = photoChoice(null)
    const w = await openPhoto()
    document.activeElement!.dispatchEvent(
      new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }),
    )
    await vi.waitFor(() => expect(w.find('[role="dialog"]').exists()).toBe(false))
    expect(saved).toEqual([])
  })

  it('저장하지 못하면 안내를 그대로 두고 사진을 고르게 하지 않는다', async () => {
    photoChoice(null)
    server.use(http.patch('*/api/me/ai-preferences', () => HttpResponse.error()))
    const w = await openPhoto()
    await button(w, '허용하기').trigger('click')
    await flushPromises()
    await vi.waitFor(() => expect(button(w, '허용하기').attributes('disabled')).toBeUndefined())
    expect(w.text()).toContain('사진 속 짐을 찾아볼까요?')
    expect(w.find('input[capture]').exists()).toBe(false)
  })

  it('이미 허용했으면 안내 없이 사진을 고른다', async () => {
    photoChoice(true)
    const w = await openPhoto()
    expect(w.text()).toContain('사진 선택')
    expect(w.text()).not.toContain('사진 속 짐을 찾아볼까요?')
  })
})

function cameraPermission(state: PermissionState | undefined) {
  const permissions = state && { query: async () => ({ state }) }
  const original = Object.getOwnPropertyDescriptor(navigator, 'permissions')
  Object.defineProperty(navigator, 'permissions', { configurable: true, value: permissions })
  onTestFinished(() => {
    if (original) Object.defineProperty(navigator, 'permissions', original)
    else Reflect.deleteProperty(navigator, 'permissions')
  })
}

it.each([
  ['denied', 'cancel'],
  ['denied', 'change'],
  ['prompt', 'cancel'],
  [undefined, 'cancel'],
] as const)(
  'EX-1-01 촬영 권한이 불확실하거나 거부되면 갤러리를 열 수 있다 (%s, %s)',
  async (state, event) => {
    cameraPermission(state)
    const { wrapper: w } = await open()
    await w.get('[aria-label="사진으로 확인"]').trigger('click')
    await button(w, '허용하기').trigger('click')
    await vi.waitFor(() => expect(w.find('input[capture]').exists()).toBe(true))
    await w.get('input[capture]').trigger(event)
    await flushPromises()
    expect(w.get('[role="alert"]').text()).toContain('브라우저 설정')
    const gallery = w.get<HTMLInputElement>('input[aria-label="갤러리"]')
    const click = vi.spyOn(gallery.element, 'click')
    await button(w, '갤러리에서 선택').trigger('click')
    expect(click).toHaveBeenCalledOnce()
    await gallery.trigger('cancel')
    expect(w.find('[role="dialog"]').exists()).toBe(false)
  },
)

it('촬영 권한이 있을 때 사진을 고르지 않고 취소하면 내 짐으로 돌아간다', async () => {
  cameraPermission('granted')
  const { wrapper: w } = await open()
  await w.get('[aria-label="사진으로 확인"]').trigger('click')
  await button(w, '허용하기').trigger('click')
  await vi.waitFor(() => expect(w.find('input[capture]').exists()).toBe(true))
  await w.get('input[capture]').trigger('cancel')
  await flushPromises()
  expect(w.find('[role="dialog"]').exists()).toBe(false)
})

it.each([
  ['input[capture]', 'granted'],
  ['input[capture]', 'denied'],
  ['input[aria-label="갤러리"]', 'denied'],
] as const)(
  '미리보기와 검토 중에 다시 고르다 취소해도 하던 내용을 남긴다 (%s, %s)',
  async (input, state) => {
    cameraPermission(state)
    async function cancelAgain(view: VueWrapper) {
      await view.get(input).trigger('cancel')
      await flushPromises()
      expect(view.text().includes('브라우저 설정')).toBe(
        input === 'input[capture]' && state === 'denied',
      )
    }
    const { wrapper: w } = await analyzePhoto(async (view) => {
      await cancelAgain(view)
      expect(view.text()).toContain('사진 미리보기')
    })
    await vi.waitFor(() => expect(w.text()).toContain('사진 속 짐 확인'))
    await button(w, '정보 입력').trigger('click')
    await w.get('[aria-label="인식 이름"]').setValue('손수건')
    await button(w, '수정 완료').trigger('click')
    await cancelAgain(w)
    expect(w.get('[role="dialog"]').text()).toContain('손수건')
  },
)

it('검토 중에 읽을 수 없는 사진을 골라도 고친 결과를 남기고 그대로 적용한다', async () => {
  const { wrapper: w } = await analyzePhoto()
  await vi.waitFor(() => expect(w.text()).toContain('사진 속 짐 확인'))
  await button(w, '정보 입력').trigger('click')
  await w.get('[aria-label="인식 이름"]').setValue('손수건')
  await button(w, '수정 완료').trigger('click')
  const gallery = w.get('input[aria-label="갤러리"]')
  Object.defineProperty(gallery.element, 'files', {
    value: [new File(['data'], 'test.gif', { type: 'image/gif' })],
  })
  await gallery.trigger('change')
  await flushPromises()
  expect(w.text()).toContain('사진을 읽지 못했어요.')
  expect(w.get('[role="dialog"]').text()).toContain('손수건')
  await button(w, '1종만 반영하기').trigger('click')
  await vi.waitFor(() => expect(w.text()).not.toContain('사진 속 짐 확인'))
})

async function analyzePhoto(
  beforeSend?: (w: VueWrapper) => void | Promise<void>,
  allowFirst = true,
) {
  // jsdom과 Node의 파일 구현이 달라 MSW 요청에 쓰는 Fetch와 같은 생성자를 사용한다.
  const formData = await new Response(new URLSearchParams()).formData()
  vi.stubGlobal('FormData', formData.constructor)
  const { Blob: NodeBlob, File: NodeFile } = await import('node:buffer')
  vi.stubGlobal('Blob', NodeBlob)
  vi.stubGlobal('File', NodeFile)
  const clean = new NodeBlob(['clean'], { type: 'image/jpeg' }) as unknown as Blob
  const bitmap = { width: 3200, height: 1600, close: vi.fn<() => void>() }
  vi.stubGlobal('createImageBitmap', async () => bitmap)
  vi.spyOn(URL, 'createObjectURL').mockReturnValue('blob:preview')
  vi.spyOn(URL, 'revokeObjectURL').mockImplementation(() => {})
  vi.spyOn(HTMLCanvasElement.prototype, 'getContext').mockReturnValue({
    drawImage: vi.fn<CanvasRenderingContext2D['drawImage']>(),
  } as unknown as CanvasRenderingContext2D)
  vi.spyOn(HTMLCanvasElement.prototype, 'toBlob').mockImplementation((cb) => cb(clean))
  onTestFinished(() => {
    vi.restoreAllMocks()
    vi.unstubAllGlobals()
  })
  const { wrapper: w, router } = await open()
  await w.get('[aria-label="사진으로 확인"]').trigger('click')
  if (allowFirst) await button(w, '허용하기').trigger('click')
  await vi.waitFor(() => expect(w.find('input[capture]').exists()).toBe(true))
  const input = w.get('input[capture]')
  Object.defineProperty(input.element, 'files', {
    value: [new File(['original'], 'secret.jpg', { type: 'image/jpeg' })],
  })
  await input.trigger('change')
  await flushPromises()
  await beforeSend?.(w)
  await button(w, '이 사진으로 짐 확인하기').trigger('click')
  return { wrapper: w, router }
}

it('사진에서 미확인 행을 빼고 체크만 적용하면 위치를 묻지 않는다', async () => {
  const { wrapper: w } = await analyzePhoto()
  await vi.waitFor(() => expect(w.text()).toContain('확인하지 않은 1종은 제외돼요'))
  await button(w, '1종만 반영하기').trigger('click')
  await vi.waitFor(() => expect(w.text()).toContain('체크 완료 1건'))
  await button(w, '완료').trigger('click')
  expect(w.text()).not.toContain('적용 결과')
})

it('새 짐의 위치를 묻는 동안 검토를 잠그고, 받지 못하면 다시 풀어 준다', async () => {
  let fail = () => {}
  const wait = new Promise<void>((resolve) => (fail = resolve))
  server.use(
    http.post('*/api/trips/:tripId/item-validations', async () => {
      await wait
      return HttpResponse.error()
    }),
  )
  const { wrapper: w } = await analyzePhoto()
  await vi.waitFor(() => expect(w.text()).toContain('사진 속 짐 확인'))
  await button(w, '정보 입력').trigger('click')
  await w.get('[aria-label="하나 늘리기"]').trigger('click')
  await w.get('[aria-label="새로운 짐으로 등록"]').setValue(true)
  await button(w, '수정 완료').trigger('click')
  // jsdom은 풀린 inert를 "false"로 남긴다.
  const LOCKED = '[inert]:not([inert="false"])'
  const add = () => button(w, '빠진 물품 추가').element
  const retake = () => button(w, '갤러리에서 선택').element
  expect(add().closest(LOCKED)).toBeNull()
  await button(w, '2종 반영하기').trigger('click')
  expect(w.text()).toContain('보관 위치를 확인하고 있어요.')
  expect(add().closest(LOCKED)).not.toBeNull()
  expect(retake().closest(LOCKED)).not.toBeNull()
  expect(document.activeElement).toBe(w.get('[aria-label="사진 속 짐 확인"]').element)
  fail()
  await vi.waitFor(() => expect(add().closest(LOCKED)).toBeNull())
  expect(w.text()).not.toContain('보관 위치를 확인하고 있어요.')
  expect(button(w, '2종 반영하기').attributes('disabled')).toBeUndefined()
})

it('응답이 없으면 같은 요청을 보내고 부분 성공 뒤에는 실패 행만 새로 보낸다', async () => {
  type Request = components['schemas']['ScanConfirmRequest']
  const sent: Request[] = []
  server.use(
    http.post('*/api/trips/:tripId/items/scan-confirm', async ({ request }) => {
      const body = (await request.json()) as Request
      sent.push(body)
      if (sent.length === 1) return HttpResponse.error()
      return HttpResponse.json({
        rows: body.rows.map(({ clientRowId, action }) => ({
          clientRowId,
          result: action === 'CHECK' ? 'CHECKED' : sent.length === 2 ? 'FAILED' : 'CREATED',
          itemId: null,
          findings: [],
        })),
        confirmed: false,
        confirmationCleared: sent.length === 3,
      } satisfies components['schemas']['ScanConfirmResponse'])
    }),
  )
  const { wrapper: w } = await analyzePhoto()
  await vi.waitFor(() => expect(w.text()).toContain('사진 속 짐 확인'))
  await button(w, '정보 입력').trigger('click')
  await w.get('[aria-label="하나 늘리기"]').trigger('click')
  await w.get('[aria-label="새로운 짐으로 등록"]').setValue(true)
  await button(w, '수정 완료').trigger('click')
  await button(w, '2종 반영하기').trigger('click')
  await vi.waitFor(() => expect(w.text()).toContain('신규 짐 보관 위치'))
  expect(w.get<HTMLSelectElement>('[aria-label="전체 보관 위치"]').element.value).toBe('CHECKED')
  expect(w.get<HTMLSelectElement>('[aria-label="양말 보관 위치"]').element.value).toBe('CHECKED')
  await w.get('[aria-label="전체 보관 위치"]').setValue('CABIN')
  const location = w.get('[aria-label="양말 보관 위치"]')
  expect((location.element as HTMLSelectElement).value).toBe('CABIN')
  await location.setValue('ON_BODY')
  await button(w, '2건 적용').trigger('click')
  await vi.waitFor(() => expect(w.text()).toContain('같은 요청 다시 시도'))
  await button(w, '같은 요청 다시 시도').trigger('click')
  await vi.waitFor(() => expect(w.text()).toContain('실패 1건'))
  expect(sent[1]).toEqual(sent[0])
  expect(sent[0]!.rows[1]).toMatchObject({ name: '양말', quantity: 2, location: 'ON_BODY' })
  server.use(
    http.post('*/api/trips/:tripId/me/item-recommendations', () =>
      HttpResponse.json({
        items: [1, 2].map((itemId) => ({
          itemId,
          name: '후보' + itemId,
          quantity: 1,
          location: null,
          weightG: null,
          tripCount: 3,
        })),
      } satisfies components['schemas']['ItemRecommendationsResponse']),
    ),
  )
  await button(w, '실패한 짐만 다시 시도').trigger('click')
  await vi.waitFor(() => expect(w.text()).toContain('목록 확정이 해제됐어요.'))
  await vi.waitFor(() => expect(w.text()).toContain('자주 챙기는 짐 2개 확인하기'))
  expect(w.text()).toContain('체크 완료 1건')
  await button(w, '자주 챙기는 짐 2개 확인하기').trigger('click')
  expect(w.text()).toContain('선택한 짐 저장')
  expect(sent[2]!.requestId).not.toBe(sent[0]!.requestId)
  expect(sent[2]!.rows).toEqual([sent[0]!.rows[1]])
})

it('사진 재시도에서 새로 등록된 짐과 이전 추천을 함께 보여 주고 추가 정보에서 수정할 수 있다', async () => {
  let sequence = 0
  server.use(
    http.post('*/api/trips/:tripId/items/scan-confirm', async ({ request }) => {
      const { rows } = (await request.json()) as components['schemas']['ScanConfirmRequest']
      return HttpResponse.json({
        rows: rows.map(({ clientRowId }, index) => ({
          clientRowId,
          result: index ? 'FAILED' : 'CREATED',
          itemId: index ? null : 301 + sequence,
          findings: [],
        })),
        confirmed: false,
        confirmationCleared: false,
      } satisfies components['schemas']['ScanConfirmResponse'])
    }),
    http.post('*/api/trips/:tripId/me/item-recommendations', () => {
      const itemId = 301 + sequence++
      return HttpResponse.json({
        items: [
          {
            itemId,
            name: '추천' + itemId,
            quantity: 1,
            weightG: null,
            location: null,
            tripCount: 3,
          },
        ],
      } satisfies components['schemas']['ItemRecommendationsResponse'])
    }),
  )
  const { wrapper: w } = await analyzePhoto()
  await vi.waitFor(() => expect(w.text()).toContain('사진 속 짐 확인'))
  await w.get('[aria-label="옷 수정"]').trigger('click')
  await w.get('[aria-label="새로운 짐으로 등록"]').setValue(true)
  await button(w, '수정 완료').trigger('click')
  await button(w, '정보 입력').trigger('click')
  await w.get('[aria-label="하나 늘리기"]').trigger('click')
  await w.get('[aria-label="새로운 짐으로 등록"]').setValue(true)
  await button(w, '수정 완료').trigger('click')
  await button(w, '2종 반영하기').trigger('click')
  await vi.waitFor(() => expect(w.text()).toContain('신규 짐 보관 위치'))
  await button(w, '2건 적용').trigger('click')
  await vi.waitFor(() => expect(w.text()).toContain('자주 챙기는 짐 1개 확인하기'))
  await button(w, '실패한 짐만 다시 시도').trigger('click')
  await vi.waitFor(() => expect(w.text()).toContain('자주 챙기는 짐 2개 확인하기'))
  expect(w.findAll('details a').map((link) => link.attributes('href'))).toEqual([
    '/trips/tokyoTrip_42/my-items/301',
    '/trips/tokyoTrip_42/my-items/302',
  ])
  await button(w, '자주 챙기는 짐 2개 확인하기').trigger('click')
  expect(w.text()).toContain('추천301')
  expect(w.text()).toContain('추천302')
})

it('사진 적용 중 권한을 잃으면 성공 화면 없이 내 여행으로 보낸다', async () => {
  server.use(
    http.post('*/api/trips/:tripId/items/scan-confirm', () =>
      HttpResponse.json(
        { code: 'TRIP_NOT_FOUND', message: '접근할 수 없어요.' } satisfies ErrorResponse,
        { status: 404 },
      ),
    ),
  )
  const { wrapper: w, router } = await analyzePhoto()
  await vi.waitFor(() => expect(w.text()).toContain('확인하지 않은 1종은 제외돼요'))
  await button(w, '1종만 반영하기').trigger('click')
  await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('trips'))
  expect(w.text()).not.toContain('적용 결과')
})
