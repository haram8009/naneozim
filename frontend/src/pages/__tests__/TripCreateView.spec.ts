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

type CreateTripRequest = components['schemas']['CreateTripRequest']
type CreateTripResponse = components['schemas']['CreateTripResponse']
type ErrorResponse = components['schemas']['ErrorResponse']

vi.mock('@/router/goToLogin', () => ({ goToLogin: vi.fn<(path: string) => void>() }))

/** 서울 2026-12-03(목) 아침. 날짜만 가짜로 두어 MSW와 화면의 타이머는 그대로 돈다. */
const setToday = (date: string) => vi.setSystemTime(new Date(`${date}T09:00:00+09:00`))
const DRAFT_KEY = 'naneozim:trip-create-draft'

let wrapper: VueWrapper | undefined
beforeEach(() => {
  vi.useFakeTimers({ toFake: ['Date'] })
  setToday('2026-12-03')
})
afterEach(() => {
  wrapper?.unmount()
  window.sessionStorage.removeItem(DRAFT_KEY)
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
const submit = (w: VueWrapper) => w.findAll('button').find((b) => b.text() === '여행방 만들기')!

async function pickDates(w: VueWrapper, ...labels: string[]) {
  await w.get('button[aria-expanded]').trigger('click')
  for (const label of labels) await w.get(`button[aria-label="${label}"]`).trigger('click')
}

async function fill(w: VueWrapper) {
  await input(w, '어디로 가나요?').setValue('  도쿄 ')
  await radio(w, '국제').setValue(true)
  await pickDates(w, '12월 3일 목요일, 오늘', '12월 6일 일요일')
  await input(w, '여행방에서 쓸 내 이름').setValue(' 시온')
}

function capturePost(
  respond = () => HttpResponse.json({ tripId: 7 } satisfies CreateTripResponse, { status: 201 }),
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
  const { w } = await open()
  await fill(w)
  await submit(w).trigger('click')
  await vi.waitFor(() => expect(goToLogin).toHaveBeenCalledWith('/trips/new'))
}

describe('여행방 만들기', () => {
  it('처음에는 모든 칸이 비어 있고 만들기 버튼이 잠겨 있다', async () => {
    const { w } = await open()
    expect(w.get('h1').text()).toBe('새 여행방')
    expect(w.find('a[aria-label="뒤로"]').exists()).toBe(false)
    expect(input(w, '어디로 가나요?').element.value).toBe('')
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

  it('NT01 모두 넣고 만들면 다듬은 값을 보내고 만든 방의 홈으로 간다', async () => {
    const bodies = capturePost()
    const { router, w } = await open()
    await fill(w)
    expect(w.text()).toContain('2/10')
    await submit(w).trigger('click')
    await flushPromises()
    expect(bodies).toEqual([
      {
        destination: '도쿄',
        route: 'INTERNATIONAL',
        startDate: '2026-12-03',
        endDate: '2026-12-06',
        hostName: '시온',
      },
    ])
    await vi.waitFor(() => expect(router.currentRoute.value.fullPath).toBe('/trips/7'))
  })

  it.each(['어디로 가나요?', '여행방에서 쓸 내 이름'])(
    'NT02 %s 칸이 비거나 공백뿐이면 만들 수 없다',
    async (label) => {
      const { w } = await open()
      await fill(w)
      await input(w, label).setValue('   ')
      expect(submit(w).attributes('disabled')).toBeDefined()
    },
  )

  it('NT02 국내·국제나 날짜를 고르지 않으면 만들 수 없다', async () => {
    const { w } = await open()
    await input(w, '어디로 가나요?').setValue('제주')
    await input(w, '여행방에서 쓸 내 이름').setValue('시온')
    expect(submit(w).attributes('disabled')).toBeDefined()
    await radio(w, '국내').setValue(true)
    expect(submit(w).attributes('disabled')).toBeDefined()
  })

  it('NT03 출발일과 종료일이 같은 당일치기도 만든다', async () => {
    const bodies = capturePost()
    const { w } = await open()
    await input(w, '어디로 가나요?').setValue('제주')
    await radio(w, '국내').setValue(true)
    await pickDates(w, '12월 5일 토요일', '12월 5일 토요일')
    await input(w, '여행방에서 쓸 내 이름').setValue('시온')
    await submit(w).trigger('click')
    await flushPromises()
    expect(bodies[0]).toMatchObject({ startDate: '2026-12-05', endDate: '2026-12-05' })
  })

  it('NT54 고른 출발일이 그사이 어제가 되면 이유를 보이고 보내지 않는다', async () => {
    const bodies = capturePost()
    const { w } = await open()
    await fill(w)
    setToday('2026-12-04')
    await submit(w).trigger('click')
    await flushPromises()
    expect(bodies).toEqual([])
    expect(w.text()).toContain('출발일은 오늘이나 이후여야 해요')
    expect(submit(w).attributes('disabled')).toBeDefined()
  })

  it('보내는 동안 버튼을 잠가 두 번 눌러도 한 번만 만든다', async () => {
    const bodies = capturePost()
    server.use(
      http.post('*/api/trips', async ({ request }) => {
        bodies.push((await request.json()) as CreateTripRequest)
        await delay(50)
        return HttpResponse.json({ tripId: 7 } satisfies CreateTripResponse, { status: 201 })
      }),
    )
    const { w } = await open()
    await fill(w)
    await submit(w).trigger('click')
    expect(submit(w).attributes('disabled')).toBeDefined()
    await submit(w).trigger('click')
    await vi.waitFor(() => expect(bodies).toHaveLength(1))
  })

  it('서버가 입력을 거절하면 문구를 토스트로 띄우고 다시 누를 수 있다', async () => {
    capturePost(() =>
      HttpResponse.json(
        {
          code: 'INVALID_INPUT',
          message: '지난 날짜는 출발일로 고를 수 없어요.',
        } satisfies ErrorResponse,
        { status: 400 },
      ),
    )
    const { router, w } = await open()
    await fill(w)
    await submit(w).trigger('click')
    await flushPromises()
    expect(w.get('[role="status"]').text()).toBe('지난 날짜는 출발일로 고를 수 없어요.')
    expect(router.currentRoute.value.fullPath).toBe('/trips/new')
    expect(submit(w).attributes('disabled')).toBeUndefined()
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
      const bodies = capturePost(loginRequired)
      server.use(http.get('*/api/me', loginRequired))
      await startLogin()

      const { router, w } = await open(path)
      expect(router.currentRoute.value.fullPath).toBe('/trips/new')
      expect(input(w, '어디로 가나요?').element.value).toBe('  도쿄 ')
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
    const initialBodies = capturePost(loginRequired)
    await startLogin()

    const bodies = capturePost()
    const { router, w } = await open()
    await submit(w).trigger('click')
    await vi.waitFor(() => expect(router.currentRoute.value.fullPath).toBe('/trips/7'))
    expect(bodies).toEqual(initialBodies)
    await router.push('/trips/new')
    expect(input(w, '어디로 가나요?').element.value).toBe('')
    expect(submit(w).attributes('disabled')).toBeDefined()
    expect(window.sessionStorage.getItem(DRAFT_KEY)).toBeNull()
  })

  it('NT80 생성에 실패한 뒤 새로고침해도 고친 입력을 복원한다', async () => {
    capturePost(loginRequired)
    await startLogin()
    capturePost(() =>
      HttpResponse.json(
        { code: 'INVALID_INPUT', message: '입력을 확인해 주세요.' },
        { status: 400 },
      ),
    )
    const { w } = await open()
    await input(w, '여행방에서 쓸 내 이름').setValue('하람')
    await submit(w).trigger('click')
    await vi.waitFor(() => expect(w.get('[role="status"]').text()).toBe('입력을 확인해 주세요.'))

    const { w: reloaded } = await open()
    expect(input(reloaded, '여행방에서 쓸 내 이름').element.value).toBe('하람')
    expect(input(reloaded, '어디로 가나요?').element.value).toBe('  도쿄 ')
  })

  it('NT80 로그인 중 자정이 지나면 날짜를 복원하고 출발일 수정을 기다린다', async () => {
    const bodies = capturePost(loginRequired)
    await startLogin()

    setToday('2026-12-04')
    const { w } = await open()
    expect(w.text()).toContain('출발일은 오늘이나 이후여야 해요')
    expect(submit(w).attributes('disabled')).toBeDefined()
    expect(bodies).toHaveLength(1)
  })
})
