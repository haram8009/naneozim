import { afterEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import { http, HttpResponse } from 'msw'
import type { components } from '@/api/schema'
import App from '@/App.vue'
import { mockItemValidation, mockMyItems } from '@/mocks/handlers'
import { server } from '@/mocks/server'
import { createAppRouter } from '@/router'

type Schemas = components['schemas']
const FAVORITES = '*/api/me/favorite-items'
const EXCLUSIONS = '*/api/me/recommendation-exclusions'
const favorite = (id: number, name: string): Schemas['FavoriteItemResponse'] => ({
  id,
  name,
  quantity: 1,
  weightG: null,
  weightEstimated: false,
  location: null,
  catalogItem: null,
  version: 0,
})
const NOT_FOUND = {
  code: 'ITEM_NOT_FOUND',
  message: '짐을 찾을 수 없어요.',
} as const satisfies Schemas['ErrorResponse']

let wrapper: VueWrapper | undefined
afterEach(() => wrapper?.unmount())

type Locations = Record<number, Schemas['ItemLocation']>
async function open(names: string[], excluded: string[] = [], locations: Locations = {}) {
  const items = names.map((name, index) => ({
    ...favorite(index + 1, name),
    location: locations[index + 1] ?? null,
  }))
  const exclusions = excluded.map((name, index) => ({ id: index + 11, name }))
  server.use(
    http.get(FAVORITES, () =>
      HttpResponse.json({ items } satisfies Schemas['FavoriteItemsResponse']),
    ),
    http.get(EXCLUSIONS, () =>
      HttpResponse.json({
        items: exclusions,
      } satisfies Schemas['RecommendationExclusionsResponse']),
    ),
  )
  const router = createAppRouter(createMemoryHistory())
  const w = mount(App, { global: { plugins: [createPinia(), router] }, attachTo: document.body })
  wrapper = w
  await router.push('/trips/tokyoTrip_42/menu/favorites')
  await vi.waitFor(() => expect(w.text()).toContain(names[0] ?? '저장한 짐이 없어요'))
  return w
}
const button = (w: VueWrapper, text: string) => w.findAll('button').find((b) => b.text() === text)!
const rows = (w: VueWrapper) => w.findAll('li').map((row) => row.text())
async function openExcluded(w: VueWrapper, shown: string) {
  await w.findAll('input[type="radio"]')[1]!.trigger('change')
  await vi.waitFor(() => expect(w.text()).toContain(shown))
}

const batch = '*/api/trips/tokyoTrip_42/items/batch'
async function selectFavorites(names: string[], locations?: Locations) {
  const w = await open(names, [], locations)
  await w.get('a[href$="/favorites/add"]').trigger('click')
  await vi.waitFor(() => expect(w.findAll('[type="checkbox"]')).toHaveLength(names.length))
  return w
}

describe('이번 여행에 추가', () => {
  it('이번 여행에 입력한 배터리 용량을 해당 행으로 보낸다', async () => {
    let sent: unknown
    server.use(
      http.post(batch, async ({ request }) => {
        sent = await request.json()
        return HttpResponse.json(
          { code: 'INVALID_INPUT', message: '입력을 확인해 주세요.' },
          { status: 400 },
        )
      }),
    )
    const w = await selectFavorites(['보조배터리'])
    await button(w, '추가 조건 확인').trigger('click')
    await vi.waitFor(() => expect(w.find('input[value="wh"]').exists()).toBe(true))
    await w.get('input[value="wh"]').trigger('change')
    await w.get('input[inputmode="decimal"]').setValue('80')
    await button(w, '반입 조건 확인').trigger('click')
    await button(w, '1개 추가하기').trigger('click')
    await vi.waitFor(() => expect(w.text()).toContain('입력을 확인해 주세요.'))
    expect(w.get('fieldset').attributes('disabled')).toBeUndefined()
    expect(sent).toMatchObject({ rows: [{ favoriteId: 1, conditions: { batteryWh: 80 } }] })
  })
  it('이미 등록한 짐은 직접 선택하고 이번 여행에만 수량과 위치를 바꾼다', async () => {
    const requests: unknown[] = []
    server.use(
      http.post(batch, async ({ request }) => {
        requests.push(await request.json())
        const findings: Schemas['CarriageReasonCode'][] = ['INVALID_LOCATION']
        return HttpResponse.json({
          rows: [{ clientRowId: '1', result: 'CREATED', itemId: 303, code: null, findings }],
        } satisfies Schemas['FavoriteCopiesResponse'])
      }),
    )
    const w = await selectFavorites(['세면파우치', '우산'])
    expect(w.text()).toContain('이미 등록됨')
    await button(w, '전체 해제').trigger('click')
    expect(button(w, '0개 추가하기').attributes('disabled')).toBeDefined()
    await button(w, '전체 선택').trigger('click')
    expect(w.get<HTMLInputElement>('input[type="checkbox"]').element.checked).toBe(false)
    await button(w, '전체 해제').trigger('click')
    await w.get('input[type="checkbox"]').setValue(true)
    await w.get('[aria-label="하나 늘리기"]').trigger('click')
    expect(w.get<HTMLSelectElement>('select').element.value).toBe('CHECKED')
    await w.get('select').setValue('CABIN')
    const changed = { ...favorite(1, '세면파우치'), version: 1, conditions: { containerMl: 90 } }
    server.use(http.get(FAVORITES, () => HttpResponse.json({ items: [changed] })))
    document.dispatchEvent(new Event('visibilitychange'))
    await vi.waitFor(() => expect(w.text()).toContain('저장한 짐이 바뀌었어요'))
    await button(w, '1개 추가하기').trigger('click')
    await vi.waitFor(() => expect(w.text()).toContain('위치를 바꿔 주세요'))
    expect(requests).toEqual([
      { rows: [{ clientRowId: '1', favoriteId: 1, quantity: 2, location: 'CABIN' }] },
    ])
    expect(w.find('a[href$="/my-items/303"]').exists()).toBe(true)
  })

  it('NT68 위치 없이 저장한 짐은 서버가 정한 위치로 시작하고 저장한 위치는 그대로 둔다', async () => {
    const asked: number[] = []
    server.use(
      http.post('*/api/trips/:tripId/item-validations', async ({ request }) => {
        const { rows } = (await request.json()) as Schemas['ItemValidationsRequest']
        asked.push(rows.length)
        return HttpResponse.json({
          rows: rows.map(mockItemValidation),
        } satisfies Schemas['ItemValidationsResponse'])
      }),
    )
    const names = Array.from({ length: 22 }, (_, i) => (i === 21 ? '지갑' : '카메라 ' + i))
    const w = await selectFavorites(names, { 1: 'CABIN' })
    const values = w.findAll<HTMLSelectElement>('select').map(({ element }) => element.value)
    expect(values[0]).toBe('CABIN')
    expect(values[1]).toBe('CHECKED')
    expect(values[21]).toBe('ON_BODY')
    expect(new Set(asked)).toEqual(new Set([1, 20]))
    // 이미 정한 줄은 새로 고침 때 다시 묻지 않는다.
    let refreshed = 0
    server.use(
      http.get('*/api/trips/:tripId/me/items', () => {
        refreshed += 1
        return HttpResponse.json(mockMyItems())
      }),
    )
    document.dispatchEvent(new Event('visibilitychange'))
    await vi.waitFor(() => expect(refreshed).toBe(1))
    await flushPromises()
    expect(asked).toHaveLength(2)
  })

  it('NT27 위치 없이 저장한 위험 품목은 미정으로 시작해 미정으로 보낸다', async () => {
    const sent: unknown[] = []
    server.use(
      http.post(batch, async ({ request }) => {
        sent.push(await request.json())
        return HttpResponse.error()
      }),
    )
    const w = await selectFavorites(['보조배터리', '보조배터리'], { 2: 'CABIN' })
    const selects = w.findAll<HTMLSelectElement>('select')
    expect(selects.map(({ element }) => element.selectedOptions[0]?.text)).toEqual(['미정', '기내'])
    await button(w, '2개 추가하기').trigger('click')
    await vi.waitFor(() => expect(sent).toHaveLength(1))
    expect(sent[0]).toMatchObject({ rows: [{ location: null }, { location: 'CABIN' }] })
  })

  it('기본 위치를 받지 못하면 다시 불러올 수 있다', async () => {
    server.use(
      http.post('*/api/trips/:tripId/item-validations', () => HttpResponse.error(), { once: true }),
    )
    const w = await open(['지갑'])
    await w.get('a[href$="/favorites/add"]').trigger('click')
    await vi.waitFor(() => expect(button(w, '다시 불러오기')).toBeDefined())
    await button(w, '다시 불러오기').trigger('click')
    await vi.waitFor(() => expect(w.get<HTMLSelectElement>('select').element.value).toBe('ON_BODY'))
  })

  it('응답 유실 뒤 같은 키로 다시 보내고 일부 실패 시 실패한 행만 재시도한다', async () => {
    const keys: (string | null)[] = []
    const sent: string[][] = []
    server.use(
      http.post(batch, async ({ request }) => {
        keys.push(request.headers.get('Idempotency-Key'))
        const { rows } = (await request.json()) as Schemas['AddFavoriteItemsToTripRequest']
        sent.push(rows.map((r) => r.clientRowId))
        if (keys.length === 1) return HttpResponse.error()
        return HttpResponse.json({
          rows: rows.map(({ clientRowId: id }) => ({
            clientRowId: id,
            result:
              id === '2' ? 'REJECTED' : id === '3' && keys.length === 2 ? 'FAILED' : 'CREATED',
            itemId: id === '2' || (id === '3' && keys.length === 2) ? null : Number(id),
            code: id === '2' ? 'CARRIAGE_PROHIBITED' : null,
            findings: null,
          })),
        } satisfies Schemas['FavoriteCopiesResponse'])
      }),
    )
    const w = await selectFavorites(['우산', '폭죽', '컵'])
    await button(w, '3개 추가하기').trigger('click')
    await vi.waitFor(() => expect(button(w, '다시 시도')).toBeTruthy())
    await button(w, '다시 시도').trigger('click')
    await vi.waitFor(() => expect(w.text()).toContain('반입할 수 없어요'))
    await button(w, '실패한 짐 다시 추가').trigger('click')
    await vi.waitFor(() => expect(w.text()).toContain('2개를 추가했어요'))
    expect(keys[0]).toBeTruthy()
    expect(new Set(keys).size).toBe(1)
    expect(sent).toEqual([['1', '2', '3'], ['1', '2', '3'], ['3']])
  })
})

describe('자주 챙기는 짐 무게 (#610)', () => {
  it.each([
    ['짐 추가', '1.5', '1500'],
    ['삼각대 수정', '1,200', ''],
  ] as const)(
    '%s에서 잘못된 무게를 알리고 고치거나 비우면 안내를 지운다',
    async (action, bad, good) => {
      const w = await open(['삼각대'])
      await w.get(`[aria-label="${action}"]`).trigger('click')
      const dialog = w.get('[role="dialog"]')
      if (action === '짐 추가') await dialog.get('input[maxlength="20"]').setValue('수건')
      const weight = dialog.get('input[placeholder="직접 입력"]')
      const save = button(w, '저장하기')
      const unit = weight.attributes('aria-describedby')
      const message = 'g 단위 숫자만 넣어 주세요'
      const live = dialog.get('[aria-live="polite"]:not(output)')
      expect(live.text()).toBe('')
      expect(dialog.text()).not.toContain(message)
      expect(save.attributes('disabled')).toBeUndefined()

      await weight.setValue(bad)
      expect(live.text()).toBe(message)
      expect(weight.attributes('aria-invalid')).toBe('true')
      const hint = dialog.findAll('p').find((p) => p.text() === message)!
      expect(weight.attributes('aria-describedby')?.split(' ')).toContain(hint.attributes('id'))
      expect(save.attributes('disabled')).toBeDefined()

      await weight.setValue(good)
      expect(live.text()).toBe('')
      expect(dialog.text()).not.toContain(message)
      expect(weight.attributes('aria-invalid')).toBeUndefined()
      expect(weight.attributes('aria-describedby')).toBe(unit)
      expect(save.attributes('disabled')).toBeUndefined()
    },
  )
})

describe('자주 챙기는 짐 삭제 (#452, Figma 1453:9834)', () => {
  it('지우기 전에 여행 짐은 남고 추천이 멈춘다고 알리고, 취소하면 지우지 않는다', async () => {
    const removed = vi.fn<() => void>()
    server.use(
      http.delete(FAVORITES + '/:id', () => {
        removed()
        return new HttpResponse(null, { status: 204 })
      }),
    )
    const w = await open(['보조배터리', '삼각대'])
    await w.get('[aria-label="보조배터리 삭제"]').trigger('click')
    const dialog = w.get('[role="dialog"]')
    expect(dialog.text()).toContain('보조배터리를 삭제할까요?')
    expect(dialog.text()).toContain('기존 여행의 짐은 유지되고 자동 추천은 중지돼요.')
    await button(w, '취소').trigger('click')
    expect(w.find('[role="dialog"]').exists()).toBe(false)
    expect(document.activeElement?.getAttribute('aria-label')).toBe('보조배터리 삭제')
    expect(removed).not.toHaveBeenCalled()
  })

  it('두 번 눌러도 한 번만 지우고 그 짐만 목록에서 뺀다', async () => {
    const removed: unknown[] = []
    const w = await open(['보조배터리', '삼각대'])
    server.use(
      http.delete(FAVORITES + '/:id', ({ params }) => {
        removed.push(params.id)
        return new HttpResponse(null, { status: 204 })
      }),
    )
    await w.get('[aria-label="보조배터리 삭제"]').trigger('click')
    const confirm = button(w, '삭제하기')
    await Promise.all([confirm.trigger('click'), confirm.trigger('click')])
    await vi.waitFor(() => expect(rows(w)).toEqual([expect.stringContaining('삼각대')]))
    expect(removed).toEqual(['1'])
    expect(w.text()).toContain('삭제했어요.')
    expect(document.activeElement?.tagName).toBe('MAIN')
  })

  it('다른 기기에서 이미 지운 짐이면 서버 문구를 보이고 목록에서 뺀다', async () => {
    const w = await open(['보조배터리'])
    server.use(http.delete(FAVORITES + '/:id', () => HttpResponse.json(NOT_FOUND, { status: 404 })))
    await w.get('[aria-label="보조배터리 삭제"]').trigger('click')
    await button(w, '삭제하기').trigger('click')
    await vi.waitFor(() => expect(w.text()).toContain('저장한 짐이 없어요'))
    expect(w.text()).toContain(NOT_FOUND.message)
  })

  it('지우지 못하면 짐과 확인 시트를 그대로 두어 다시 시도할 수 있다', async () => {
    const w = await open(['보조배터리'])
    server.use(
      http.delete(FAVORITES + '/:id', () =>
        HttpResponse.json(
          { code: 'INTERNAL_ERROR', message: '잠시 후 다시 시도해 주세요.' },
          { status: 500 },
        ),
      ),
    )
    await w.get('[aria-label="보조배터리 삭제"]').trigger('click')
    await button(w, '삭제하기').trigger('click')
    await vi.waitFor(() => expect(w.text()).toContain('잠시 후 다시 시도해 주세요.'))
    expect(rows(w)).toHaveLength(1)
    expect(button(w, '삭제하기').attributes('disabled')).toBeUndefined()
  })
})

describe('추천 제외 (#452, Figma 1461:36200)', () => {
  it('제외한 짐이 없으면 없다고 알린다', async () => {
    const w = await open(['삼각대'])
    await openExcluded(w, '제외한 짐이 없어요')
    expect(rows(w)).toEqual([])
  })

  it('해제하면 제외 목록에서만 빠지고 저장한 짐에는 들어가지 않는다', async () => {
    const released: unknown[] = []
    const w = await open(['삼각대'], ['목베개', '여행용 슬리퍼'])
    server.use(
      http.delete(EXCLUSIONS + '/:id', ({ params }) => {
        released.push(params.id)
        return new HttpResponse(null, { status: 204 })
      }),
    )
    await openExcluded(w, '목베개')
    expect(rows(w)).toEqual(['목베개', '여행용 슬리퍼'])
    await w.get('[aria-label="목베개 추천 제외 해제"]').trigger('click')
    await vi.waitFor(() => expect(rows(w)).toEqual(['여행용 슬리퍼']))
    expect(released).toEqual(['11'])
    expect(w.text()).toContain('추천 제외를 해제했어요.')
    await w.findAll('input[type="radio"]')[0]!.trigger('change')
    await vi.waitFor(() => expect(rows(w)).toEqual([expect.stringContaining('삼각대')]))
  })

  it('제외 탭에서 직접 저장하면 저장한 짐 탭에서 그 짐을 보여 준다', async () => {
    const w = await open(['삼각대'], ['목베개'])
    const saved = favorite(9, '목베개')
    await openExcluded(w, '목베개')
    server.use(
      http.post(FAVORITES, () =>
        HttpResponse.json({
          rows: [{ clientRowId: '1', result: 'CREATED', item: saved }],
        } satisfies Schemas['AddFavoriteItemsResponse']),
      ),
      http.get(FAVORITES, () => HttpResponse.json({ items: [saved, favorite(1, '삼각대')] })),
    )
    await w.get('[aria-label="짐 추가"]').trigger('click')
    await w.get('form input').setValue('목베개')
    await w.get('form').trigger('submit')
    await vi.waitFor(() => expect(rows(w)).toHaveLength(2))
    expect(w.get('h2').text()).toBe('저장한 짐')
  })
})

describe('직접 저장의 위치 (#804)', () => {
  const checkedLocation = (w: VueWrapper) =>
    w
      .findAll('form label')
      .find((label) => label.find<HTMLInputElement>('input[type="radio"]:checked').exists())
      ?.text()

  it.each([
    ['고르지 않으면 보내지 않아 여행에 넣을 때 정한다', null, undefined],
    ['위탁을 직접 고르면 그대로 보낸다', '위탁', 'CHECKED'],
    ['몸에 지님을 직접 고르면 그대로 보낸다', '몸에 지님', 'ON_BODY'],
  ])('미정으로 시작하고 %s', async (_, pick, location) => {
    const sent: Schemas['AddFavoriteItemsRequest'][] = []
    const w = await open(['삼각대'])
    server.use(
      http.post(FAVORITES, async ({ request }) => {
        sent.push((await request.json()) as Schemas['AddFavoriteItemsRequest'])
        return HttpResponse.json({
          rows: [{ clientRowId: '1', result: 'CREATED', item: favorite(9, '지갑') }],
        } satisfies Schemas['AddFavoriteItemsResponse'])
      }),
    )
    await w.get('[aria-label="짐 추가"]').trigger('click')
    expect(checkedLocation(w)).toBe('미정')
    await w.get('form input').setValue('지갑')
    const choices = w.findAll('form label').filter((label) => label.text() === pick)
    for (const choice of choices) await choice.get('input').setValue(true)
    await w.get('form').trigger('submit')
    await vi.waitFor(() => expect(sent).toHaveLength(1))
    expect(sent[0]!.rows[0]).toEqual({
      clientRowId: '1',
      name: '지갑',
      quantity: 1,
      ...(location && { location }),
    })
  })
})

const FAILED = {
  code: 'INTERNAL_ERROR',
  message: '잠시 후 다시 시도해 주세요.',
} as const satisfies Schemas['ErrorResponse']

describe('추천 제외 해제의 오류 (#452)', () => {
  it.each([
    ['이미 푼 것이면 목록에서 뺀다', 404, NOT_FOUND, []],
    ['실패하면 목록에 남긴다', 500, FAILED, ['목베개']],
  ])('%s', async (_, status, body, left) => {
    const w = await open(['삼각대'], ['목베개'])
    server.use(http.delete(EXCLUSIONS + '/:id', () => HttpResponse.json(body, { status })))
    await openExcluded(w, '목베개')
    await w.get('[aria-label="목베개 추천 제외 해제"]').trigger('click')
    await vi.waitFor(() => expect(w.text()).toContain(body.message))
    expect(rows(w)).toEqual(left)
  })

  it('해제하는 동안에는 짐 추가를 잠가 결과를 놓치지 않는다', async () => {
    const w = await open(['삼각대'], ['목베개'])
    let finish!: () => void
    const pending = new Promise<void>((resolve) => (finish = resolve))
    server.use(
      http.delete(EXCLUSIONS + '/:id', async () => {
        await pending
        return new HttpResponse(null, { status: 204 })
      }),
    )
    await openExcluded(w, '목베개')
    await w.get('[aria-label="목베개 추천 제외 해제"]').trigger('click')
    expect(w.get('[aria-label="짐 추가"]').attributes('disabled')).toBeDefined()
    finish()
    await vi.waitFor(() => expect(w.text()).toContain('추천 제외를 해제했어요.'))
    expect(w.get('[aria-label="짐 추가"]').attributes('disabled')).toBeUndefined()
  })
})
