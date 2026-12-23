import { afterEach, describe, expect, it, vi } from 'vitest'
import { mount, type VueWrapper } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import { http, HttpResponse } from 'msw'
import type { components } from '@/api/schema'
import App from '@/App.vue'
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

async function open(names: string[], excluded: string[] = []) {
  const items = names.map((name, index) => favorite(index + 1, name))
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
