import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import { delay, http, HttpResponse } from 'msw'
import App from '@/App.vue'
import type { components } from '@/api/schema'
import { createAppRouter } from '@/router'
import { server } from '@/mocks/server'
import { goToLogin } from '@/router/goToLogin'
import { mockMe, mockPackingSuggestion } from '@/mocks/handlers'

type CreateTripRequest = components['schemas']['CreateTripRequest']
type CreateTripResponse = components['schemas']['CreateTripResponse']
type ErrorResponse = components['schemas']['ErrorResponse']
type SuggestionRequest = components['schemas']['PackingSuggestionRequest']
type SuggestionResponse = components['schemas']['PackingSuggestionResponse']

vi.mock('@/router/goToLogin', () => ({ goToLogin: vi.fn<(path: string) => void>() }))

/** 서울 2026-12-03(목) 아침. 날짜만 가짜로 두어 MSW와 화면의 타이머는 그대로 돈다. */
const setToday = (date: string) => vi.setSystemTime(new Date(`${date}T09:00:00+09:00`))
const DRAFT_KEY = 'naneozim:trip-create-draft'
const DEMO_KEY = 'naneozim:beta-demo'

let wrapper: VueWrapper | undefined
beforeEach(() => {
  vi.useFakeTimers({ toFake: ['Date'] })
  setToday('2026-12-03')
})
afterEach(() => {
  vi.unstubAllEnvs()
  wrapper?.unmount()
  window.sessionStorage.removeItem(DRAFT_KEY)
  window.sessionStorage.removeItem(DEMO_KEY)
  vi.useRealTimers()
  vi.mocked(goToLogin).mockClear()
})

async function open(path = '/trips/new') {
  wrapper?.unmount()
  const router = createAppRouter(createMemoryHistory())
  wrapper = mount(App, { global: { plugins: [createPinia(), router] }, attachTo: document.body })
  await router.push(path)
  await router.isReady()
  await flushPromises()
  return { router, w: wrapper }
}

const input = (w: VueWrapper, label: string) => {
  const id = w
    .findAll('label')
    .find((l) => l.text().startsWith(label))!
    .attributes('for')
  return w.get<HTMLInputElement>(`#${id}`)
}
const radio = (w: VueWrapper, label: string) =>
  w
    .findAll('label')
    .find((l) => l.text() === label)!
    .get<HTMLInputElement>('input')
const button = (w: VueWrapper, text: string) => w.findAll('button').find((b) => b.text() === text)
const submit = (w: VueWrapper) => button(w, '다음')!
const confirm = (w: VueWrapper) => button(w, '선택한 짐으로 설정')!
/** 오키나와 예시의 기본 짐(공용 5, 필수 3) */
const DEFAULT_IDS = [1, 2, 3, 4, 5, 11, 12, 13]

/** 폼을 채우고 '다음'을 눌러 짐 제안이 보일 때까지 기다린다. */
async function toPicker(w: VueWrapper) {
  await fill(w)
  await submit(w).trigger('click')
  await vi.waitFor(() => expect(confirm(w).attributes('disabled')).toBeUndefined())
}

function captureSuggestions(respond: (body: SuggestionRequest) => Response | Promise<Response>) {
  const bodies: SuggestionRequest[] = []
  server.use(
    http.post('*/api/packing-suggestions', async ({ request }) => {
      const body = (await request.json()) as SuggestionRequest
      bodies.push(body)
      return respond(body)
    }),
  )
  return bodies
}

const defaultsOnly = (status: SuggestionResponse['status']) =>
  HttpResponse.json({
    status,
    items: mockPackingSuggestion.items.filter((i) => !i.recommended),
  } satisfies SuggestionResponse)

async function pickDates(w: VueWrapper, ...labels: string[]) {
  await w.get('button[aria-expanded]').trigger('click')
  for (const label of labels) await w.get(`button[aria-label="${label}"]`).trigger('click')
}

async function fill(w: VueWrapper) {
  await input(w, '여행명').setValue('  졸업 여행 ')
  await input(w, '여행지').setValue('  도쿄 ')
  await radio(w, '국제').setValue(true)
  await pickDates(w, '12월 3일 목요일, 오늘', '12월 6일 일요일')
  await input(w, '여행방에서 쓸 내 이름').setValue(' 시온')
}

function capturePost(
  respond = () =>
    HttpResponse.json({ tripId: 'newTrip_0007' } satisfies CreateTripResponse, { status: 201 }),
) {
  const bodies: CreateTripRequest[] = []
  server.use(
    http.post('*/api/trips', async ({ request }) => {
      bodies.push((await request.json()) as CreateTripRequest)
      return respond()
    }),
  )
  return bodies
}

function loginRequired() {
  return HttpResponse.json(
    { code: 'UNAUTHENTICATED', message: '로그인해 주세요.' } satisfies ErrorResponse,
    { status: 401 },
  )
}

async function startLogin() {
  const bodies = captureSuggestions(loginRequired)
  const { w } = await open()
  await fill(w)
  await submit(w).trigger('click')
  await vi.waitFor(() => expect(goToLogin).toHaveBeenCalledWith('/trips/new'))
  return bodies
}

describe('여행방 만들기', () => {
  it('다음을 누르면 방을 바로 만들지 않고 짐 제안을 불러온다', async () => {
    vi.stubEnv('VITE_API_MOCKING', 'false')
    const suggestions = captureSuggestions(() => HttpResponse.json(mockPackingSuggestion))
    const trips = capturePost()
    const { w } = await open()
    await fill(w)
    await submit(w).trigger('click')
    await vi.waitFor(() => expect(suggestions).toHaveLength(1))
    expect(trips).toHaveLength(0)
  })

  it('제안을 불러오는 중 화면을 떠나면 늦게 온 401로 로그인하러 가거나 돌아오지 않는다', async () => {
    captureSuggestions(async () => {
      await delay(50)
      return loginRequired()
    })
    const { router, w } = await open()
    await fill(w)
    await submit(w).trigger('click')
    await router.push({ name: 'privacy' })
    await flushPromises()
    await new Promise((resolve) => setTimeout(resolve, 150))
    await flushPromises()
    expect(goToLogin).not.toHaveBeenCalled()
    expect(router.currentRoute.value.name).toBe('privacy')
  })

  it('제안을 불러오는 중 화면을 떠나면 그 요청을 끊는다', async () => {
    let signal: AbortSignal | undefined
    server.use(
      http.post('*/api/packing-suggestions', async ({ request }) => {
        signal = request.signal
        await delay(200)
        return HttpResponse.json(mockPackingSuggestion)
      }),
    )
    const { router, w } = await open()
    await fill(w)
    await submit(w).trigger('click')
    await vi.waitFor(() => expect(signal).toBeDefined())
    await router.push({ name: 'privacy' })
    await flushPromises()
    await vi.waitFor(() => expect(signal!.aborted).toBe(true))
  })

  it('처음에는 모든 칸이 비어 있고 다음 버튼이 잠겨 있다', async () => {
    const { w } = await open()
    expect(w.get('h1').text()).toBe('새 여행방')
    expect(w.find('a[aria-label="뒤로"]').exists()).toBe(false)
    expect(input(w, '여행지').element.value).toBe('')
    expect(radio(w, '국내').element.checked || radio(w, '국제').element.checked).toBe(false)
    expect(w.text()).toContain('0/10')
    expect(submit(w).attributes('disabled')).toBeDefined()
  })

  it('내 이름 칸은 글자 수를 설명으로 읽는다', async () => {
    const { w } = await open()
    const id = input(w, '여행방에서 쓸 내 이름').attributes('aria-describedby')
    expect(w.get(`#${id}`).text()).toBe('0/10')
  })

  it('국내·국제 묶음은 왜 고르는지를 설명으로 읽는다', async () => {
    const { w } = await open()
    const group = w
      .findAll('fieldset')
      .find((f) => f.get('legend').text() === '국내와 국제 중 어디인가요?')!
    const id = group.attributes('aria-describedby')
    expect(w.get(`#${id}`).text()).toBe('짐 목록과 반입 기준이 달라져요.')
  })

  it('국내·국제는 화살표로 오갈 수 있게 한 라디오 묶음이다', async () => {
    const { w } = await open()
    const name = radio(w, '국내').attributes('name')
    expect(name).toBeTruthy()
    expect(radio(w, '국제').attributes('name')).toBe(name)
  })

  it('NT01 모두 넣고 짐을 고르면 다듬은 값과 고른 짐으로 방을 만들고 홈으로 간다', async () => {
    const suggestions = captureSuggestions(() => HttpResponse.json(mockPackingSuggestion))
    const bodies = capturePost()
    const { router, w } = await open()
    await w.get('button[aria-label="바다 위 요트"]').trigger('click')
    await toPicker(w)
    expect(suggestions).toEqual([
      {
        destination: '도쿄',
        route: 'INTERNATIONAL',
        startDate: '2026-12-03',
        endDate: '2026-12-06',
        retry: false,
      },
    ])
    await confirm(w).trigger('click')
    await flushPromises()
    expect(bodies).toEqual([
      {
        destination: '도쿄',
        route: 'INTERNATIONAL',
        startDate: '2026-12-03',
        endDate: '2026-12-06',
        tripName: '졸업 여행',
        hostName: '시온',
        coverId: 1,
        initialItems: { catalogItemIds: DEFAULT_IDS },
      },
    ])
    await vi.waitFor(() => expect(router.currentRoute.value.fullPath).toBe('/trips/newTrip_0007'))
  })

  it.each(['여행명', '여행지', '여행방에서 쓸 내 이름'])(
    'NT02 %s 칸이 비거나 공백뿐이면 다음으로 갈 수 없다',
    async (label) => {
      const { w } = await open()
      await fill(w)
      await input(w, label).setValue('   ')
      expect(submit(w).attributes('disabled')).toBeDefined()
    },
  )

  it('NT02 국내·국제나 날짜를 고르지 않으면 다음으로 갈 수 없다', async () => {
    const { w } = await open()
    await input(w, '여행명').setValue('당일치기')
    await input(w, '여행지').setValue('제주')
    await input(w, '여행방에서 쓸 내 이름').setValue('시온')
    expect(submit(w).attributes('disabled')).toBeDefined()
    await radio(w, '국내').setValue(true)
    expect(submit(w).attributes('disabled')).toBeDefined()
  })

  it('NT03 출발일과 종료일이 같은 당일치기도 만든다', async () => {
    const bodies = capturePost()
    const { w } = await open()
    await input(w, '여행명').setValue('당일치기')
    await input(w, '여행지').setValue('제주')
    await radio(w, '국내').setValue(true)
    await pickDates(w, '12월 5일 토요일', '12월 5일 토요일')
    await input(w, '여행방에서 쓸 내 이름').setValue('시온')
    await submit(w).trigger('click')
    await vi.waitFor(() => expect(confirm(w).attributes('disabled')).toBeUndefined())
    await confirm(w).trigger('click')
    await flushPromises()
    expect(bodies[0]).toMatchObject({ startDate: '2026-12-05', endDate: '2026-12-05' })
  })

  it('날짜를 고친 뒤 종료일을 고르기 전에는 다음으로 갈 수 없고, 바깥을 눌러도 달력이 남는다', async () => {
    const { w } = await open()
    await fill(w)
    const calendar = w.get('button[aria-expanded]')
    await vi.waitFor(() => expect(calendar.attributes('aria-expanded')).toBe('false'))
    await calendar.trigger('click')
    await w.get('button[aria-label^="12월 20일"]').trigger('click')
    await w.get('h1').trigger('pointerdown')
    expect(calendar.attributes('aria-expanded')).toBe('true')
    expect(submit(w).attributes('disabled')).toBeDefined()
    await w.get('button[aria-label^="12월 22일"]').trigger('click')
    expect(submit(w).attributes('disabled')).toBeUndefined()
  })

  it('아직 날짜가 없으면 바깥을 눌러 달력을 닫는다', async () => {
    const { w } = await open()
    const calendar = w.get('button[aria-expanded]')
    await calendar.trigger('click')
    await w.get('button[aria-label^="12월 20일"]').trigger('click')
    await w.get('h1').trigger('pointerdown')
    expect(calendar.attributes('aria-expanded')).toBe('false')
  })

  it('NT54 고른 출발일이 그사이 어제가 되면 이유를 보이고 보내지 않는다', async () => {
    const suggestions = captureSuggestions(() => HttpResponse.json(mockPackingSuggestion))
    const { w } = await open()
    await fill(w)
    setToday('2026-12-04')
    await submit(w).trigger('click')
    await flushPromises()
    expect(suggestions).toEqual([])
    expect(w.text()).toContain('출발일은 오늘이나 이후여야 해요')
    expect(submit(w).attributes('disabled')).toBeDefined()
  })

  it('보내는 동안 버튼을 잠가 두 번 눌러도 한 번만 만든다', async () => {
    const bodies: CreateTripRequest[] = []
    server.use(
      http.post('*/api/trips', async ({ request }) => {
        bodies.push((await request.json()) as CreateTripRequest)
        await delay(50)
        return HttpResponse.json({ tripId: 'newTrip_0007' } satisfies CreateTripResponse, {
          status: 201,
        })
      }),
    )
    const { w } = await open()
    await toPicker(w)
    await confirm(w).trigger('click')
    expect(confirm(w).attributes('disabled')).toBeDefined()
    expect(button(w, '기본 짐만 쓰기')!.attributes('disabled')).toBeDefined()
    await confirm(w).trigger('click')
    await vi.waitFor(() => expect(bodies).toHaveLength(1))
  })

  it('짐 제안이 입력을 거절하면 토스트를 띄우고 폼으로 돌아간다', async () => {
    captureSuggestions(() =>
      HttpResponse.json(
        { code: 'INVALID_INPUT', message: '입력을 확인해 주세요.' } satisfies ErrorResponse,
        { status: 400 },
      ),
    )
    const { router, w } = await open()
    await fill(w)
    await submit(w).trigger('click')
    await vi.waitFor(() => expect(w.get('[role="status"]').text()).toBe('입력을 확인해 주세요.'))
    expect(router.currentRoute.value.fullPath).toBe('/trips/new')
    expect(input(w, '여행지').element.value).toBe('  도쿄 ')
  })

  it.each([
    { result: '성공', path: '/trips/new', toast: '' },
    { result: '취소', path: '/trips/new', toast: '' },
    {
      result: '실패',
      path: '/?loginError',
      toast: '카카오 로그인에 실패했어요. 다시 시도해 주세요.',
    },
  ])(
    'NT80 카카오 로그인 $result 후 입력을 복원하고 새 요청을 보내지 않는다',
    async ({ path, toast }) => {
      server.use(http.get('*/api/me', loginRequired))
      const bodies = await startLogin()

      const { router, w } = await open(path)
      expect(router.currentRoute.value.fullPath).toBe('/trips/new')
      expect(input(w, '여행지').element.value).toBe('  도쿄 ')
      expect(radio(w, '국제').element.checked).toBe(true)
      expect(input(w, '여행방에서 쓸 내 이름').element.value).toBe(' 시온')
      expect(w.get('button[aria-expanded]').text()).toContain('12/3')
      expect(w.get('button[aria-expanded]').text()).toContain('12/6')
      expect(submit(w).attributes('disabled')).toBeUndefined()
      expect(bodies).toHaveLength(1)
      expect(goToLogin).toHaveBeenCalledTimes(1)
      expect(w.get('[role="status"]').text()).toBe(toast)
    },
  )

  it('NT80 다시 눌러 방을 만들고 생성 성공 후 다음 폼을 빈 상태로 연다', async () => {
    await startLogin()

    captureSuggestions(() => HttpResponse.json(mockPackingSuggestion))
    const bodies = capturePost()
    const { router, w } = await open()
    await submit(w).trigger('click')
    await vi.waitFor(() => expect(confirm(w).attributes('disabled')).toBeUndefined())
    await confirm(w).trigger('click')
    await vi.waitFor(() => expect(router.currentRoute.value.fullPath).toBe('/trips/newTrip_0007'))
    expect(bodies).toEqual([
      {
        destination: '도쿄',
        route: 'INTERNATIONAL',
        startDate: '2026-12-03',
        endDate: '2026-12-06',
        tripName: '졸업 여행',
        hostName: '시온',
        initialItems: { catalogItemIds: DEFAULT_IDS },
      },
    ])
    await router.push('/trips/new')
    expect(input(w, '여행지').element.value).toBe('')
    expect(submit(w).attributes('disabled')).toBeDefined()
    expect(window.sessionStorage.getItem(DRAFT_KEY)).toBeNull()
  })

  it('NT80 생성에 실패한 뒤 새로고침해도 고친 입력을 복원한다', async () => {
    await startLogin()
    captureSuggestions(() => HttpResponse.json(mockPackingSuggestion))
    capturePost(() =>
      HttpResponse.json(
        { code: 'INVALID_INPUT', message: '입력을 확인해 주세요.' },
        { status: 400 },
      ),
    )
    const { w } = await open()
    await input(w, '여행방에서 쓸 내 이름').setValue('하람')
    await submit(w).trigger('click')
    await vi.waitFor(() => expect(confirm(w).attributes('disabled')).toBeUndefined())
    await confirm(w).trigger('click')
    await vi.waitFor(() => expect(w.get('[role="status"]').text()).toBe('입력을 확인해 주세요.'))

    const { w: reloaded } = await open()
    expect(input(reloaded, '여행방에서 쓸 내 이름').element.value).toBe('하람')
    expect(input(reloaded, '여행지').element.value).toBe('  도쿄 ')
  })

  it('NT80 로그인 중 자정이 지나면 날짜를 복원하고 출발일 수정을 기다린다', async () => {
    const bodies = await startLogin()

    setToday('2026-12-04')
    const { w } = await open()
    expect(w.text()).toContain('출발일은 오늘이나 이후여야 해요')
    expect(submit(w).attributes('disabled')).toBeDefined()
    expect(bodies).toHaveLength(1)
  })

  it('짐을 고르는 사이 로그인이 풀리면 입력을 남기고 로그인으로 보낸다', async () => {
    capturePost(loginRequired)
    const { w } = await open()
    const covers = w
      .findAll('fieldset')
      .find((f) => f.get('legend').text().includes('여행 이미지'))!
      .findAll('button')
    expect(covers).toHaveLength(20)
    await covers[19]!.trigger('click')
    expect(covers[19]!.attributes('aria-pressed')).toBe('true')
    await toPicker(w)
    await confirm(w).trigger('click')
    await vi.waitFor(() => expect(goToLogin).toHaveBeenCalledWith('/trips/new'))
    expect(JSON.parse(window.sessionStorage.getItem(DRAFT_KEY)!)).toMatchObject({
      tripName: '  졸업 여행 ',
      destination: '  도쿄 ',
      hostName: ' 시온',
      coverId: 20,
    })
  })
})

describe('여행방 만들기 · 처음 짐 고르기', () => {
  const names = (w: VueWrapper) =>
    w.findAll('input[type="checkbox"]').map((c) => c.attributes('aria-label'))
  const box = (w: VueWrapper, name: string) =>
    w.get<HTMLInputElement>(`input[type="checkbox"][aria-label="${name}"]`)

  it('불러오는 동안 목적지와 출발 월을 알리고 설정 버튼을 잠근다', async () => {
    let release!: () => void
    captureSuggestions(async () => {
      await new Promise<void>((resolve) => (release = resolve))
      return HttpResponse.json(mockPackingSuggestion)
    })
    const { w } = await open()
    await fill(w)
    await submit(w).trigger('click')
    await vi.waitFor(() => expect(w.text()).toContain('12월 도쿄에 맞는 짐을 찾는 중이에요…'))
    expect(w.get('h2').text()).toBe('추천 짐으로 시작할까요?')
    expect(confirm(w).attributes('disabled')).toBeDefined()
    expect(button(w, '기본 짐만 쓰기')).toBeUndefined()
    release()
    await vi.waitFor(() => expect(confirm(w).attributes('disabled')).toBeUndefined())
  })

  it('추천이 있으면 칸마다 기본 짐은 체크하고 추천 짐은 체크하지 않은 채 끝에 둔다', async () => {
    const { w } = await open()
    await toPicker(w)
    expect(w.get('h2').text()).toBe('추천 짐으로 시작할까요?')
    expect(names(w)).toEqual(mockPackingSuggestion.items.map((i) => i.name))
    expect(box(w, '상비약').element.checked).toBe(true)
    expect(box(w, '모기 기피제').element.checked).toBe(false)
    expect(w.text()).toContain('5/7 선택')
    expect(w.text()).toContain('3/3 선택')
    expect(button(w, '기본 짐만 쓰기')).toBeDefined()
  })

  it('NT98 추천 짐 중 모기 기피제만 더 체크하고 설정하면 그 짐까지 보낸다', async () => {
    const bodies = capturePost()
    const { w } = await open()
    await toPicker(w)
    await box(w, '모기 기피제').setValue(true)
    expect(w.text()).toContain('6/7 선택')
    await confirm(w).trigger('click')
    await flushPromises()
    expect(bodies[0]!.initialItems).toEqual({ catalogItemIds: [1, 2, 3, 4, 5, 6, 11, 12, 13] })
  })

  it('체크를 풀면 그 짐을 빼고 보낸다', async () => {
    const bodies = capturePost()
    const { w } = await open()
    await toPicker(w)
    await box(w, '멀티탭').setValue(false)
    expect(w.text()).toContain('4/7 선택')
    await confirm(w).trigger('click')
    await flushPromises()
    expect(bodies[0]!.initialItems!.catalogItemIds).not.toContain(2)
  })

  it('기본 짐만 쓰기는 체크와 상관없이 기본 짐을 모두 보낸다', async () => {
    const bodies = capturePost()
    const { w } = await open()
    await toPicker(w)
    await box(w, '모기 기피제').setValue(true)
    await box(w, '멀티탭').setValue(false)
    await button(w, '기본 짐만 쓰기')!.trigger('click')
    await flushPromises()
    expect(bodies[0]!.initialItems).toEqual({ catalogItemIds: DEFAULT_IDS })
  })

  it('반입 규칙이 있는 짐은 줄 끝에 반입 주의를 단다', async () => {
    captureSuggestions(() =>
      HttpResponse.json({
        status: 'READY',
        items: [
          {
            catalogItemId: 1,
            name: '상비약',
            category: 'SHARED',
            quantity: 1,
            recommended: false,
            carriageCaution: false,
          },
          {
            catalogItemId: 9,
            name: '손소독제',
            category: 'SHARED',
            quantity: 2,
            recommended: true,
            carriageCaution: true,
          },
        ],
      } satisfies SuggestionResponse),
    )
    const { w } = await open()
    await toPicker(w)
    const rows = w.findAll('li')
    expect(rows[1]!.text()).toContain('손소독제')
    expect(rows[1]!.text()).toContain('2개')
    expect(rows[1]!.text()).toContain('반입 주의')
    expect(rows[0]!.text()).not.toContain('반입 주의')
    expect(w.text()).not.toContain('필수 짐')
  })

  it('NT99 추천이 오지 않으면 다시 불러오고, 다시 실패하면 기본 짐으로만 진행한다', async () => {
    const suggestions = captureSuggestions(() => defaultsOnly('FAILED'))
    const bodies = capturePost()
    const { router, w } = await open()
    await fill(w)
    await submit(w).trigger('click')
    await vi.waitFor(() => expect(w.get('h2').text()).toBe('추천 짐을 불러오지 못했어요'))
    expect(button(w, '다시 불러오기')).toBeDefined()
    expect(button(w, '기본 짐 목록으로 진행하기')).toBeDefined()

    await button(w, '다시 불러오기')!.trigger('click')
    await vi.waitFor(() => expect(w.get('h2').text()).toBe('이번에도 불러오지 못했어요'))
    expect(suggestions.map((s) => s.retry)).toEqual([false, true])
    expect(button(w, '다시 불러오기')).toBeUndefined()

    await button(w, '기본 짐 목록으로 진행하기')!.trigger('click')
    expect(w.get('h2').text()).toBe('기본 짐으로 시작할까요?')
    expect(w.text()).toContain('5/5 선택')
    expect(button(w, '기본 짐만 쓰기')).toBeUndefined()
    await confirm(w).trigger('click')
    await vi.waitFor(() => expect(router.currentRoute.value.fullPath).toBe('/trips/newTrip_0007'))
    expect(bodies[0]!.initialItems).toEqual({ catalogItemIds: DEFAULT_IDS })
  })

  it('다시 불러오는 동안 버튼이 불러오는 중을 알리고, 기본 짐으로 가면 늦은 응답은 버린다', async () => {
    let release!: () => void
    let calls = 0
    captureSuggestions(async () => {
      calls += 1
      if (calls === 1) return defaultsOnly('FAILED')
      await new Promise<void>((resolve) => (release = resolve))
      return HttpResponse.json(mockPackingSuggestion)
    })
    const { w } = await open()
    await fill(w)
    await submit(w).trigger('click')
    await vi.waitFor(() => expect(button(w, '다시 불러오기')).toBeDefined())
    await button(w, '다시 불러오기')!.trigger('click')
    await vi.waitFor(() => expect(release).toBeTypeOf('function'))
    expect(button(w, '불러오는 중…')!.attributes('disabled')).toBeDefined()
    await button(w, '기본 짐 목록으로 진행하기')!.trigger('click')
    release()
    await flushPromises()
    expect(w.get('h2').text()).toBe('기본 짐으로 시작할까요?')
    expect(names(w)).not.toContain('모기 기피제')
  })

  it('요청이 아예 실패해도 같은 실패 화면을 보이고, 기본 짐으로 진행하면 기본 목록으로 만든다', async () => {
    captureSuggestions(() => HttpResponse.error())
    const bodies = capturePost()
    const { router, w } = await open()
    await fill(w)
    await submit(w).trigger('click')
    await vi.waitFor(() => expect(w.get('h2').text()).toBe('추천 짐을 불러오지 못했어요'))
    await button(w, '기본 짐 목록으로 진행하기')!.trigger('click')
    await vi.waitFor(() => expect(router.currentRoute.value.fullPath).toBe('/trips/newTrip_0007'))
    expect(bodies[0]!.initialItems).toBeUndefined()
  })

  it('NT100 여행지를 알아보지 못하면 기본 짐만 보이고 다시 불러오기가 없다', async () => {
    captureSuggestions(() => defaultsOnly('NONE'))
    const { w } = await open()
    await toPicker(w)
    expect(w.get('h2').text()).toBe('기본 짐으로 시작할까요?')
    expect(w.text()).toContain('여행지 정보를 찾지 못해 기본 짐만 보여드려요')
    expect(button(w, '다시 불러오기')).toBeUndefined()
    expect(button(w, '기본 짐만 쓰기')).toBeUndefined()
    expect(names(w)).toHaveLength(8)
  })

  it('여행지는 알아봤지만 추천 짐이 없으면 문구 없이 기본 짐으로 시작한다', async () => {
    captureSuggestions(() => defaultsOnly('READY'))
    const bodies = capturePost()
    const { w } = await open()
    await toPicker(w)
    expect(w.get('h2').text()).toBe('기본 짐으로 시작할까요?')
    expect(w.text()).not.toContain('여행지 정보를 찾지 못해')
    expect(button(w, '기본 짐만 쓰기')).toBeUndefined()
    await confirm(w).trigger('click')
    await flushPromises()
    expect(bodies[0]!.initialItems).toEqual({ catalogItemIds: DEFAULT_IDS })
  })

  it('추천 기능이 꺼져 있으면 문구 없이 기본 짐만 보인다', async () => {
    captureSuggestions(() => defaultsOnly('OFF'))
    const { w } = await open()
    await toPicker(w)
    expect(w.get('h2').text()).toBe('기본 짐으로 시작할까요?')
    expect(w.text()).not.toContain('여행지 정보를 찾지 못해')
  })

  it('뒤로를 누르면 입력이 남은 폼으로 돌아간다', async () => {
    const { router, w } = await open()
    await toPicker(w)
    await w.get('button[aria-label="뒤로"]').trigger('click')
    await vi.waitFor(() => expect(router.currentRoute.value.fullPath).toBe('/trips/new'))
    expect(input(w, '여행지').element.value).toBe('  도쿄 ')
    expect(submit(w).attributes('disabled')).toBeUndefined()
  })
  it.each([
    { status: 404, code: 'NOT_FOUND' },
    { status: 500, code: 'INTERNAL_ERROR' },
  ] as const)(
    '짐 제안이 $status $code면 실패 화면을 보이고 방은 만들 수 있다',
    async ({ status, code }) => {
      captureSuggestions(() =>
        HttpResponse.json(
          { code, message: '잠시 후 다시 시도해 주세요.' } satisfies ErrorResponse,
          { status },
        ),
      )
      const bodies = capturePost()
      const { router, w } = await open()
      await fill(w)
      await submit(w).trigger('click')
      await vi.waitFor(() => expect(w.get('h2').text()).toBe('추천 짐을 불러오지 못했어요'))
      await button(w, '기본 짐 목록으로 진행하기')!.trigger('click')
      await vi.waitFor(() => expect(router.currentRoute.value.fullPath).toBe('/trips/newTrip_0007'))
      expect(bodies[0]!.initialItems).toBeUndefined()
    },
  )

  it('앞선 시도의 기본 짐을 다른 입력의 요청에 쓰지 않는다', async () => {
    let calls = 0
    captureSuggestions(() => (++calls === 1 ? defaultsOnly('FAILED') : HttpResponse.error()))
    const bodies = capturePost()
    const { router, w } = await open()
    await fill(w)
    await submit(w).trigger('click')
    await vi.waitFor(() => expect(button(w, '다시 불러오기')).toBeDefined())
    await w.get('button[aria-label="뒤로"]').trigger('click')
    await vi.waitFor(() => expect(router.currentRoute.value.fullPath).toBe('/trips/new'))
    await radio(w, '국내').setValue(true)
    await submit(w).trigger('click')
    await vi.waitFor(() => expect(button(w, '다시 불러오기')).toBeDefined())
    await button(w, '기본 짐 목록으로 진행하기')!.trigger('click')
    await vi.waitFor(() => expect(bodies).toHaveLength(1))
    expect(bodies[0]!.route).toBe('DOMESTIC')
    expect(bodies[0]!.initialItems).toBeUndefined()
  })

  it('NT104 고른 짐을 서버가 거절하면 토스트를 띄우고 폼으로 돌아가 다시 부르게 한다', async () => {
    capturePost(() =>
      HttpResponse.json(
        {
          code: 'INVALID_INPUT',
          message: '고를 수 없는 짐이 있어요. 다시 불러와 주세요.',
        } satisfies ErrorResponse,
        { status: 400 },
      ),
    )
    const { router, w } = await open()
    await toPicker(w)
    await confirm(w).trigger('click')
    await vi.waitFor(() => expect(router.currentRoute.value.fullPath).toBe('/trips/new'))
    expect(w.get('[role="status"]').text()).toBe('고를 수 없는 짐이 있어요. 다시 불러와 주세요.')
    expect(submit(w).attributes('disabled')).toBeUndefined()
  })

  it('뒤로 간 뒤 기기 앞으로로 짐 고르기에 다시 들어오면 폼으로 돌린다', async () => {
    const { router, w } = await open()
    await toPicker(w)
    await w.get('button[aria-label="뒤로"]').trigger('click')
    await vi.waitFor(() => expect(router.currentRoute.value.fullPath).toBe('/trips/new'))
    router.forward()
    await vi.waitFor(() => expect(router.currentRoute.value.fullPath).toBe('/trips/new'))
    await flushPromises()
    expect(w.find('h2').exists()).toBe(false)
  })

  it('단계가 바뀌면 제목으로 포커스를 옮긴다', async () => {
    captureSuggestions(() => defaultsOnly('FAILED'))
    const { w } = await open()
    await fill(w)
    await submit(w).trigger('click')
    await vi.waitFor(() => expect(w.get('h2').text()).toBe('추천 짐을 불러오지 못했어요'))
    await vi.waitFor(() => expect(document.activeElement).toBe(w.get('h2').element))
  })
  it('응답 없이 멈추면 브라우저 쪽 제한 시간 뒤에 실패 화면을 보인다', async () => {
    captureSuggestions(() => new Promise<Response>(() => {}))
    const { w } = await open()
    await fill(w)
    vi.useFakeTimers({ toFake: ['Date', 'setTimeout', 'clearTimeout'] })
    await submit(w).trigger('click')
    await vi.advanceTimersByTimeAsync(7_000)
    expect(w.get('h2').text()).toBe('추천 짐으로 시작할까요?')
    await vi.advanceTimersByTimeAsync(2_000)
    await vi.waitFor(() => expect(w.get('h2').text()).toBe('추천 짐을 불러오지 못했어요'))
  })
  it('짐 제안이 403이면 서버 문구를 띄우고 폼으로 돌아간다', async () => {
    captureSuggestions(() =>
      HttpResponse.json(
        {
          code: 'FORBIDDEN',
          message: '페이지를 새로 고친 뒤 다시 시도해 주세요.',
        } satisfies ErrorResponse,
        { status: 403 },
      ),
    )
    const { router, w } = await open()
    await fill(w)
    await submit(w).trigger('click')
    await vi.waitFor(() =>
      expect(w.get('[role="status"]').text()).toBe('페이지를 새로 고친 뒤 다시 시도해 주세요.'),
    )
    expect(router.currentRoute.value.fullPath).toBe('/trips/new')
  })
})

describe('여행방 만들기 · 모의 시작 경로 (#339)', () => {
  /** 짐 제안을 보이고 '선택한 짐으로 설정'으로 만든 뒤 홈에 갈 때까지 기다린다. */
  async function createFromPicker(
    w: VueWrapper,
    router: Awaited<ReturnType<typeof open>>['router'],
  ) {
    await vi.waitFor(() => expect(confirm(w).attributes('disabled')).toBeUndefined())
    await confirm(w).trigger('click')
    await vi.waitFor(() => expect(router.currentRoute.value.fullPath).toBe('/trips/newTrip_0007'))
  }

  it('/beta/demo로 시작하면 만들기 화면을 열고 모의 방(DEMO)으로 만든다', async () => {
    const bodies = capturePost()
    const { router, w } = await open('/beta/demo')
    expect(router.currentRoute.value.name).toBe('trip-create')

    await fill(w)
    await submit(w).trigger('click')
    await createFromPicker(w, router)

    expect(bodies).toHaveLength(1)
    expect(bodies[0]!.betaCohort).toBe('DEMO')
  })

  it('모의 방을 만든 뒤 같은 탭에서 다시 만들면 일반 방으로 보낸다', async () => {
    const bodies = capturePost()
    const { router, w } = await open('/beta/demo')
    await fill(w)
    await submit(w).trigger('click')
    await createFromPicker(w, router)

    await router.push('/trips/new')
    await flushPromises()
    await fill(w)
    await submit(w).trigger('click')
    await vi.waitFor(() => expect(router.currentRoute.value.query.step).toBe('items'))
    await vi.waitFor(() => expect(confirm(w).attributes('disabled')).toBeUndefined())
    await confirm(w).trigger('click')
    await vi.waitFor(() => expect(bodies).toHaveLength(2))

    expect(bodies[0]!.betaCohort).toBe('DEMO')
    expect(bodies[1]).not.toHaveProperty('betaCohort')
    expect(window.sessionStorage.getItem(DEMO_KEY)).toBeNull()
  })

  it('모의로 시작해 로그인을 다녀오면 입력과 모의 선택을 그대로 두고 DEMO로 만든다', async () => {
    captureSuggestions(loginRequired)
    const { w } = await open('/beta/demo')
    await fill(w)
    await submit(w).trigger('click')
    await vi.waitFor(() => expect(goToLogin).toHaveBeenCalledWith('/trips/new'))

    captureSuggestions(() => HttpResponse.json(mockPackingSuggestion))
    const bodies = capturePost()
    const { router, w: back } = await open()
    await submit(back).trigger('click')
    await createFromPicker(back, router)

    expect(bodies[0]!.betaCohort).toBe('DEMO')
  })

  it('모의로 시작해 카카오 로그인이 실패해도(?loginError) 입력과 모의 선택을 남겨 DEMO로 만든다', async () => {
    captureSuggestions(loginRequired)
    const { w } = await open('/beta/demo')
    await fill(w)
    await submit(w).trigger('click')
    await vi.waitFor(() => expect(goToLogin).toHaveBeenCalledWith('/trips/new'))

    server.use(http.get('*/api/me', loginRequired))
    const { router, w: back } = await open('/?loginError')
    await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('trip-create'))
    expect(input(back, '여행지').element.value).toBe('  도쿄 ')

    captureSuggestions(() => HttpResponse.json(mockPackingSuggestion))
    const bodies = capturePost()
    await submit(back).trigger('click')
    await createFromPicker(back, router)

    expect(bodies[0]!.betaCohort).toBe('DEMO')
  })

  it.each([
    ['초대 미리보기', '/invites/abc'],
    ['기존 방 홈', '/trips/tokyoTrip_42'],
    ['처리방침', '/privacy'],
  ])('만들지 않고 %s(으)로 가면 모의 선택을 지우고, 돌아와 만들면 일반 방이다', async (_, path) => {
    const bodies = capturePost()
    const { router, w } = await open('/beta/demo')
    await router.push(path)
    await flushPromises()
    expect(window.sessionStorage.getItem(DEMO_KEY)).toBeNull()

    await router.push('/trips/new')
    await flushPromises()
    await fill(w)
    await submit(w).trigger('click')
    await createFromPicker(w, router)

    expect(bodies[0]).not.toHaveProperty('betaCohort')
  })

  it('로그인 실패가 아닌 사이트 주소로 다시 들어와 만들기가 열리면 모의 선택을 지운다', async () => {
    server.use(http.get('*/api/me', () => HttpResponse.json({ ...mockMe, lastTripId: null })))
    const { router } = await open('/beta/demo')
    await router.push('/')
    await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('trip-create'))

    expect(window.sessionStorage.getItem(DEMO_KEY)).toBeNull()
  })

  it('짐 고르기 단계로 가거나 폼으로 돌아와도 만들기 흐름이라 모의 선택을 남긴다', async () => {
    const { router, w } = await open('/beta/demo')
    await toPicker(w)
    router.back()
    await vi.waitFor(() => expect(router.currentRoute.value.query.step).toBeUndefined())

    expect(window.sessionStorage.getItem(DEMO_KEY)).toBe('1')
  })

  it('이미 로그인해 마지막 방이 있어도 /beta/demo는 그 방이 아니라 만들기로 간다', async () => {
    const { router } = await open('/beta/demo')

    expect(router.currentRoute.value.name).toBe('trip-create')
  })
})
