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

let wrapper: VueWrapper | undefined
beforeEach(() => {
  vi.useFakeTimers({ toFake: ['Date'] })
  setToday('2026-12-03')
})
afterEach(() => {
  wrapper?.unmount()
  vi.useRealTimers()
  vi.mocked(goToLogin).mockClear()
})

async function open() {
  const router = createAppRouter(createMemoryHistory())
  wrapper = mount(App, { global: { plugins: [createPinia(), router] }, attachTo: document.body })
  await router.push('/trips/new')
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

  it('로그인하지 않았으면 이 화면으로 돌아오게 로그인으로 보낸다', async () => {
    capturePost(() =>
      HttpResponse.json(
        { code: 'UNAUTHENTICATED', message: '로그인해 주세요.' } satisfies ErrorResponse,
        { status: 401 },
      ),
    )
    const { w } = await open()
    await fill(w)
    await submit(w).trigger('click')
    await flushPromises()
    expect(goToLogin).toHaveBeenCalledWith('/trips/new')
  })
})
