import { afterEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import { http, HttpResponse } from 'msw'
import type { components } from '@/api/schema'
import { deferred } from '@/__tests__/deferred'
import App from '@/App.vue'
import { createAppRouter } from '@/router'
import { mockExpenses } from '@/mocks/handlers'
import { server } from '@/mocks/server'
import { goToLogin } from '@/router/goToLogin'

type CreateExpenseRequest = components['schemas']['CreateExpenseRequest']
type ExpenseListResponse = components['schemas']['ExpenseListResponse']
type ErrorResponse = components['schemas']['ErrorResponse']

vi.mock('@/router/goToLogin', () => ({ goToLogin: vi.fn<(path: string) => void>() }))

let wrapper: VueWrapper | undefined
afterEach(() => {
  wrapper?.unmount()
})

async function open(body: ExpenseListResponse = mockExpenses()) {
  const lists = [body]
  server.use(
    http.get('*/api/trips/:tripId/expenses', () => HttpResponse.json(lists[lists.length - 1])),
  )
  const router = createAppRouter(createMemoryHistory())
  wrapper = mount(App, { global: { plugins: [createPinia(), router] }, attachTo: document.body })
  await router.push('/trips/tokyoTrip_42/expenses')
  await router.isReady()
  await flushPromises()
  /** 다음 경비 조회부터 줄 응답. */
  const next = (list: ExpenseListResponse) => lists.push(list)
  return { w: wrapper, next }
}

type Sent = { body: CreateExpenseRequest; key: string | null }

/** 지출 등록 요청을 모은다. answer가 있으면 n번째(0부터) 요청에 그 응답을 준다. */
function createIs(
  answer: (n: number) => Response | Promise<Response | undefined> | undefined = () => undefined,
) {
  const sent: Sent[] = []
  server.use(
    http.post<{ tripId: string }, CreateExpenseRequest>(
      '*/api/trips/:tripId/expenses',
      async ({ request }) => {
        const body = await request.json()
        sent.push({ body, key: request.headers.get('Idempotency-Key') })
        const custom = await answer(sent.length - 1)
        if (custom) return custom
        return HttpResponse.json(
          {
            id: 9,
            ...body,
            itemId: null,
            itemName: null,
            registeredByMemberId: 1,
            canEdit: true,
            version: 0,
          } satisfies components['schemas']['ExpenseResponse'],
          { status: 201 },
        )
      },
    ),
  )
  return sent
}

function sheet(w: VueWrapper) {
  return w.find('[role="dialog"]')
}

function button(w: VueWrapper, name: string) {
  const found = w.findAll('button').find((b) => b.text() === name)
  if (!found) throw new Error(`'${name}' 버튼이 없어요`)
  return found
}

/** 라벨 글자로 찾은 입력칸. */
function field(w: VueWrapper, label: string) {
  const found = w.findAll('label').find((l) => l.text() === label)
  if (!found) throw new Error(`'${label}' 칸이 없어요`)
  return w.get<HTMLInputElement>(`[id="${found.attributes('for')}"]`)
}

async function fill(w: VueWrapper, amount: string, title: string) {
  await field(w, '금액').setValue(amount)
  await field(w, '어디에 썼나요?').setValue(title)
}

const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/

describe('지출 추가', () => {
  it("'+ 지출'을 누르면 내가 결제자, 전원이 나눌 사람인 빈 시트를 열고 등록은 막아 둔다", async () => {
    const { w } = await open()
    await w.get('button[aria-label="지출 추가"]').trigger('click')
    expect(sheet(w).get('h2').text()).toBe('지출 추가')
    expect(sheet(w).text()).toContain('나눌 사람 · 4명 전원')
    const payer = sheet(w)
      .findAll('fieldset')[0]!
      .findAll<HTMLInputElement>('input')
      .filter((i) => i.element.checked)
    expect(payer.map((i) => i.element.closest('label')!.textContent!.trim())).toEqual(['시온'])
    expect(button(w, '지출 등록').attributes('disabled')).toBeDefined()
    expect(document.activeElement).toBe(field(w, '금액').element)
  })

  it('S22 나간 멤버는 결제자와 나눌 사람 후보에 없고 등록에도 들어가지 않는다', async () => {
    const sent = createIs()
    const base = mockExpenses()
    const { w } = await open({
      ...base,
      members: base.members.map((m) => (m.memberId === 2 ? { ...m, left: true } : m)),
    })
    await w.get('button[aria-label="지출 추가"]').trigger('click')
    const names = sheet(w)
      .findAll('label')
      .map((l) => l.text().trim())
    expect(names).not.toContain('하람')
    expect(sheet(w).text()).toContain('나눌 사람 · 3명 전원')
    await fill(w, '30000', '택시')
    await button(w, '지출 등록').trigger('click')
    await flushPromises()
    expect(sent[0]!.body.shareMemberIds).toEqual([1, 3, 4])
  })

  it('추가 중 결제자가 나가면 금액을 유지하고 결제자를 다시 고르게 한다', async () => {
    const sent = createIs()
    const { w, next } = await open()
    await w.get('button[aria-label="지출 추가"]').trigger('click')
    await fill(w, '30000', '택시')
    await sheet(w).get<HTMLInputElement>('input[type="radio"][value="2"]').setValue()
    const base = mockExpenses()
    next({ ...base, members: base.members.filter((m) => m.memberId !== 2) })
    document.dispatchEvent(new Event('visibilitychange'))
    await flushPromises()
    expect(button(w, '지출 등록').attributes('disabled')).toBeDefined()
    await sheet(w).get<HTMLInputElement>('input[type="radio"][value="1"]').setValue()
    await button(w, '지출 등록').trigger('click')
    await flushPromises()
    expect(sent[0]?.body).toMatchObject({
      amountWon: 30000,
      shareMemberIds: [1, 3, 4],
      payerMemberId: 1,
    })
  })

  it('NT39 금액·항목을 넣고 등록하면 멱등키와 함께 보내고, 시트를 닫고 여행 금액에 더한다', async () => {
    const sent = createIs()
    const { w, next } = await open()
    await w.get('button[aria-label="지출 추가"]').trigger('click')
    await fill(w, '40000', ' 저녁 식사 ')
    const base = mockExpenses()
    next({ ...base, tripAmountWon: base.tripAmountWon + 40000 })
    await button(w, '지출 등록').trigger('click')
    await flushPromises()
    expect(sent).toEqual([
      {
        body: {
          amountWon: 40000,
          title: '저녁 식사',
          payerMemberId: 1,
          shareMemberIds: [1, 2, 3, 4],
        },
        key: expect.stringMatching(uuid),
      },
    ])
    expect(sheet(w).exists()).toBe(false)
    expect(w.text()).toContain('1,324,000원')
    expect(document.activeElement).toBe(w.get('button[aria-label="지출 추가"]').element)
  })

  it('NT41 보내는 동안은 다시 누를 수 없고, 실패한 뒤 다시 누르면 같은 멱등키로 보낸다', async () => {
    const hold = deferred()
    const sent = createIs(async (n) => {
      if (n > 0) return undefined
      await hold.promise
      return HttpResponse.json(
        { code: 'INTERNAL_ERROR', message: '잠시 뒤 다시 시도해 주세요.' } satisfies ErrorResponse,
        { status: 500 },
      )
    })
    const { w } = await open()
    await w.get('button[aria-label="지출 추가"]').trigger('click')
    await fill(w, '40000', '저녁 식사')
    await button(w, '지출 등록').trigger('click')
    await flushPromises()
    expect(button(w, '지출 등록').attributes('disabled')).toBeDefined()
    await button(w, '지출 등록').trigger('click')
    hold.resolve()
    await flushPromises()
    expect(w.get('[role="status"]').text()).toBe('잠시 뒤 다시 시도해 주세요.')
    expect(sheet(w).exists()).toBe(true)
    expect(field(w, '금액').element.value).toBe('40,000')

    await button(w, '지출 등록').trigger('click')
    await flushPromises()
    expect(sent).toHaveLength(2)
    expect(sent[1]!.key).toBe(sent[0]!.key)
    expect(sheet(w).exists()).toBe(false)
  })

  it('등록하고 다시 열면 새 멱등키로 보낸다', async () => {
    const sent = createIs()
    const { w } = await open()
    for (const title of ['저녁 식사', '택시']) {
      await w.get('button[aria-label="지출 추가"]').trigger('click')
      await fill(w, '40000', title)
      await button(w, '지출 등록').trigger('click')
      await flushPromises()
    }
    expect(sent).toHaveLength(2)
    expect(sent[1]!.key).not.toBe(sent[0]!.key)
  })

  it("지출이 없으면 '첫 지출 추가'로 같은 시트를 열고, 등록하면 포커스를 '+ 지출'로 옮긴다", async () => {
    createIs()
    const { w, next } = await open({
      items: [],
      tripAmountWon: 0,
      members: mockExpenses().members,
      settlement: { members: [], transfers: [] },
    })
    await button(w, '첫 지출 추가').trigger('click')
    expect(sheet(w).get('h2').text()).toBe('지출 추가')
    await fill(w, '40000', '저녁 식사')
    next(mockExpenses())
    await button(w, '지출 등록').trigger('click')
    await flushPromises()
    expect(document.activeElement).toBe(w.get('button[aria-label="지출 추가"]').element)
  })

  it("불러오기 전에는 '+ 지출'을 누를 수 없다", async () => {
    server.use(http.get('*/api/trips/:tripId/expenses', () => new Promise<never>(() => {})))
    const router = createAppRouter(createMemoryHistory())
    wrapper = mount(App, { global: { plugins: [createPinia(), router] }, attachTo: document.body })
    await router.push('/trips/tokyoTrip_42/expenses')
    await router.isReady()
    await flushPromises()
    expect(wrapper.get('button[aria-label="지출 추가"]').attributes('disabled')).toBeDefined()
  })

  it('NT42 서버가 입력을 거부하면 서버 문구를 띄우고 시트와 입력값을 그대로 둔다', async () => {
    createIs(() =>
      HttpResponse.json(
        {
          code: 'INVALID_INPUT',
          message: '이 여행방 멤버만 고를 수 있어요.',
        } satisfies ErrorResponse,
        { status: 400 },
      ),
    )
    const { w } = await open()
    await w.get('button[aria-label="지출 추가"]').trigger('click')
    await fill(w, '40000', '저녁 식사')
    await button(w, '지출 등록').trigger('click')
    await flushPromises()
    expect(w.get('[role="status"]').text()).toBe('이 여행방 멤버만 고를 수 있어요.')
    expect(field(w, '어디에 썼나요?').element.value).toBe('저녁 식사')
    expect(button(w, '지출 등록').attributes('disabled')).toBeUndefined()
  })

  it('NT08 등록하다 방에서 빠졌으면 토스트를 띄우고 내 여행으로 보낸다', async () => {
    createIs(() =>
      HttpResponse.json(
        { code: 'TRIP_NOT_FOUND', message: '여행방을 찾을 수 없어요.' } satisfies ErrorResponse,
        { status: 404 },
      ),
    )
    const { w } = await open()
    await w.get('button[aria-label="지출 추가"]').trigger('click')
    await fill(w, '40000', '저녁 식사')
    await button(w, '지출 등록').trigger('click')
    await flushPromises()
    expect(w.get('[role="status"]').text()).toBe('여행방을 찾을 수 없어요.')
    await vi.waitFor(() => expect(sheet(w).exists()).toBe(false))
    await vi.waitFor(() => expect(w.vm.$route.name).toBe('trips'))
  })

  it('시트를 연 채 다른 방으로 옮기면 시트를 닫고 뒤 화면을 푼다', async () => {
    const { w } = await open()
    await w.get('button[aria-label="지출 추가"]').trigger('click')
    await w.vm.$router.push('/trips/osakaTrip_43/expenses')
    await flushPromises()
    expect(sheet(w).exists()).toBe(false)
    expect([undefined, 'false']).toContain(w.get('main').attributes('inert'))
  })

  it('로그인이 풀렸으면 경비 화면으로 돌아오게 로그인으로 보낸다', async () => {
    createIs(() =>
      HttpResponse.json(
        { code: 'UNAUTHENTICATED', message: '로그인이 필요해요.' } satisfies ErrorResponse,
        { status: 401 },
      ),
    )
    const { w } = await open()
    await w.get('button[aria-label="지출 추가"]').trigger('click')
    await fill(w, '40000', '저녁 식사')
    await button(w, '지출 등록').trigger('click')
    await flushPromises()
    expect(goToLogin).toHaveBeenCalledWith('/trips/tokyoTrip_42/expenses')
  })

  it('바깥을 누르거나 Esc를 누르면 보내지 않고 닫고, 뒤 화면은 열린 동안만 막는다', async () => {
    const sent = createIs()
    const { w } = await open()
    await w.get('button[aria-label="지출 추가"]').trigger('click')
    expect(w.get('main').attributes('inert')).toBeDefined()
    await sheet(w).trigger('keydown', { key: 'Escape' })
    expect(sheet(w).exists()).toBe(false)
    // jsdom에는 inert 속성이 없어 Vue가 false를 글자로 남긴다. 브라우저에서는 꺼진다.
    expect([undefined, 'false']).toContain(w.get('main').attributes('inert'))

    await w.get('button[aria-label="지출 추가"]').trigger('click')
    await w.get('[role="dialog"]').element.parentElement!.dispatchEvent(new MouseEvent('click'))
    await flushPromises()
    expect(sheet(w).exists()).toBe(false)
    expect(sent).toEqual([])
  })
})
