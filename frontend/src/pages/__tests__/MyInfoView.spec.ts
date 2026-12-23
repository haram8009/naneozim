import { afterEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory, createWebHistory, type RouterHistory } from 'vue-router'
import { http, HttpResponse } from 'msw'
import type { components } from '@/api/schema'
import App from '@/App.vue'
import { server } from '@/mocks/server'
import { createAppRouter } from '@/router'
import { goToLogin } from '@/router/goToLogin'

vi.mock('@/router/goToLogin', () => ({ goToLogin: vi.fn<(path: string) => void>() }))

let wrapper: VueWrapper | undefined
afterEach(() => {
  wrapper?.unmount()
  vi.useRealTimers()
  vi.mocked(goToLogin).mockClear()
})

let router: ReturnType<typeof createAppRouter>
const HOME = '/trips/tokyoTrip_42'

async function open(path = `${HOME}/my-info`, history: RouterHistory = createMemoryHistory()) {
  router = createAppRouter(history)
  wrapper = mount(App, { global: { plugins: [createPinia(), router] }, attachTo: document.body })
  await router.push(path)
  await router.isReady()
  await flushPromises()
  return wrapper
}

function tripFails(status: number, code: components['schemas']['ErrorCode'], message: string) {
  server.use(
    http.get('*/api/trips/:tripId', () =>
      HttpResponse.json({ code, message } satisfies components['schemas']['ErrorResponse'], {
        status,
      }),
    ),
  )
}

const link = (w: VueWrapper, text: string) => w.findAll('a').find((a) => a.text().trim() === text)!

/** 화면을 불러올 때까지 기다린다. */
const arrive = (name: string, title: string) =>
  vi.waitFor(() => {
    expect(router.currentRoute.value.name).toBe(name)
    expect(wrapper!.get('h1').text()).toBe(title)
  })

/** 줄 이름과 가는 화면. 서비스 안내는 뒤로가 버튼이라 ServiceGuideView에서 본다. */
const ROWS = [
  ['내 계정', 'my-account'],
  ['내 여행', 'my-trips'],
  ['자주 챙기는 짐', 'favorite-items'],
] as const

describe('자주 챙기는 짐 (#452)', () => {
  const url = '*/api/me/favorite-items'
  const path = HOME + '/menu/favorites'
  const item = {
    id: 8,
    name: '우산',
    quantity: 2,
    weightG: 200,
    weightEstimated: true,
    location: 'CABIN',
    catalogItem: null,
    version: 3,
  } satisfies components['schemas']['FavoriteItemResponse']

  it('처음 목록을 받기 전에는 추가를 잠근다', async () => {
    let release!: () => void
    const pending = new Promise<void>((resolve) => {
      release = resolve
    })
    const result = pending.then(() => HttpResponse.json({ items: [item] }))
    server.use(http.get(url, () => result))
    const w = await open(path)
    const locked = () => w.get<HTMLButtonElement>('[aria-label="짐 추가"]').element.disabled
    expect(locked()).toBe(true)
    release()
    await vi.waitFor(() => expect(locked()).toBe(false))
  })

  it('키보드가 올라오면 저장 폼을 보이는 높이에 맞춘다', async () => {
    const screen = Object.assign(new EventTarget(), { height: 320, offsetTop: 0 })
    vi.stubGlobal('visualViewport', screen)
    try {
      const w = await open(path)
      await vi.waitFor(() => expect(w.text()).toContain('저장한 짐이 없어요'))
      await w.get('[aria-label="짐 추가"]').trigger('click')
      screen.dispatchEvent(new Event('resize'))
      await flushPromises()
      expect(w.get<HTMLFormElement>('form').element.style.maxHeight).toBe('320px')
    } finally {
      vi.unstubAllGlobals()
    }
  })

  it('조회 실패 뒤 재시도할 때 로그인이 풀렸으면 목록 주소를 들고 로그인으로 간다', async () => {
    const fail = (status: number, code: components['schemas']['ErrorCode']) =>
      http.get(url, () => HttpResponse.json({ code, message: '다시 시도해 주세요.' }, { status }))
    server.use(fail(500, 'INTERNAL_ERROR'))
    const w = await open(path)
    await vi.waitFor(() => expect(w.text()).toContain('다시 불러오기'))
    server.use(fail(401, 'UNAUTHENTICATED'))
    await w.get('main button').trigger('click')
    await vi.waitFor(() => expect(goToLogin).toHaveBeenCalledWith(path))
  })

  it('같은 짐을 다시 저장해도 원래 수량을 유지한다', async () => {
    server.use(
      http.get(url, () => HttpResponse.json({ items: [item] })),
      http.post(url, () =>
        HttpResponse.json({ rows: [{ clientRowId: '1', result: 'ALREADY_SAVED', item }] }),
      ),
    )
    const w = await open(path)
    await vi.waitFor(() => expect(w.text()).toContain('우산'))
    await w.get('[aria-label="짐 추가"]').trigger('click')
    await w.get('form input').setValue('우산')
    await w.get('form').trigger('submit')
    await vi.waitFor(() => expect(w.text()).toContain('이미 자주 챙기는 짐에 있어요.'))
    expect(w.findAll('li')).toHaveLength(1)
    expect(w.get('li').text()).toContain('2개')
  })

  it('비어 있을 때 직접 저장하면 무게를 g으로 보내고 두 번 누르더라도 한 번만 요청한다', async () => {
    const requests: unknown[] = []
    server.use(
      http.get(url, () => HttpResponse.json({ items: [] })),
      http.post(url, async ({ request }) => {
        requests.push(await request.json())
        return HttpResponse.json({ rows: [{ clientRowId: '1', result: 'CREATED', item }] })
      }),
    )
    const w = await open(path)
    await vi.waitFor(() => expect(w.text()).toContain('저장한 짐이 없어요'))
    await w.get('[aria-label="짐 추가"]').trigger('click')
    await w.get('form input').setValue(' 우산 ')
    await w.get('[inputmode="numeric"]').setValue('200')
    await Promise.all([w.get('form').trigger('submit'), w.get('form').trigger('submit')])
    await vi.waitFor(() => expect(w.text()).toContain('우산'))
    expect(requests).toEqual([
      {
        rows: [{ clientRowId: '1', name: '우산', quantity: 1, weightG: 200, location: 'CHECKED' }],
      },
    ])
  })

  it('수정 충돌 시 최신 값으로 다시 채우고 새 버전으로 수량만 보낸다', async () => {
    const requests: unknown[] = []
    const latest = { ...item, version: 4, name: '접이식 우산' }
    server.use(
      http.get(url, () => HttpResponse.json({ items: [item] })),
      http.patch(url + '/8', async ({ request }) => {
        requests.push(await request.json())
        if (requests.length === 1)
          return HttpResponse.json(
            { code: 'ITEM_VERSION_CONFLICT', message: '다른 기기에서 먼저 바꿨어요.', latest },
            { status: 409 },
          )
        return HttpResponse.json({ ...latest, quantity: 3, version: 5 })
      }),
    )
    const w = await open(path)
    await vi.waitFor(() => expect(w.text()).toContain('예상 200 g'))
    await w.get('[aria-label="우산 수정"]').trigger('click')
    await w.get('form input').setValue('양산')
    await w.get('form').trigger('submit')
    await vi.waitFor(() =>
      expect(w.get<HTMLInputElement>('form input').element.value).toBe(latest.name),
    )
    expect(w.text()).toContain('다른 기기에서 먼저 바꿨어요.')
    await w.get('[aria-label="하나 늘리기"]').trigger('click')
    await w.get('form').trigger('submit')
    await vi.waitFor(() => expect(w.get('li').text()).toContain('3개'))
    expect(requests).toEqual([
      { name: '양산', version: 3 },
      { quantity: 3, version: 4 },
    ])
  })

  it('무게 칸을 비워도 저장할 수 있고 무게는 보내지 않는다', async () => {
    const requests: unknown[] = []
    server.use(
      http.get(url, () => HttpResponse.json({ items: [item] })),
      http.patch(url + '/8', async ({ request }) => {
        requests.push(await request.json())
        return HttpResponse.json({ ...item, quantity: 3, version: 4 })
      }),
    )
    const w = await open(path)
    await vi.waitFor(() => expect(w.text()).toContain('우산'))
    await w.get('[aria-label="우산 수정"]').trigger('click')
    await w.get('[inputmode="numeric"]').setValue('')
    await w.get('[aria-label="하나 늘리기"]').trigger('click')
    await w.get('form').trigger('submit')
    await vi.waitFor(() => expect(w.get('li').text()).toContain('3개'))
    expect(requests).toEqual([{ version: 3, quantity: 3 }])
  })

  it.each([
    ['다른 기기에서 지운 짐이면 시트를 닫고 바로 목록에서 뺀다', 404, 'ITEM_NOT_FOUND', false],
    ['이미 저장한 짐과 같아지면 적은 이름을 남긴다', 400, 'INVALID_INPUT', true],
  ] as const)('수정할 때 %s', async (_, status, code, kept) => {
    const message = '서버 안내예요.'
    const body = { code, message } satisfies components['schemas']['ErrorResponse']
    let items = [item]
    server.use(
      http.get(url, () => HttpResponse.json({ items })),
      http.patch(url + '/8', () => {
        if (!kept) items = []
        return HttpResponse.json(body, { status })
      }),
    )
    const w = await open(path)
    await vi.waitFor(() => expect(w.text()).toContain('우산'))
    await w.get('[aria-label="우산 수정"]').trigger('click')
    await w.get('form input').setValue('양산')
    await w.get('form').trigger('submit')
    await vi.waitFor(() => expect(w.text()).toContain(message))
    await vi.waitFor(() => expect(w.findAll('li')).toHaveLength(kept ? 1 : 0))
    const names = w.findAll<HTMLInputElement>('form input[maxlength]').map((i) => i.element.value)
    expect(names).toEqual(kept ? ['양산'] : [])
  })

  it('위치를 미정으로 되돌리면 비운 값으로 보낸다', async () => {
    const requests: unknown[] = []
    server.use(
      http.get(url, () => HttpResponse.json({ items: [item] })),
      http.patch(url + '/8', async ({ request }) => {
        requests.push(await request.json())
        return HttpResponse.json({ ...item, location: null, version: 4 })
      }),
    )
    const w = await open(path)
    await vi.waitFor(() => expect(w.text()).toContain('기내'))
    await w.get('[aria-label="우산 수정"]').trigger('click')
    const options = w.get('form').findAll('label:has(input[type="radio"])')
    expect(options.map((option) => option.text())).toEqual(['미정', '기내', '위탁', '몸에 지님'])
    await options[0]!.get('input').trigger('change')
    await w.get('form').trigger('submit')
    await vi.waitFor(() => expect(w.get('li').text()).not.toContain('기내'))
    expect(requests).toEqual([{ version: 3, location: null }])
  })
})

describe('내 정보 (#496, Figma 1471:57708)', () => {
  it('맨 오른쪽 탭으로 열고 그 탭을 현재 화면으로 표시한다', async () => {
    const w = await open(HOME)
    const tab = w.get('nav[aria-label="여행방 메뉴"]').findAll('a')[3]!
    expect(tab.text()).toBe('내 정보')
    await tab.trigger('click')
    await arrive('my-info', '내 정보')
    expect(document.title).toContain('내 정보')
    expect(w.get('nav [aria-current="page"]').text()).toBe('내 정보')
  })

  it('내 여행 다음에 자주 챙기는 짐을 보인다', async () => {
    const w = await open()
    expect(
      w
        .get('main')
        .findAll('a')
        .map((a) => a.text()),
    ).toEqual(['내 계정', '내 여행', '자주 챙기는 짐', '서비스 안내'])
  })

  it.each(ROWS)("'%s'에서 뒤로 가면 내 정보로 돌아온다", async (row, name) => {
    const w = await open()
    await link(w, row).trigger('click')
    await arrive(name, row)
    await w.get('a[aria-label="뒤로"], a[aria-label="닫기"]').trigger('click')
    await arrive('my-info', '내 정보')
    expect(router.currentRoute.value.fullPath).toBe(`${HOME}/my-info`)
  })

  it.each(ROWS)("'%s'에서 브라우저 뒤로 돌아오면 누른 줄로 포커스가 온다", async (row, name) => {
    const w = await open(undefined, createWebHistory())
    await link(w, row).trigger('click')
    await arrive(name, row)
    router.back()
    await arrive('my-info', '내 정보')
    await vi.waitFor(() => expect(document.activeElement?.textContent?.trim()).toBe(row))
  })

  it('로그인이 풀렸으면(401) 이 화면 주소를 들고 로그인으로 보낸다', async () => {
    tripFails(401, 'UNAUTHENTICATED', '로그인이 필요해요.')
    await open()
    expect(goToLogin).toHaveBeenCalledWith(`${HOME}/my-info`)
  })

  it('보는 동안 내보내졌으면(404) 서버 문구를 띄우고 내 여행으로 간다', async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true })
    const w = await open()
    tripFails(404, 'TRIP_NOT_FOUND', '여행방을 찾을 수 없어요.')
    await vi.advanceTimersByTimeAsync(5000)
    await vi.waitFor(() => {
      expect(w.text()).toContain('여행방을 찾을 수 없어요.')
      expect(router.currentRoute.value.name).toBe('trips')
    })
  })
})
