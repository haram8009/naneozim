import { afterEach, beforeEach, describe, expect, it, vi, onTestFinished } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import { nextTick } from 'vue'
import { http, HttpResponse } from 'msw'
import App from '@/App.vue'
import type { components } from '@/api/schema'
import {
  mockCarriagePreview,
  mockItemAnalysis,
  mockItemValidation,
  mockMyItems,
  mockTripHome,
} from '@/mocks/handlers'
import { server } from '@/mocks/server'
import { createAppRouter } from '@/router'
import { goToLogin } from '@/router/goToLogin'
import { PREVIEW_WAIT_MS } from '@/composables/useSaveAfterAnalysis'
import { setStepper } from '@/__tests__/stepper'

type Schemas = components['schemas']
vi.mock('@/router/goToLogin', () => ({ goToLogin: vi.fn<(path: string) => void>() }))
type Row = Schemas['ItemAnalysis']

// 전송은 허용해 둔다. 안내는 아래 '전송 안내' 묶음에서 선택을 바꿔 본다.
beforeEach(() => void preferences(true))
let wrapper: VueWrapper | undefined
afterEach(() => wrapper?.unmount())

async function open(path = '/trips/tokyoTrip_42/my-items/new') {
  const router = createAppRouter(createMemoryHistory())
  const w = mount(App, { global: { plugins: [createPinia(), router] }, attachTo: document.body })
  wrapper = w
  await router.push(path)
  await router.isReady()
  await flushPromises()
  return w
}

const field = (w: VueWrapper, label: string) =>
  w.get<HTMLInputElement>(
    `#${w
      .findAll('label')
      .find((l) => l.text() === label)!
      .attributes('for')}`,
  )
const nameField = (w: VueWrapper) => field(w, '무엇을 챙기나요?')
const weight = (w: VueWrapper) => field(w, '무게 (1개) g')
const button = (w: VueWrapper, text: string) => w.findAll('button').find((b) => b.text() === text)
const dialog = (w: VueWrapper) => w.find('[role="dialog"]')
const disabled = (w: VueWrapper, text: string) => button(w, text)!.attributes('disabled')
const shown = (w: VueWrapper, text: string) => vi.waitFor(() => expect(w.text()).toContain(text))

async function press(w: VueWrapper, text: string) {
  await button(w, text)!.trigger('click')
  await flushPromises()
}

/** 이름을 적고 칸을 떠난다. */
async function enterName(w: VueWrapper, name: string) {
  await nameField(w).setValue(name)
  await nameField(w).trigger('blur')
}

/** 위험 품목이라 비운 위치를 위탁으로 고른다(#803). */
async function pickChecked(w: VueWrapper) {
  await shown(w, '어디에 넣을지 골라 주세요')
  await w
    .findAll('label')
    .find((l) => l.text().startsWith('위탁'))!
    .get('input')
    .setValue(true)
}

/** 분석을 붙잡아 두고 답을 정한다. 답하지 않으면 분석 중이다. */
function hold() {
  const names: string[] = []
  const answers: ((patch?: Partial<Row>) => void)[] = []
  server.use(
    http.post('*/api/trips/:tripId/item-analyses', async ({ request }) => {
      const { rows } = (await request.json()) as Schemas['ItemAnalysesRequest']
      names.push(rows[0]!.name)
      const patch = await new Promise<Partial<Row> | undefined>((r) => answers.push(r))
      return HttpResponse.json({ rows: [{ ...mockItemAnalysis(rows[0]!.name), ...patch }] })
    }),
  )
  return { names, answers }
}

/** 분석이 늘 같은 상태로 끝나게 한다. */
function always(patch: Partial<Row>) {
  const names: string[] = []
  server.use(
    http.post('*/api/trips/:tripId/item-analyses', async ({ request }) => {
      const { rows } = (await request.json()) as Schemas['ItemAnalysesRequest']
      names.push(rows[0]!.name)
      return HttpResponse.json({ rows: [{ ...mockItemAnalysis(rows[0]!.name), ...patch }] })
    }),
  )
  return names
}
const NOTHING = {
  catalogItem: null,
  candidates: [],
  unitWeightG: null,
  weightSource: 'UNKNOWN',
} satisfies Partial<Row>

function preferences(textEnabled: boolean | null, ai = { on: true }) {
  const choices: Schemas['UpdateAiPreferencesRequest'][] = []
  const saved = (): Schemas['AiPreferencesResponse'] => ({
    textEnabled,
    photoAcknowledged: null,
    noticeVersion: { text: 4, photo: 1 },
    available: { text: ai.on, photo: false },
  })
  server.use(
    http.get('*/api/me/ai-preferences', () => HttpResponse.json(saved())),
    http.patch('*/api/me/ai-preferences', async ({ request }) => {
      const body = (await request.json()) as Schemas['UpdateAiPreferencesRequest']
      choices.push(body)
      textEnabled = body.enabled
      return HttpResponse.json(saved())
    }),
  )
  return choices
}

function capturePost() {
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

const radio = (w: VueWrapper, text: string) =>
  w
    .findAll('label')
    .find((l) => l.text() === text)!
    .get<HTMLInputElement>('input')
const batteryCaution = {
  cautionItem: { catalogItemId: 2301, name: '보조배터리', unitWeightG: 200 },
  availability: mockCarriagePreview('보조배터리', 1, {}).carriage,
}

/**
 * 이름을 적고 칸을 떠나지 않은 채 저장 버튼을 한 번 누른다(#806).
 * 브라우저처럼 누르기 시작할 때 포커스가 옮겨 가고, 그사이 버튼이 잠기면 click이 생기지 않는다.
 */
async function typeAndPress(w: VueWrapper, name: string, text = '추가') {
  nameField(w).element.focus()
  await nameField(w).setValue(name)
  const down = new MouseEvent('mousedown', { bubbles: true, cancelable: true })
  const target = button(w, text)!
  if (target.element.dispatchEvent(down)) nameField(w).element.blur()
  await nextTick()
  if (!target.element.disabled) await target.trigger('click')
  await flushPromises()
}

describe('이름을 적고 바로 저장 (#806)', () => {
  const pause = (ms = 60) => new Promise((resolve) => setTimeout(resolve, ms))

  it('한 번 누르면 분석을 기다렸다가 예상 무게를 채워 한 번만 저장한다', async () => {
    const { names, answers } = hold()
    const bodies = capturePost()
    const w = await open()
    await typeAndPress(w, '배터리팩 거치대')
    await vi.waitFor(() => expect(answers).toHaveLength(1))
    expect(w.text()).toContain('반입 조건 확인 중…')
    expect(disabled(w, '추가')).toBeDefined()
    await press(w, '추가')
    expect(bodies).toEqual([])
    answers[0]!({ status: 'READY', candidates: [], unitWeightG: 180, weightSource: 'AI' })
    await vi.waitFor(() => expect(bodies).toHaveLength(1))
    await pause()
    expect(names).toHaveLength(1)
    expect(bodies).toEqual([
      expect.objectContaining({ name: '배터리팩 거치대', weightG: 180, weightEstimated: true }),
    ])
  })

  it('분석이 먼저 끝나도 반입 미리보기를 기다렸다가 저장한다', async () => {
    preferences(false)
    const bodies = capturePost()
    let previewed = false
    server.use(
      http.get('*/api/trips/:tripId/me/carriage-preview', async () => {
        await pause(200)
        previewed = true
        return HttpResponse.json(mockCarriagePreview('카메라'))
      }),
    )
    const w = await open()
    await typeAndPress(w, '카메라')
    expect(bodies).toEqual([])
    expect(disabled(w, '추가')).toBeDefined()
    await vi.waitFor(() => expect(bodies).toHaveLength(1))
    expect(previewed).toBe(true)
  })

  it('위험 품목이라 위치를 비웠으면 저장하지 않고, 다시 누르면 저장한다', async () => {
    const bodies = capturePost()
    const w = await open()
    await typeAndPress(w, '보조배터리')
    await shown(w, '어디에 넣을지 골라 주세요')
    await vi.waitFor(() => expect(disabled(w, '추가')).toBeUndefined())
    await pause()
    expect(bodies).toEqual([])
    expect(dialog(w).exists()).toBe(false)
    expect(document.activeElement).toBe(button(w, '추가')!.element)
    await press(w, '추가')
    await shown(w, '배터리 정보')
  })

  it('위험 품목일 수 있다고 나오면 저장하지 않는다', async () => {
    always({ ...batteryCaution, candidates: [] })
    const bodies = capturePost()
    const w = await open()
    await radio(w, '기내').setValue(true)
    await typeAndPress(w, '배터리')
    await shown(w, '보조배터리 기준으로 반입 조건을 확인해요.')
    await vi.waitFor(() => expect(disabled(w, '추가')).toBeUndefined())
    await pause()
    expect(bodies).toEqual([])
  })

  it('분석에 실패하면 저장하지 않고 미확인으로 저장할지 보이게 둔다', async () => {
    always({ ...NOTHING, status: 'FAILED' })
    const bodies = capturePost()
    const w = await open()
    await typeAndPress(w, '드론')
    await vi.waitFor(() => expect(button(w, '미확인으로 저장')).toBeDefined())
    await vi.waitFor(() => expect(disabled(w, '미확인으로 저장')).toBeUndefined())
    await pause()
    expect(bodies).toEqual([])
    await press(w, '미확인으로 저장')
    await vi.waitFor(() => expect(bodies).toHaveLength(1))
  })

  it('전송 안내가 뜨면 저장하지 않는다', async () => {
    preferences(null)
    const bodies = capturePost()
    const w = await open()
    await typeAndPress(w, '드론')
    await vi.waitFor(() => expect(dialog(w).exists()).toBe(true))
    await pause()
    expect(bodies).toEqual([])
  })

  it('한도 안내가 뜨면 사전에 있는 이름이어도 저장하지 않는다', async () => {
    always({ ...NOTHING, status: 'LIMITED' })
    const bodies = capturePost()
    const w = await open()
    await typeAndPress(w, '카메라')
    await vi.waitFor(() => expect(dialog(w).exists()).toBe(true))
    await pause(400)
    expect(bodies).toEqual([])
  })

  it.each([
    ['분석을 취소하면', (w: VueWrapper) => press(w, '분석 취소')],
    ['이름을 고치면', (w: VueWrapper) => nameField(w).setValue('우산')],
  ])('기다리는 동안 %s 저장하지 않는다', async (_, stop) => {
    const { answers } = hold()
    const bodies = capturePost()
    const w = await open()
    await typeAndPress(w, '배터리팩 거치대')
    await vi.waitFor(() => expect(answers).toHaveLength(1))
    await stop(w)
    answers[0]!()
    await pause(400)
    expect(bodies).toEqual([])
    expect(disabled(w, '추가')).toBeUndefined()
  })

  it('기다리는 동안 화면을 떠나면 저장하지 않는다', async () => {
    const { answers } = hold()
    const bodies = capturePost()
    const w = await open()
    await typeAndPress(w, '배터리팩 거치대')
    await vi.waitFor(() => expect(answers).toHaveLength(1))
    await w.get('header a').trigger('click')
    await vi.waitFor(() => expect(w.get('h1').text()).not.toBe('짐 추가'))
    answers[0]!()
    await pause()
    expect(bodies).toEqual([])
  })

  it.each([
    [
      '전송을 거절한',
      false,
      '보조배터리',
      (w: VueWrapper) => w.text().includes('어디에 넣을지 골라 주세요'),
    ],
    ['전송을 고르지 않은', null, '드론', (w: VueWrapper) => dialog(w).exists()],
  ])('%s 계정은 두 번째 이름도 볼 것이 있으면 멈춘다', async (_, enabled, name, stoppedBy) => {
    preferences(enabled)
    const bodies = capturePost()
    const w = await open()
    await enterName(w, '카메라')
    await vi.waitFor(() => expect(weight(w).element.value).toBe('500'))
    await typeAndPress(w, name)
    await vi.waitFor(() => expect(stoppedBy(w)).toBe(true))
    await pause()
    expect(bodies).toEqual([])
  })

  it('미리보기를 먼저 받았어도 두 번째 이름의 전송 안내가 뜨면 멈춘다', async () => {
    preferences(null)
    const bodies = capturePost()
    const previewed: (string | null)[] = []
    onTestFinished(() => server.events.removeAllListeners())
    server.events.on('response:mocked', ({ request }) => {
      const url = new URL(request.url)
      if (url.pathname.endsWith('/carriage-preview')) previewed.push(url.searchParams.get('name'))
    })
    const w = await open()
    await enterName(w, '카메라')
    await vi.waitFor(() => expect(weight(w).element.value).toBe('500'))
    nameField(w).element.focus()
    await nameField(w).setValue('드론')
    await vi.waitFor(() => expect(previewed).toContain('드론'))
    await pause()
    await typeAndPress(w, '드론')
    await pause()
    expect(dialog(w).exists()).toBe(true)
    expect(bodies).toEqual([])
  })

  it('미리보기만 기다릴 때도 확인 중이라고 알리고, 실패하면 이어서 저장한다', async () => {
    preferences(false)
    const bodies = capturePost()
    const w = await open()
    await enterName(w, '카메라')
    await vi.waitFor(() => expect(weight(w).element.value).toBe('500'))
    server.use(http.get('*/api/trips/:tripId/me/carriage-preview', () => HttpResponse.error()))
    await typeAndPress(w, '우산', '추가')
    expect(w.text()).toContain('반입 조건 확인 중…')
    expect(bodies).toEqual([])
    await vi.waitFor(() => expect(bodies).toHaveLength(1))
  })

  it('미리보기가 오래 걸리면 더 기다리지 않고 저장한다', async () => {
    preferences(false)
    const bodies = capturePost()
    const w = await open()
    await enterName(w, '카메라')
    await vi.waitFor(() => expect(weight(w).element.value).toBe('500'))
    server.use(
      http.get('*/api/trips/:tripId/me/carriage-preview', () => new Promise<never>(() => {})),
    )
    vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'] })
    try {
      await typeAndPress(w, '우산')
      await vi.advanceTimersByTimeAsync(PREVIEW_WAIT_MS - 100)
      expect(bodies).toEqual([])
      await vi.advanceTimersByTimeAsync(200)
    } finally {
      vi.useRealTimers()
    }
    await vi.waitFor(() => expect(bodies).toHaveLength(1))
  })

  it('기다리는 동안 다른 칸에 쓰고 있으면 쓰다 만 값으로 저장하지 않는다', async () => {
    const { answers } = hold()
    const bodies = capturePost()
    const w = await open()
    await typeAndPress(w, '카메라')
    await vi.waitFor(() => expect(answers).toHaveLength(1))
    weight(w).element.focus()
    await weight(w).setValue('1')
    answers[0]!({ ...NOTHING, status: 'NONE' })
    await vi.waitFor(() => expect(disabled(w, '추가')).toBeUndefined())
    await pause()
    expect(bodies).toEqual([])
    expect(document.activeElement).toBe(weight(w).element)
  })

  it('짐 수정도 이름을 고치고 저장을 한 번 누르면 분석을 기다렸다가 저장한다', async () => {
    const { answers } = hold()
    const bodies = capturePatch()
    const w = await open('/trips/tokyoTrip_42/my-items/201')
    await typeAndPress(w, '카메라', '저장')
    await vi.waitFor(() => expect(answers).toHaveLength(1))
    expect(bodies).toEqual([])
    answers[0]!({ ...NOTHING, status: 'NONE' })
    await vi.waitFor(() => expect(bodies).toHaveLength(1))
    expect(bodies[0]).toMatchObject({ name: '카메라' })
  })

  it('분석이 끝나고 미리보기만 기다릴 때도 확인 중으로 보이고 취소할 수 있다', async () => {
    always({ ...NOTHING, status: 'FAILED' })
    const bodies = capturePost()
    let answer = () => {}
    server.use(
      http.get('*/api/trips/:tripId/me/carriage-preview', async () => {
        await new Promise<void>((resolve) => (answer = resolve))
        return HttpResponse.error()
      }),
    )
    const w = await open()
    await typeAndPress(w, '우산')
    await pause(400)
    expect(w.text()).toContain('반입 조건 확인 중…')
    expect(disabled(w, '추가')).toBeDefined()
    expect(nameField(w).attributes('aria-invalid')).toBeUndefined()
    await press(w, '분석 취소')
    await shown(w, '분석하지 못했어요')
    expect(disabled(w, '미확인으로 저장')).toBeUndefined()
    answer()
    await pause()
    expect(bodies).toEqual([])
  })

  it.each([
    [401, 'UNAUTHENTICATED'],
    [404, 'TRIP_NOT_FOUND'],
  ])('기다리던 미리보기가 %s이면 화면을 옮기고 저장하지 않는다', async (status, code) => {
    preferences(false)
    const bodies = capturePost()
    const w = await open()
    await enterName(w, '카메라')
    await vi.waitFor(() => expect(weight(w).element.value).toBe('500'))
    let failed = false
    server.use(
      http.get('*/api/trips/:tripId/me/carriage-preview', () => {
        failed = true
        return HttpResponse.json({ code, message: '오류' }, { status })
      }),
    )
    await typeAndPress(w, '우산')
    await vi.waitFor(() => expect(failed).toBe(true))
    await pause(200)
    expect(bodies).toEqual([])
  })

  it.each([
    ['주의 품목이면', '배터리', batteryCaution, '기준으로 반입 조건을 확인해요'],
    ['분석에 실패하면', '우산', { ...NOTHING, status: 'FAILED' as const }, '분석하지 못했어요'],
    ['한도 안내가 뜨면', '우산', { ...NOTHING, status: 'LIMITED' as const }, '오늘 분석 30회를'],
  ])('짐 수정도 %s 저장하지 않고 멈춘다', async (_, name, row, seen) => {
    always(row)
    const bodies = capturePatch()
    const w = await open('/trips/tokyoTrip_42/my-items/201')
    await typeAndPress(w, name, '저장')
    await shown(w, seen)
    await vi.waitFor(() => expect(w.text()).not.toContain('반입 조건 확인 중…'))
    await pause()
    expect(bodies).toEqual([])
  })
})

describe('짐 추가 · 이름 자동 분석', () => {
  it('NT105a 후보 없이 배터리를 입력해도 위탁 금지와 용량을 묻고 원문과 품목을 함께 저장한다', async () => {
    always({ ...batteryCaution, candidates: [] })
    const bodies = capturePost()
    const w = await open()
    await weight(w).setValue('215')
    await enterName(w, '배터리')
    await pickChecked(w)
    await shown(w, '위탁에는 넣을 수 없어요')
    await shown(w, '배터리 정보 입력')
    expect(nameField(w).element.value).toBe('배터리')
    expect(weight(w).element.value).toBe('215')
    await press(w, '추가')
    expect(bodies).toHaveLength(0)
    await press(w, '기내로 변경')
    expect(dialog(w).text()).toContain('배터리 정보')
    await radio(w, 'Wh').setValue(true)
    await field(w, '정격 용량').setValue('50')
    await dialog(w).trigger('submit')
    await vi.waitFor(() => expect(bodies).toHaveLength(1))
    expect(bodies[0]).toMatchObject({
      name: '배터리',
      catalogItemId: 2301,
      location: 'CABIN',
      conditions: { batteryWh: 50 },
      weightG: 215,
    })
  })

  it('주의 품목도 위치를 고르기 전에 용량이 넘으면 용량 규정을 알린다', async () => {
    always(batteryCaution)
    const w = await open()
    await enterName(w, '배터리')
    await shown(w, '배터리 정보 입력')
    await press(w, '배터리 정보 입력')
    await radio(w, 'Wh').setValue(true)
    await field(w, '정격 용량').setValue('200')
    await dialog(w).trigger('submit')
    await shown(w, '160Wh 이하')
    expect(w.text()).not.toContain('비행기에 실을 수 없어요')
  })

  it('NT27 주의 품목의 수량을 바꾸고 재검사가 실패해도 위치를 고르라는 안내를 남긴다', async () => {
    always(batteryCaution)
    const w = await open()
    await enterName(w, '배터리')
    await shown(w, '어디에 넣을지 골라 주세요')
    server.use(http.post('*/api/trips/:tripId/item-validations', () => HttpResponse.error()))
    await setStepper(w, 2)
    await shown(w, '반입 조건을 확인하지 못했어요')
    expect(w.text()).toContain('어디에 넣을지 골라 주세요')
  })

  it('주의 품목의 수량을 줄이고 재검사가 실패해도 옛 수량으로 차단하지 않는다', async () => {
    const w = await open()
    await radio(w, '기내').setValue(true)
    await setStepper(w, 2)
    await enterName(w, '배터리')
    await shown(w, '총 3개')
    server.use(http.post('*/api/trips/:tripId/item-validations', () => HttpResponse.error()))
    await setStepper(w, 1)
    await shown(w, '반입 조건을 확인하지 못했어요')
    expect(w.text()).not.toContain('수량을 1개 줄여 주세요')
  })

  it('수정 중 분석 실패와 주의를 함께 보이고 이름이 바뀌면 지운다', async () => {
    always({ ...NOTHING, ...batteryCaution, status: 'FAILED' })
    const w = await open('/trips/tokyoTrip_42/my-items/201')
    await enterName(w, '배터리')
    await shown(w, '보조배터리 기준으로')
    server.use(http.post('*/api/trips/:tripId/item-analyses', () => HttpResponse.error()))
    await press(w, '다시 시도')
    await shown(w, '다시 시도')
    expect(w.text()).toContain('보조배터리 기준으로')
    await nameField(w).setValue('기념품')
    expect(w.text()).not.toContain('보조배터리 기준으로')
    expect(w.text()).not.toContain('배터리 정보 입력')
  })

  it('주의 품목을 해제하면 앞 판정과 품목 번호가 남지 않는다', async () => {
    const bodies = capturePost()
    const w = await open()
    await enterName(w, '배터리')
    await pickChecked(w)
    await shown(w, '위탁에는 넣을 수 없어요')
    await press(w, '다른 물건이에요')
    expect(w.text()).not.toContain('위탁에는 넣을 수 없어요')
    await press(w, '추가')
    expect(bodies[0]).not.toHaveProperty('catalogItemId')
  })

  it('AC-3-01 이름 칸을 떠나면 분석하고, 그동안 추가는 기다리고 다른 칸은 고칠 수 있다', async () => {
    const { names, answers } = hold()
    const w = await open()
    await enterName(w, '배터리')
    expect(w.text()).toContain('반입 조건 확인 중…')
    expect(weight(w).attributes('placeholder')).toBe('확인 중…')
    expect(disabled(w, '추가')).toBeDefined()
    await setStepper(w, 2)
    await vi.waitFor(() => expect(answers).toHaveLength(1))
    answers[0]!()
    await vi.waitFor(() => expect(weight(w).element.value).toBe('180'))
    expect(w.text()).toContain('예상')
    expect(w.text()).toContain('합계 360 g')
    expect(disabled(w, '추가')).toBeUndefined()
    expect(names).toEqual(['배터리'])
  })

  it('Enter로 마쳐도 분석하고 이어서 칸을 떠나도 한 번만 보낸다. 한글을 조합하는 Enter는 세지 않는다', async () => {
    const { names, answers } = hold()
    const w = await open()
    await nameField(w).setValue('배터리')
    await nameField(w).trigger('keydown', { key: 'Enter', isComposing: true })
    expect(w.text()).not.toContain('반입 조건 확인 중…')
    await nameField(w).trigger('keydown', { key: 'Enter' })
    await nameField(w).trigger('blur')
    await vi.waitFor(() => expect(answers).toHaveLength(1))
    expect(names).toEqual(['배터리'])
  })

  it('EX-3-01 이름이 비었으면 분석하지 않고 추가할 수 없다', async () => {
    const { names } = hold()
    const w = await open()
    await enterName(w, '   ')
    expect(names).toEqual([])
    expect(disabled(w, '추가')).toBeDefined()
  })

  it('AC-3-07 분석 중에 넣은 무게는 결과로 덮지 않는다', async () => {
    const { answers } = hold()
    const w = await open()
    await enterName(w, '배터리')
    await vi.waitFor(() => expect(answers).toHaveLength(1))
    await weight(w).setValue('300')
    answers[0]!()
    await vi.waitFor(() => expect(w.text()).not.toContain('반입 조건 확인 중…'))
    await flushPromises()
    expect(weight(w).element.value).toBe('300')
  })

  it('AC-3-05 분석을 취소하고 바로 추가하면 늦은 결과를 쓰지 않는다', async () => {
    const { answers } = hold()
    const bodies = capturePost()
    const w = await open()
    await enterName(w, '배터리')
    await vi.waitFor(() => expect(answers).toHaveLength(1))
    await press(w, '분석 취소')
    expect(disabled(w, '추가')).toBeUndefined()
    answers[0]!()
    await new Promise((r) => setTimeout(r, 30))
    expect(weight(w).element.value).toBe('')
    await press(w, '추가')
    expect(bodies).toEqual([{ category: 'PERSONAL', name: '배터리', quantity: 1 }])
  })

  it('AC-3-14 이름을 고치면 앞 이름의 늦은 결과를 쓰지 않는다', async () => {
    const { answers } = hold()
    const w = await open()
    await enterName(w, '배터리')
    await vi.waitFor(() => expect(answers).toHaveLength(1))
    await enterName(w, '드론')
    await vi.waitFor(() => expect(answers).toHaveLength(2))
    answers[1]!()
    await shown(w, '비슷한 품목을 찾지 못했어요.')
    answers[0]!()
    await new Promise((r) => setTimeout(r, 30))
    expect(weight(w).element.value).toBe('')
    expect(w.text()).toContain('무게 미입력 1건')
  })

  it('사전에 있고 남은 조건이 없으면 확인 완료로 보인다', async () => {
    always({})
    const w = await open()
    await enterName(w, '카메라')
    await shown(w, '반입 조건 확인 완료')
    expect(w.text()).not.toContain('확인 필요')
  })

  it('사전에 있어도 조건부 허용이 남으면 확인 완료로 보이지 않는다', async () => {
    const names = always({})
    const w = await open()
    await enterName(w, '보조배터리')
    await vi.waitFor(() => expect(names).toHaveLength(1))
    await vi.waitFor(() => expect(weight(w).element.value).toBe('200'))
    await vi.waitFor(() => expect(w.text()).not.toContain('반입 조건 확인 중…'))
    await flushPromises()
    expect(w.text()).not.toContain('반입 조건 확인 완료')
    expect(w.text()).not.toContain('확인 필요')
  })

  it('AI 무게를 그대로 추가하면 예상 무게로, 고치면 직접 넣은 무게로 보낸다', async () => {
    always({})
    const bodies = capturePost()
    const w = await open()
    await enterName(w, '배터리')
    await vi.waitFor(() => expect(weight(w).element.value).toBe('180'))
    await press(w, '추가')
    expect(bodies[0]).toMatchObject({ name: '배터리', weightG: 180, weightEstimated: true })
    w.unmount()
    const again = await open()
    await enterName(again, '배터리')
    await vi.waitFor(() => expect(weight(again).element.value).toBe('180'))
    await weight(again).setValue('215')
    await press(again, '추가')
    expect(bodies[1]).toMatchObject({ weightG: 215 })
    expect(bodies[1]).not.toHaveProperty('weightEstimated')
  })

  it('NT105 받은 후보는 다시 찾지 않고 열고, 고르면 그 품목으로 저장한다', async () => {
    const names = always(batteryCaution)
    const bodies = capturePost()
    const w = await open()
    await enterName(w, '배터리')
    await shown(w, '다른 물건이에요')
    await press(w, '다른 물건이에요')
    await vi.waitFor(() => expect(button(w, '비슷한 품목 찾기')).toBeDefined())
    expect(dialog(w).exists()).toBe(false)
    await press(w, '비슷한 품목 찾기')
    expect(dialog(w).get('h2').text()).toBe('어떤 배터리인가요?')
    expect(names).toHaveLength(1)
    await press(w, '이 품목으로 확인')
    await shown(w, '보조배터리로 확인했어요')
    await vi.waitFor(() => expect(weight(w).element.value).toBe('200'))
    await press(w, '추가')
    expect(bodies[0]).toMatchObject({ name: '배터리', catalogItemId: 2301 })
    expect(bodies[0]).not.toHaveProperty('weightG')
  })

  it('고른 품목을 넣을 수 없는 위치면 추가할 때 반입 시트로 먼저 묻는다', async () => {
    always({})
    const bodies = capturePost()
    const w = await open()
    await enterName(w, '배터리')
    await vi.waitFor(() => expect(button(w, '비슷한 품목 찾기')).toBeDefined())
    await press(w, '비슷한 품목 찾기')
    await press(w, '이 품목으로 확인')
    await vi.waitFor(() => expect(weight(w).element.value).toBe('200'))
    await shown(w, '위탁 (넣을 수 없음)')
    const checked = w.findAll('label').find((l) => l.text().startsWith('위탁'))!
    await checked.get('input').setValue(true)
    await shown(w, '위탁에는 넣을 수 없어요')
    await press(w, '추가')
    expect(bodies).toEqual([])
    expect(dialog(w).text()).toContain('보조배터리는 위탁할 수 없어요')
    await press(w, '기내로 변경')
    // 기내에서는 용량을 알아야 판정한다(S25). 모르면 그대로 저장한다.
    expect(dialog(w).text()).toContain('배터리 정보')
    await press(w, '잘 모르겠어요')
    await vi.waitFor(() => expect(bodies).toHaveLength(1))
    expect(bodies).toEqual([expect.objectContaining({ name: '배터리', location: 'CABIN' })])
  })

  it('후보를 고르고 바로 추가해도 앞 이름의 AI 무게를 보내지 않는다', async () => {
    always({})
    const bodies = capturePost()
    const w = await open()
    await enterName(w, '배터리')
    await vi.waitFor(() => expect(weight(w).element.value).toBe('180'))
    await vi.waitFor(() => expect(button(w, '비슷한 품목 찾기')).toBeDefined())
    await press(w, '비슷한 품목 찾기')
    await press(w, '이 품목으로 확인')
    expect(weight(w).element.value).toBe('200')
    await press(w, '추가')
    expect(bodies).toEqual([
      { category: 'PERSONAL', name: '배터리', quantity: 1, catalogItemId: 2301 },
    ])
  })

  it('사전 무게를 미리보기보다 먼저 받아도 AI 무게로 보내지 않는다', async () => {
    server.use(
      http.get('*/api/trips/:tripId/me/carriage-preview', () =>
        HttpResponse.json({ code: 'INTERNAL_ERROR', message: '오류' }, { status: 500 }),
      ),
    )
    const names = always({})
    const bodies = capturePost()
    const w = await open()
    await enterName(w, '카메라')
    await vi.waitFor(() => expect(names).toHaveLength(1))
    await vi.waitFor(() => expect(disabled(w, '추가')).toBeUndefined())
    await press(w, '추가')
    expect(bodies).toEqual([{ category: 'PERSONAL', name: '카메라', quantity: 1 }])
  })

  it('이름 칸에 있다가 찾기를 눌러도 칸을 떠나며 사라지지 않고, 분석한 뒤 후보를 연다', async () => {
    const names = always({})
    const w = await open()
    await nameField(w).setValue('배터리')
    nameField(w).element.focus()
    await vi.waitFor(() => expect(button(w, '비슷한 품목 찾기')).toBeDefined())
    // 누르기 시작할 때 포커스를 옮기지 않아야 이름 칸의 blur가 이 버튼을 먼저 지우지 않는다.
    const moved = button(w, '비슷한 품목 찾기')!.element.dispatchEvent(
      new MouseEvent('mousedown', { bubbles: true, cancelable: true }),
    )
    expect(moved).toBe(false)
    await press(w, '비슷한 품목 찾기')
    await vi.waitFor(() => expect(dialog(w).exists()).toBe(true))
    expect(names).toHaveLength(1)
  })

  it('모든 위치에 넣을 수 없는 품목은 확인 완료로 보이지 않는다', async () => {
    const all = mockCarriagePreview('보조배터리').carriage!.CHECKED
    server.use(
      http.get('*/api/trips/:tripId/me/carriage-preview', () =>
        HttpResponse.json({
          ...mockCarriagePreview('카메라'),
          carriage: { CABIN: all, CHECKED: all, ON_BODY: all },
        } satisfies Schemas['CarriagePreviewResponse']),
      ),
    )
    always({})
    const w = await open()
    await enterName(w, '카메라')
    await vi.waitFor(() => expect(weight(w).element.value).toBe('500'))
    await vi.waitFor(() => expect(disabled(w, '추가')).toBeUndefined())
    expect(w.text()).not.toContain('반입 조건 확인 완료')
  })

  it('NT105 이름에 숫자가 있으면 원문을 그대로 보내고 이름 바꾸기를 묻지 않는다', async () => {
    const names = always({})
    const w = await open()
    await enterName(w, '샤오미 배터리 20000mAh')
    await vi.waitFor(() => expect(button(w, '비슷한 품목 찾기')).toBeDefined())
    expect(names).toEqual(['샤오미 배터리 20000mAh'])
    // 이름의 20000이 무게가 되지 않는다.
    expect(weight(w).element.value).toBe('180')
    await press(w, '비슷한 품목 찾기')
    expect(dialog(w).get('h2').text()).toBe('어떤 물건인가요?')
    expect(dialog(w).find('input[type="checkbox"]').exists()).toBe(false)
    await press(w, '이 품목으로 확인')
    await shown(w, '보조배터리로 확인했어요')
    expect(nameField(w).element.value).toBe('샤오미 배터리 20000mAh')
  })

  it('NT106 EX-3-03 실패하면 칸에 표시하고 다시 시도하거나 미확인으로 저장할 수 있다', async () => {
    const names = always({ ...NOTHING, status: 'FAILED' })
    const bodies = capturePost()
    const w = await open()
    await enterName(w, '배터리')
    await shown(w, '분석하지 못했어요')
    expect(nameField(w).attributes('aria-invalid')).toBe('true')
    await weight(w).setValue('300')
    await press(w, '다시 시도')
    await vi.waitFor(() => expect(names).toHaveLength(2))
    await shown(w, '분석하지 못했어요')
    await press(w, '미확인으로 저장')
    expect(bodies).toEqual([{ category: 'PERSONAL', name: '배터리', quantity: 1, weightG: 300 }])
  })

  it('사전에 있는 이름은 분석이 실패해도 미확인으로 보이지 않는다', async () => {
    const names = always({ ...NOTHING, status: 'FAILED' })
    const w = await open()
    await enterName(w, '카메라')
    await vi.waitFor(() => expect(names).toHaveLength(1))
    await shown(w, '반입 조건 확인 완료')
    expect(w.text()).not.toContain('분석하지 못했어요')
    expect(disabled(w, '추가')).toBeUndefined()
  })

  it('분석을 시작해도 보이던 확인 필요를 치우지 않아 아래 칸이 밀리지 않는다', async () => {
    hold()
    const w = await open()
    await nameField(w).setValue('배터리')
    await vi.waitFor(() => expect(button(w, '비슷한 품목 찾기')).toBeDefined())
    await nameField(w).trigger('blur')
    expect(w.text()).toContain('반입 조건 확인 중…')
    expect(w.text()).toContain('이름만으로는 반입 규칙을 확인할 수 없어요.')
  })

  it('다시 시도해서 되면 결과를 채운다', async () => {
    always({ ...NOTHING, status: 'FAILED' })
    const w = await open()
    await enterName(w, '배터리')
    await shown(w, '분석하지 못했어요')
    always({})
    await press(w, '다시 시도')
    await vi.waitFor(() => expect(weight(w).element.value).toBe('180'))
    expect(nameField(w).attributes('aria-invalid')).toBeUndefined()
  })

  it('하루 횟수를 다 썼으면 시트로 알리고 [직접 입력하기]는 무게 칸으로 간다. 다음 이름에서는 다시 띄우지 않는다', async () => {
    const names = always({ ...NOTHING, status: 'LIMITED' })
    const w = await open()
    await enterName(w, '배터리')
    await vi.waitFor(() => expect(dialog(w).exists()).toBe(true))
    expect(dialog(w).text()).toContain('오늘 분석 30회를 모두 사용했어요')
    expect(dialog(w).text()).toContain('한국 시간 자정부터 다시 쓸 수 있어요.')
    expect(w.get('main').attributes('inert')).toBeDefined()
    await press(w, '직접 입력하기')
    expect(dialog(w).exists()).toBe(false)
    expect(document.activeElement).toBe(weight(w).element)
    expect(disabled(w, '미확인으로 저장')).toBeUndefined()
    await enterName(w, '드론')
    await vi.waitFor(() => expect(names).toHaveLength(2))
    await shown(w, '분석하지 못했어요')
    expect(dialog(w).exists()).toBe(false)
    await press(w, '다시 시도')
    await vi.waitFor(() => expect(dialog(w).exists()).toBe(true))
  })

  it('하루 한도에서 직접 입력한 무게로 재분석 없이 등록한다', async () => {
    const names = always({ ...NOTHING, status: 'LIMITED' })
    const bodies = capturePost()
    const w = await open()
    await enterName(w, '배터리')
    await shown(w, '오늘 분석 30회를 모두 사용했어요')
    await press(w, '직접 입력하기')
    await weight(w).setValue('235')
    await press(w, '미확인으로 저장')
    expect(names).toEqual(['배터리'])
    expect(bodies).toEqual([{ category: 'PERSONAL', name: '배터리', quantity: 1, weightG: 235 }])
  })

  it('꺼져 있으면 찾기 없이 확인 필요만 두고 저장할 수 있다', async () => {
    const names = always({ ...NOTHING, status: 'OFF' })
    const bodies = capturePost()
    const w = await open()
    await enterName(w, '배터리')
    await vi.waitFor(() => expect(names).toHaveLength(1))
    await shown(w, '이름만으로는 반입 규칙을 확인할 수 없어요.')
    expect(button(w, '비슷한 품목 찾기')).toBeUndefined()
    await weight(w).setValue('235')
    await press(w, '추가')
    expect(bodies).toEqual([{ category: 'PERSONAL', name: '배터리', quantity: 1, weightG: 235 }])
  })

  it('EX-3-05 무게를 추정하지 못하면 무게 미입력을 알리고 직접 넣으면 사라진다', async () => {
    always({ ...NOTHING, status: 'NONE' })
    const w = await open()
    await enterName(w, '드론')
    await shown(w, '무게 미입력 1건')
    await shown(w, '비슷한 품목을 찾지 못했어요.')
    await weight(w).setValue('900')
    expect(w.text()).not.toContain('무게 미입력 1건')
    await press(w, '그대로 두기')
    expect(w.text()).toContain('이름만으로는 반입 규칙을 확인할 수 없어요.')
  })

  it('AC-3-09 넣을 수 없는 위치를 나눠 보인다', async () => {
    const w = await open()
    await enterName(w, '보조배터리')
    await vi.waitFor(() =>
      expect(w.findAll('label').map((l) => l.text())).toContain('위탁 (넣을 수 없음)'),
    )
    expect(w.findAll('label').map((l) => l.text())).toContain('기내')
  })

  it('항공편이 없는 방도 무게를 채우고 반입 문구는 보이지 않는다', async () => {
    server.use(
      http.get('*/api/trips/:tripId/me/carriage-preview', ({ request }) =>
        HttpResponse.json({
          ...mockCarriagePreview(new URL(request.url).searchParams.get('name')!),
          carriage: null,
        }),
      ),
    )
    always({ availability: null })
    const w = await open()
    await enterName(w, '배터리')
    await vi.waitFor(() => expect(weight(w).element.value).toBe('180'))
    expect(w.text()).not.toContain('확인 필요')
    expect(w.text()).not.toContain('반입 조건 확인 완료')
  })
})

describe('짐 추가 · 자동 분석의 전송 안내', () => {
  const TITLE = '물품명을 자동으로 분석할까요?'
  const noticeShown = (w: VueWrapper) =>
    vi.waitFor(() => expect(dialog(w).find('h2').text()).toBe(TITLE))

  it('고르지 않은 계정이면 사전에 없을 때 안내하고, 허용하면 저장한 뒤 다시 분석한다', async () => {
    const choices = preferences(null)
    const names = always({})
    const w = await open()
    await enterName(w, '배터리')
    await noticeShown(w)
    expect(
      dialog(w)
        .findAll('dl > div')
        .map((r) => r.text()),
    ).toEqual(['보내는 정보입력한 물품명', '받는 곳OpenAI'])
    expect(names).toEqual([])
    await press(w, '허용하기')
    await vi.waitFor(() => expect(weight(w).element.value).toBe('180'))
    expect(names).toEqual(['배터리'])
    expect(choices).toEqual([{ channel: 'TEXT', enabled: true, noticeVersion: 4 }])
    expect(dialog(w).exists()).toBe(false)
  })

  it('허용하지 않으면 거절을 저장하고 자동 분석 꺼짐을 보이며 직접 등록할 수 있다', async () => {
    const choices = preferences(null)
    always({})
    const bodies = capturePost()
    const w = await open()
    await enterName(w, '배터리')
    await noticeShown(w)
    await press(w, '허용 안 함')
    await shown(w, '자동 분석 꺼짐')
    expect(choices).toEqual([{ channel: 'TEXT', enabled: false, noticeVersion: 4 }])
    await weight(w).setValue('300')
    await press(w, '직접 등록하기')
    expect(bodies[0]).toMatchObject({ name: '배터리', weightG: 300 })
  })

  it('이미 거절한 계정에는 저절로 안내하지 않고, 찾기를 직접 누르면 다시 안내한다', async () => {
    const choices = preferences(false)
    always({})
    const w = await open()
    await enterName(w, '배터리')
    await shown(w, '자동 분석 꺼짐')
    await vi.waitFor(() => expect(button(w, '비슷한 품목 찾기')).toBeDefined())
    expect(dialog(w).exists()).toBe(false)
    button(w, '비슷한 품목 찾기')!.element.focus()
    await press(w, '비슷한 품목 찾기')
    await noticeShown(w)
    await press(w, '허용 안 함')
    expect(dialog(w).exists()).toBe(false)
    expect(choices).toEqual([])
    // [설정]이 앞에 있어도 누른 버튼으로 돌아온다.
    await vi.waitFor(() =>
      expect(document.activeElement).toBe(button(w, '비슷한 품목 찾기')!.element),
    )
  })

  it('찾기를 눌러 연 안내에서 허용하면 분석한 뒤 후보를 바로 연다', async () => {
    preferences(false)
    always({})
    const w = await open()
    await enterName(w, '배터리')
    await vi.waitFor(() => expect(button(w, '비슷한 품목 찾기')).toBeDefined())
    await press(w, '비슷한 품목 찾기')
    await noticeShown(w)
    await press(w, '허용하기')
    await vi.waitFor(() => expect(dialog(w).find('h2').text()).toBe('어떤 배터리인가요?'))
  })

  it('자동 분석 꺼짐 옆 설정을 누르면 적던 짐을 두고 안내를 다시 열고, 허용하면 분석한다', async () => {
    const choices = preferences(false)
    const names = always({})
    const w = await open()
    await weight(w).setValue('300')
    await enterName(w, '배터리')
    await shown(w, '자동 분석 꺼짐')
    await press(w, '설정')
    await noticeShown(w)
    expect(names).toEqual([])
    await press(w, '허용하기')
    await vi.waitFor(() => expect(names).toEqual(['배터리']))
    await vi.waitFor(() => expect(w.text()).not.toContain('자동 분석 꺼짐'))
    await flushPromises()
    expect(choices).toEqual([{ channel: 'TEXT', enabled: true, noticeVersion: 4 }])
    // 설정을 바꾸러 연 안내라서 후보는 찾기를 누를 때 연다.
    expect(dialog(w).exists()).toBe(false)
    expect(button(w, '설정')).toBeUndefined()
    expect(nameField(w).element.value).toBe('배터리')
    expect(weight(w).element.value).toBe('300')
  })

  it.each(['허용 안 함', 'Esc'])(
    '설정으로 연 안내를 %s으로 닫으면 꺼짐과 설정이 남고 포커스가 설정으로 돌아온다',
    async (way) => {
      const choices = preferences(false)
      const names = always({})
      const w = await open()
      await enterName(w, '배터리')
      await shown(w, '자동 분석 꺼짐')
      button(w, '설정')!.element.focus()
      await press(w, '설정')
      await noticeShown(w)
      if (way === 'Esc') await dialog(w).trigger('keydown', { key: 'Escape' })
      else await press(w, way)
      await vi.waitFor(() => expect(dialog(w).exists()).toBe(false))
      await vi.waitFor(() => expect(document.activeElement).toBe(button(w, '설정')!.element))
      expect(w.text()).toContain('자동 분석 꺼짐')
      expect(choices).toEqual([])
      expect(names).toEqual([])
    },
  )

  it('서버가 전송을 꺼 두었으면 거절한 계정에도 설정을 두지 않는다', async () => {
    preferences(false, { on: false })
    const w = await open()
    await enterName(w, '배터리')
    await shown(w, '확인 필요')
    await flushPromises()
    expect(button(w, '설정')).toBeUndefined()
  })

  it('선택을 불러오지 못하면 이름을 보내지 않고 실패로 알린다. 다시 시도하면 안내한다', async () => {
    const names = always({})
    server.use(
      http.get('*/api/me/ai-preferences', () =>
        HttpResponse.json({ code: 'INTERNAL_ERROR', message: '오류' }, { status: 500 }),
      ),
    )
    const w = await open()
    await enterName(w, '배터리')
    await shown(w, '분석하지 못했어요')
    expect(disabled(w, '미확인으로 저장')).toBeUndefined()
    preferences(null)
    await press(w, '다시 시도')
    await noticeShown(w)
    expect(names).toEqual([])
  })

  it('저절로 뜬 안내를 닫으면 쓰던 칸으로 포커스를 돌려준다', async () => {
    preferences(null)
    const w = await open()
    await enterName(w, '배터리')
    weight(w).element.focus()
    await noticeShown(w)
    await dialog(w).trigger('keydown', { key: 'Escape' })
    await flushPromises()
    expect(document.activeElement).toBe(weight(w).element)
  })

  it('사전에 있는 이름은 고르지 않은 계정에도 묻지 않고 확인 완료를 보인다', async () => {
    preferences(null)
    const names = always({})
    const w = await open()
    await enterName(w, '카메라')
    await shown(w, '반입 조건 확인 완료')
    expect(dialog(w).exists()).toBe(false)
    expect(names).toEqual([])
    expect(disabled(w, '추가')).toBeUndefined()
  })

  it('고르지 않고 닫으면 저장하지 않고, 다음 이름에서 저절로 다시 묻지 않는다', async () => {
    const choices = preferences(null)
    const names = always({})
    const w = await open()
    await enterName(w, '배터리')
    await noticeShown(w)
    await dialog(w).trigger('keydown', { key: 'Escape' })
    expect(dialog(w).exists()).toBe(false)
    await enterName(w, '드론')
    await vi.waitFor(() => expect(button(w, '비슷한 품목 찾기')).toBeDefined())
    await new Promise((r) => setTimeout(r, 30))
    expect(dialog(w).exists()).toBe(false)
    expect(choices).toEqual([])
    expect(names).toEqual([])
    expect(disabled(w, '추가')).toBeUndefined()
  })

  it('허용을 저장하지 못하면 안내를 남기고 다시 분석하지 않는다', async () => {
    preferences(null)
    const names = always({})
    server.use(http.patch('*/api/me/ai-preferences', () => HttpResponse.error()))
    const w = await open()
    await enterName(w, '배터리')
    await noticeShown(w)
    await press(w, '허용하기')
    await shown(w, '잠시 후 다시 시도해 주세요.')
    expect(dialog(w).find('h2').text()).toBe(TITLE)
    expect(names).toEqual([])
  })

  it.each([null, true])(
    '서버가 꺼 두었으면(선택 %s) 안내도 분석도 하지 않고 찾기를 숨긴다',
    async (textEnabled) => {
      const choices = preferences(textEnabled, { on: false })
      const names = always({})
      const w = await open()
      await enterName(w, '배터리')
      await shown(w, '이름만으로는 반입 규칙을 확인할 수 없어요.')
      await vi.waitFor(() => expect(button(w, '비슷한 품목 찾기')).toBeUndefined())
      expect(dialog(w).exists()).toBe(false)
      expect(disabled(w, '추가')).toBeUndefined()
      expect(choices).toEqual([])
      expect(names).toEqual([])
    },
  )

  it('안내를 보는 사이 서버가 꺼져 허용이 거절되면 안내를 닫고 찾기를 숨긴다', async () => {
    const ai = { on: true }
    preferences(null, ai)
    const names = always({})
    const w = await open()
    await enterName(w, '배터리')
    await noticeShown(w)
    ai.on = false
    server.use(
      http.patch('*/api/me/ai-preferences', () =>
        HttpResponse.json(
          { code: 'INVALID_INPUT', message: '입력을 확인해 주세요.' },
          { status: 400 },
        ),
      ),
    )
    await press(w, '허용하기')
    await vi.waitFor(() => expect(dialog(w).exists()).toBe(false))
    expect(button(w, '비슷한 품목 찾기')).toBeUndefined()
    expect(names).toEqual([])
  })

  it('선택을 불러오는 사이 이름을 고치면 안내하지 않는다', async () => {
    let answer: (() => void) | undefined
    server.use(
      http.get('*/api/me/ai-preferences', async () => {
        await new Promise<void>((r) => (answer = r))
        return HttpResponse.json({
          textEnabled: null,
          photoAcknowledged: null,
          noticeVersion: { text: 4, photo: 1 },
          available: { text: true, photo: true },
        } satisfies Schemas['AiPreferencesResponse'])
      }),
    )
    always({})
    const w = await open()
    await enterName(w, '배터리')
    await vi.waitFor(() => expect(answer).toBeDefined())
    await nameField(w).setValue('배터리팩')
    answer!()
    await new Promise((r) => setTimeout(r, 30))
    expect(dialog(w).exists()).toBe(false)
  })

  it('선택을 불러오는 사이 이름을 고쳐 다시 분석해도 고친 이름에 안내한다', async () => {
    let answer: (() => void) | undefined
    server.use(
      http.get('*/api/me/ai-preferences', async () => {
        await new Promise<void>((r) => (answer = r))
        return HttpResponse.json({
          textEnabled: null,
          photoAcknowledged: null,
          noticeVersion: { text: 4, photo: 1 },
          available: { text: true, photo: true },
        } satisfies Schemas['AiPreferencesResponse'])
      }),
    )
    const w = await open()
    await enterName(w, '배터리')
    await vi.waitFor(() => expect(answer).toBeDefined())
    await enterName(w, '배터리팩')
    await new Promise((r) => setTimeout(r, 30))
    answer!()
    await noticeShown(w)
  })
})

describe('짐 추가 · 자동 분석의 여행방 오류', () => {
  function analysisFails(status: number, code: Schemas['ErrorCode'], message: string) {
    server.use(
      http.post('*/api/trips/:tripId/item-analyses', () =>
        HttpResponse.json({ code, message }, { status }),
      ),
    )
  }

  it('로그인이 끊겼으면 이 화면으로 돌아오게 로그인으로 보낸다', async () => {
    analysisFails(401, 'UNAUTHENTICATED', '로그인이 필요해요.')
    const w = await open()
    await enterName(w, '배터리')
    await vi.waitFor(() =>
      expect(goToLogin).toHaveBeenCalledWith('/trips/tokyoTrip_42/my-items/new'),
    )
  })

  it('NT08 멤버가 아닌 여행방이면 토스트를 띄우고 내 여행으로 보낸다', async () => {
    analysisFails(404, 'TRIP_NOT_FOUND', '여행방을 찾을 수 없어요.')
    const w = await open()
    await enterName(w, '배터리')
    await vi.waitFor(() => expect(w.vm.$route.name).toBe('trips'))
    expect(w.text()).toContain('여행방을 찾을 수 없어요.')
  })
})

describe('짐 수정 · 이름 자동 분석', () => {
  const PATH = '/trips/tokyoTrip_42/my-items/201'

  it('저장된 이름 그대로 칸을 떠나면 분석하지 않고, 고치면 그 짐을 빼고 분석한다', async () => {
    const sent: Schemas['ItemAnalysisRow'][] = []
    server.use(
      http.post('*/api/trips/:tripId/item-analyses', async ({ request }) => {
        const { rows } = (await request.json()) as Schemas['ItemAnalysesRequest']
        sent.push(rows[0]!)
        return HttpResponse.json({ rows: [mockItemAnalysis(rows[0]!.name)] })
      }),
    )
    const w = await open(PATH)
    await nameField(w).trigger('blur')
    await flushPromises()
    expect(sent).toEqual([])
    await enterName(w, '배터리')
    await vi.waitFor(() => expect(weight(w).element.value).toBe('180'))
    expect(sent).toMatchObject([{ name: '배터리', excludeItemId: 201 }])
  })

  it('AC-3-14 짐 수정에서 이름을 다시 고치면 앞 이름의 늦은 결과 없이 새 이름만 저장한다', async () => {
    const { names, answers } = hold()
    const bodies = capturePatch()
    const w = await open(PATH)
    await enterName(w, '배터리')
    await vi.waitFor(() => expect(answers).toHaveLength(1))
    await enterName(w, '드론')
    await vi.waitFor(() => expect(answers).toHaveLength(2))
    answers[1]!(NOTHING)
    await shown(w, '비슷한 품목을 찾지 못했어요.')
    answers[0]!()
    await new Promise((r) => setTimeout(r, 30))
    expect(names).toEqual(['배터리', '드론'])
    expect(weight(w).element.value).toBe('')
    expect(w.text()).toContain('비슷한 품목을 찾지 못했어요.')
    await press(w, '저장')
    expect(bodies).toEqual([{ version: 0, name: '드론' }])
  })

  it('거절한 계정이 짐 수정에서 이름을 고치면 보내지도 묻지도 않고 새 이름을 저장한다', async () => {
    preferences(false)
    const names = always({})
    const bodies = capturePatch()
    const w = await open(PATH)
    await enterName(w, '배터리')
    await shown(w, '자동 분석 꺼짐')
    expect(dialog(w).exists()).toBe(false)
    await press(w, '저장')
    expect(bodies).toEqual([{ version: 0, name: '배터리' }])
    expect(names).toEqual([])
  })

  it('고친 이름의 AI 무게를 예상 무게로 저장한다', async () => {
    always({})
    const bodies = capturePatch()
    const w = await open(PATH)
    await enterName(w, '배터리')
    await vi.waitFor(() => expect(weight(w).element.value).toBe('180'))
    await press(w, '저장')
    expect(bodies).toEqual([{ version: 0, name: '배터리', weightG: 180, weightEstimated: true }])
  })

  it('AI 무게가 저장돼 있던 예상 무게와 같아도 이름을 바꿨으면 함께 보낸다', async () => {
    const response = mockMyItems()
    Object.assign(response.items[5]!.item, { weightG: 180, weightEstimated: true })
    always({})
    const bodies: Schemas['UpdateItemRequest'][] = []
    server.use(
      http.get('*/api/trips/:tripId/me/items', () => HttpResponse.json(response)),
      http.patch('*/api/trips/:tripId/items/:itemId', async ({ request }) => {
        bodies.push((await request.json()) as Schemas['UpdateItemRequest'])
        return HttpResponse.json(response.items[5]!.item)
      }),
    )
    const w = await open(PATH)
    await enterName(w, '배터리')
    await vi.waitFor(() => expect(weight(w).element.value).toBe('180'))
    await press(w, '저장')
    expect(bodies).toEqual([{ version: 0, name: '배터리', weightG: 180, weightEstimated: true }])
  })

  it('[바꾸기]로 다시 찾아 후보가 없으면 알리고, 그대로 두면 고른 품목을 남긴다', async () => {
    const response = mockMyItems()
    Object.assign(response.items[5]!.item, {
      name: '배터리',
      catalogItem: { catalogItemId: 2301, name: '보조배터리' },
    })
    server.use(http.get('*/api/trips/:tripId/me/items', () => HttpResponse.json(response)))
    always({ ...NOTHING, status: 'NONE' })
    const w = await open(PATH)
    await shown(w, '보조배터리로 확인했어요')
    await press(w, '바꾸기')
    await shown(w, '비슷한 품목을 찾지 못했어요.')
    await press(w, '그대로 두기')
    expect(w.text()).toContain('보조배터리로 확인했어요')
  })

  it('짐 수정에서도 자동 분석 꺼짐 옆 설정으로 안내를 다시 열어 허용하면 분석한다', async () => {
    const choices = preferences(false)
    const names = always({})
    const w = await open(PATH)
    await enterName(w, '배터리')
    await shown(w, '자동 분석 꺼짐')
    await press(w, '설정')
    await vi.waitFor(() => expect(dialog(w).exists()).toBe(true))
    await press(w, '허용하기')
    await vi.waitFor(() => expect(names).toEqual(['배터리']))
    expect(choices).toEqual([{ channel: 'TEXT', enabled: true, noticeVersion: 4 }])
  })

  it('무게 없이 저장한 짐의 이름을 고치면 AI 무게를 채운다', async () => {
    const response = mockMyItems()
    Object.assign(response.items[5]!.item, { weightG: null, weightEstimated: false })
    server.use(http.get('*/api/trips/:tripId/me/items', () => HttpResponse.json(response)))
    always({})
    const w = await open(PATH)
    await enterName(w, '배터리')
    await vi.waitFor(() => expect(weight(w).element.value).toBe('180'))
  })

  /** 고른 품목(보조배터리)으로 저장한 짐을 연다. */
  async function openPicked() {
    const response = mockMyItems()
    Object.assign(response.items[5]!.item, {
      name: '배터리',
      catalogItem: { catalogItemId: 2301, name: '보조배터리' },
    })
    server.use(http.get('*/api/trips/:tripId/me/items', () => HttpResponse.json(response)))
    const w = await open(PATH)
    await shown(w, '보조배터리로 확인했어요')
    return w
  }

  it('허용하지 않은 계정이 [바꾸기]를 처음 눌러도 바로 안내한다', async () => {
    preferences(null)
    const w = await openPicked()
    await press(w, '바꾸기')
    await vi.waitFor(() =>
      expect(dialog(w).find('h2').text()).toBe('물품명을 자동으로 분석할까요?'),
    )
  })

  it('[바꾸기]가 실패하면 알리되 고른 품목과 저장 버튼은 그대로 둔다', async () => {
    always({ ...NOTHING, status: 'FAILED' })
    const w = await openPicked()
    await press(w, '바꾸기')
    await shown(w, '분석하지 못했어요')
    expect(w.text()).toContain('보조배터리로 확인했어요')
    expect(button(w, '저장')).toBeDefined()
  })

  it('실패하면 미확인으로 저장한다', async () => {
    always({ ...NOTHING, status: 'FAILED' })
    const w = await open(PATH)
    await enterName(w, '배터리')
    await shown(w, '분석하지 못했어요')
    expect(disabled(w, '미확인으로 저장')).toBeUndefined()
    expect(button(w, '저장')).toBeUndefined()
  })
})

// 공용 짐 화면에는 자동 분석을 두지 않는다(log 12/23 '이름 자동 분석을 부르는 때').
describe('공용 짐 · 이름 자동 분석 없음', () => {
  const sharedName = (w: VueWrapper) => field(w, '무엇을 가져가나요?')

  it.each(['new', '4'])(
    '사전에 없는 이름을 적어도 보내거나 전송을 묻지 않는다(shared-items/%s)',
    async (page) => {
      preferences(null)
      const names = always({})
      const previews: (string | null)[] = []
      server.use(
        http.get('*/api/trips/:tripId/me/carriage-preview', ({ request }) => {
          const name = new URL(request.url).searchParams.get('name')!
          previews.push(name)
          return HttpResponse.json(mockCarriagePreview(name))
        }),
      )
      const w = await open(`/trips/tokyoTrip_42/shared-items/${page}`)
      await sharedName(w).setValue('배터리')
      await sharedName(w).trigger('blur')
      await vi.waitFor(() => expect(previews).toContain('배터리'))
      await flushPromises()
      expect(names).toEqual([])
      expect(dialog(w).exists()).toBe(false)
      expect(button(w, '비슷한 품목 찾기')).toBeUndefined()
    },
  )

  it('NT29 내가 맡은 공용 짐을 고치면 미리보기와 조건 확인에 그 짐을 빼 달라고 보낸다', async () => {
    const home = mockTripHome('tokyoTrip_42')
    const mine = home.sharedItems.find((i) => i.assigneeMemberId === home.me.memberId)!
    mine.name = '보조배터리'
    const previews: (string | null)[] = []
    const validated: Schemas['ItemValidationRow'][] = []
    server.use(
      http.get('*/api/trips/:tripId', () => HttpResponse.json(home)),
      http.get('*/api/trips/:tripId/me/carriage-preview', ({ request }) => {
        const query = new URL(request.url).searchParams
        previews.push(query.get('excludeItemId'))
        return HttpResponse.json(mockCarriagePreview(query.get('name')!, 1, {}))
      }),
      http.post('*/api/trips/:tripId/item-validations', async ({ request }) => {
        const { rows } = (await request.json()) as Schemas['ItemValidationsRequest']
        validated.push(...rows)
        return HttpResponse.json({ rows: rows.map(mockItemValidation) })
      }),
    )
    await open(`/trips/tokyoTrip_42/shared-items/${mine.id}`)
    await vi.waitFor(() => expect(validated).toHaveLength(1))
    expect(previews).toEqual([String(mine.id)])
    expect(validated).toMatchObject([{ name: '보조배터리', excludeItemId: mine.id }])
  })
})

describe('S24 품목 사전 검색', () => {
  const battery = {
    catalogItemId: 2301,
    name: '보조배터리',
    unitWeightG: 200,
    matchedAlias: '배터리팩',
  }
  const query = (w: VueWrapper) => dialog(w).get<HTMLInputElement>('input[type="search"]')

  it('거절 후 별칭으로 고른 품목의 무게와 판정을 반영하고 원래 이름과 ID를 저장한다', async () => {
    preferences(false)
    const names = always({})
    const bodies = capturePost()
    server.use(
      http.get('*/api/catalog/items', ({ request }) => {
        const q = new URL(request.url).searchParams.get('q')
        return HttpResponse.json({
          items:
            q === '배터리팩'
              ? [
                  {
                    catalogItemId: 2302,
                    name: '배터리팩 케이스',
                    unitWeightG: 50,
                    matchedAlias: null,
                  },
                  battery,
                ]
              : [],
        } satisfies Schemas['CatalogSearchResponse'])
      }),
    )
    const w = await open()
    await enterName(w, '내 배터리 10000mAh')
    await shown(w, '품목 선택')
    await press(w, '품목 선택')
    await query(w).setValue(' 배터리팩 ')
    expect(dialog(w).text()).toContain('품목을 찾고 있어요')
    await shown(w, '별칭 · 배터리팩')
    expect(dialog(w).text()).toContain('200 g')
    const radios = dialog(w).findAll<HTMLInputElement>('input[type="radio"]')
    expect(radios.map((r) => r.element.checked)).toEqual([true, false])
    await radios[1]!.setValue()
    expect(radios.map((r) => r.element.checked)).toEqual([false, true])
    expect(dialog(w).find('input[type="checkbox"]').exists()).toBe(false)
    await press(w, '이 품목으로 확인')
    await shown(w, '위탁 (넣을 수 없음)')
    expect(weight(w).element.value).toBe('200')
    button(w, '바꾸기')!.element.focus()
    await press(w, '바꾸기')
    expect(query(w).element.value).toBe('보조배터리')
    await press(w, '취소')
    expect(document.activeElement).toBe(button(w, '바꾸기')!.element)
    await pickChecked(w)
    await press(w, '추가')
    await press(w, '기내로 변경')
    await shown(w, '배터리 정보')
    await press(w, '잘 모르겠어요')
    await vi.waitFor(() => expect(bodies).toHaveLength(1))
    expect(bodies[0]).toMatchObject({ name: '내 배터리 10000mAh', catalogItemId: 2301 })
    expect(names).toEqual([])
  })

  it('잘못된 검색어에는 서버 안내를 그대로 보여 주고 로그인하지 않는다', async () => {
    preferences(false)
    vi.mocked(goToLogin).mockClear()
    server.use(
      http.get('*/api/catalog/items', () =>
        HttpResponse.json(
          { code: 'INVALID_INPUT', message: '검색어를 확인해 주세요.' },
          { status: 400 },
        ),
      ),
    )
    const w = await open()
    await enterName(w, '드론')
    await shown(w, '품목 선택')
    await press(w, '품목 선택')
    await query(w).setValue('드론')
    await shown(w, '검색어를 확인해 주세요.')
    expect(dialog(w).text()).toContain('다시 시도')
    expect(goToLogin).not.toHaveBeenCalled()
  })

  it('검색 도중 인증이 만료되면 현재 경로를 유지해 로그인으로 이동한다', async () => {
    preferences(false)
    vi.mocked(goToLogin).mockClear()
    server.use(
      http.get('*/api/catalog/items', () =>
        HttpResponse.json(
          { code: 'UNAUTHENTICATED', message: '로그인이 필요해요.' },
          { status: 401 },
        ),
      ),
    )
    const path = '/trips/tokyoTrip_42/my-items/new?from=items'
    const w = await open(path)
    await enterName(w, '드론')
    await shown(w, '품목 선택')
    await press(w, '품목 선택')
    await query(w).setValue('드론')
    await vi.waitFor(() => expect(goToLogin).toHaveBeenCalledWith(path))
    expect(goToLogin).toHaveBeenCalledTimes(1)
  })

  it('서버가 AI를 꺼도 빈 결과의 검색어를 고치고 실패한 검색을 재시도한다', async () => {
    preferences(false, { on: false })
    const requests: string[] = []
    server.use(
      http.get('*/api/catalog/items', ({ request }) => {
        requests.push(new URL(request.url).searchParams.get('q')!)
        if (requests.length === 2) return HttpResponse.error()
        if (requests.length === 3)
          return HttpResponse.json(
            { code: 'INTERNAL_ERROR', message: '잠시 후 다시 시도해 주세요.' },
            { status: 500 },
          )
        return HttpResponse.json({
          items: requests.length === 1 ? [] : [{ ...battery, matchedAlias: null }],
        })
      }),
    )
    const w = await open()
    await enterName(w, '드론')
    await shown(w, '품목 선택')
    await press(w, '품목 선택')
    await query(w).setValue('없는 품목')
    await shown(w, '일치하는 품목이 없어요.')
    await press(w, '검색어 수정')
    expect(document.activeElement).toBe(query(w).element)
    expect(query(w).element.value).toBe('없는 품목')
    await query(w).setValue('보조')
    await shown(w, '품목을 불러오지 못했어요.')
    const retry = () =>
      dialog(w)
        .findAll('button')
        .find((b) => b.text() === '다시 시도')!
    retry().element.focus()
    await retry().trigger('click')
    await shown(w, '잠시 후 다시 시도해 주세요.')
    expect(document.activeElement).toBe(query(w).element)
    await retry().trigger('click')
    await shown(w, '보조배터리')
    expect(requests).toEqual(['없는 품목', '보조', '보조', '보조'])
    expect(dialog(w).text()).not.toContain('별칭 ·')
    await press(w, '취소')
    expect(nameField(w).element.value).toBe('드론')
    expect(document.activeElement).toBe(button(w, '품목 선택')!.element)
  })

  it('F-03-02 한도 이후 품목으로 이름을 바꾸고 포커스를 옮겨도 분석은 한 번이다', async () => {
    const names = always({ ...NOTHING, status: 'LIMITED' })
    const bodies = capturePost()
    server.use(http.get('*/api/catalog/items', () => HttpResponse.json({ items: [battery] })))
    const w = await open()
    await enterName(w, '배터리')
    await shown(w, '직접 입력하기')
    await press(w, '직접 입력하기')
    await shown(w, '품목 선택')
    await press(w, '품목 선택')
    await query(w).setValue('배터리')
    await shown(w, '별칭 · 배터리팩')
    await dialog(w).get('input[type="checkbox"]').setValue(true)
    await press(w, '이 품목으로 확인')
    await nameField(w).trigger('blur')
    await shown(w, '위탁 (넣을 수 없음)')
    expect(names).toEqual(['배터리'])
    await pickChecked(w)
    await press(w, '추가')
    await press(w, '기내로 변경')
    await shown(w, '배터리 정보')
    await press(w, '잘 모르겠어요')
    await vi.waitFor(() => expect(bodies).toHaveLength(1))
    expect(bodies[0]).toMatchObject({ name: '보조배터리', catalogItemId: 2301 })
  })
  it('짐 수정에서 새 검색 결과를 선택하고 수동 무게와 품목 ID를 함께 보낸다', async () => {
    preferences(false)
    const bodies: Schemas['UpdateItemRequest'][] = []
    server.use(
      http.get('*/api/catalog/items', () => HttpResponse.json({ items: [battery] })),
      http.patch('*/api/trips/:tripId/items/:itemId', async ({ request }) => {
        bodies.push((await request.json()) as Schemas['UpdateItemRequest'])
        return HttpResponse.json(mockMyItems().items[5]!.item)
      }),
    )
    const w = await open('/trips/tokyoTrip_42/my-items/201')
    await enterName(w, '작은 배터리')
    await shown(w, '품목 선택')
    await weight(w).setValue('222')
    await press(w, '품목 선택')
    await query(w).setValue('배터리팩')
    await shown(w, '별칭 · 배터리팩')
    await press(w, '이 품목으로 확인')
    await press(w, '저장')
    expect(bodies[0]).toMatchObject({
      version: 0,
      name: '작은 배터리',
      catalogItemId: 2301,
      weightG: 222,
    })
  })
})
