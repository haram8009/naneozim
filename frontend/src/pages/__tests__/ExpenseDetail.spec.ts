import { afterEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import { http, HttpResponse } from 'msw'
import type { components } from '@/api/schema'
import { deferred } from '@/__tests__/deferred'
import App from '@/App.vue'
import { createAppRouter } from '@/router'
import { mockExpense, mockExpenses } from '@/mocks/handlers'
import { server } from '@/mocks/server'
import { goToLogin } from '@/router/goToLogin'

type Expense = components['schemas']['ExpenseResponse']
type ExpenseListResponse = components['schemas']['ExpenseListResponse']
type UpdateExpenseRequest = components['schemas']['UpdateExpenseRequest']
type ErrorResponse = components['schemas']['ErrorResponse']

vi.mock('@/router/goToLogin', () => ({ goToLogin: vi.fn<(path: string) => void>() }))

let wrapper: VueWrapper | undefined
afterEach(() => {
  wrapper?.unmount()
})

/** 경비 화면을 연다. 지출 상세 GET은 detail이 돌려주는 값(없으면 mockExpense)을 준다. */
async function open(
  detail: (id: number) => Expense | Response | undefined = mockExpense,
  path = '/trips/tokyoTrip_42/expenses',
  list: ExpenseListResponse = mockExpenses(),
) {
  const lists: ExpenseListResponse[] = [list]
  const listCalls: number[] = []
  server.use(
    http.get('*/api/trips/:tripId/expenses', () => {
      listCalls.push(1)
      return HttpResponse.json(lists[lists.length - 1])
    }),
    http.get('*/api/trips/:tripId/expenses/:expenseId', ({ params }) => {
      const found = detail(Number(params.expenseId))
      if (found instanceof Response) return found
      return found ? HttpResponse.json(found) : HttpResponse.json(null, { status: 500 })
    }),
  )
  const router = createAppRouter(createMemoryHistory())
  wrapper = mount(App, { global: { plugins: [createPinia(), router] }, attachTo: document.body })
  await router.push(path)
  await router.isReady()
  await flushPromises()
  /** 다음 경비 조회부터 줄 응답. */
  const next = (list: ExpenseListResponse) => lists.push(list)
  return { w: wrapper, next, listCalls, router }
}

/** 보이는 시트 중 제목이 title인 것. */
function dialog(w: VueWrapper, title: string) {
  return w
    .findAll('[role="dialog"]')
    .find((d) => d.isVisible() && d.find('h2').exists() && d.get('h2').text() === title)
}

function row(w: VueWrapper, title: string) {
  const found = w.findAll('li button').find((b) => b.text().includes(title))
  if (!found) throw new Error(`'${title}' 줄이 없어요`)
  return found
}

function button(w: VueWrapper, name: string) {
  const found = w.findAll('button').find((b) => b.isVisible() && b.text() === name)
  if (!found) throw new Error(`'${name}' 버튼이 없어요`)
  return found
}

function hasButton(w: VueWrapper, name: string) {
  return w.findAll('button').some((b) => b.isVisible() && b.text() === name)
}

/** 라벨 글자로 찾은 입력칸. */
function field(w: VueWrapper, label: string) {
  const found = w.findAll('label').find((l) => l.isVisible() && l.text() === label)
  if (!found) throw new Error(`'${label}' 칸이 없어요`)
  return w.get<HTMLInputElement>(`[id="${found.attributes('for')}"]`)
}

/** 고른 칩의 이름. 첫 fieldset은 결제자, 둘째는 나눌 사람. */
function chosen(w: VueWrapper, index: number) {
  return dialog(w, '지출 상세')!
    .findAll('fieldset')
    [index]!.findAll<HTMLInputElement>('input')
    .filter((i) => i.element.checked)
    .map((i) => i.element.closest('label')!.textContent!.trim())
}

/** 지출 수정 요청을 모은다. answer가 있으면 n번째(0부터) 요청에 그 응답을 준다. */
function updateIs(
  answer: (n: number) => Response | Promise<Response | undefined> | undefined = () => undefined,
) {
  const sent: UpdateExpenseRequest[] = []
  server.use(
    http.patch<{ tripId: string; expenseId: string }, UpdateExpenseRequest>(
      '*/api/trips/:tripId/expenses/:expenseId',
      async ({ params, request }) => {
        const body = await request.json()
        sent.push(body)
        const custom = await answer(sent.length - 1)
        if (custom) return custom
        const { version, ...fields } = body
        return HttpResponse.json({
          ...mockExpense(Number(params.expenseId))!,
          ...fields,
          version: version + 1,
        } satisfies Expense)
      },
    ),
  )
  return sent
}

/** 지출 삭제 요청의 지출 번호를 모은다. */
function deleteIs(answer: () => Response | Promise<Response> | undefined = () => undefined) {
  const sent: number[] = []
  server.use(
    http.delete('*/api/trips/:tripId/expenses/:expenseId', async ({ params }) => {
      sent.push(Number(params.expenseId))
      return (await answer()) ?? new HttpResponse(null, { status: 204 })
    }),
  )
  return sent
}

const error = (status: number, code: ErrorResponse['code'], message: string) =>
  HttpResponse.json({ code, message } satisfies ErrorResponse, { status })

describe('지출 상세', () => {
  it("지출 줄을 누르면 그 지출을 채운 상세를 열고, 고치기 전에는 '지출 삭제'만 둔다", async () => {
    const { w } = await open()
    await row(w, '숙소 3박').trigger('click')
    await flushPromises()
    const sheet = dialog(w, '지출 상세')!
    expect(sheet).toBeDefined()
    expect(field(w, '금액').element.value).toBe('880,000')
    expect(field(w, '어디에 썼나요?').element.value).toBe('숙소 3박')
    expect(chosen(w, 0)).toEqual(['시온'])
    expect(chosen(w, 1)).toEqual(['시온', '하람', '민지', '준호'])
    expect(sheet.text()).toContain('나눌 사람 · 4명, 1명당 220,000원')
    expect(hasButton(w, '지출 삭제')).toBe(true)
    expect(hasButton(w, '저장')).toBe(false)
    expect(w.get('main').attributes('inert')).toBeDefined()
  })

  it('S22 나간 멤버는 고칠 때 결제자·나눌 사람 후보에 없다', async () => {
    const base = mockExpenses()
    const left = {
      ...base,
      members: base.members.map((m) => (m.memberId === 4 ? { ...m, left: true } : m)),
    }
    const { w } = await open(
      (id) => ({ ...mockExpense(id)!, shareMemberIds: [1, 2, 3] }),
      undefined,
      left,
    )
    await row(w, '숙소 3박').trigger('click')
    await flushPromises()
    const sheet = dialog(w, '지출 상세')!
    expect(sheet.findAll('label').map((l) => l.text().trim())).not.toContain('준호')
    expect(sheet.text()).toContain('나눌 사람 · 3명, 1명당 293,333원')
  })

  async function openWithLeftMember(canEdit: boolean) {
    const base = mockExpenses()
    const { w } = await open(
      (id) => ({ ...mockExpense(id)!, payerMemberId: 4, canEdit }),
      undefined,
      { ...base, members: base.members.map((m) => ({ ...m, left: m.memberId === 4 })) },
    )
    await row(w, '숙소 3박').trigger('click')
    await flushPromises()
    return w
  }

  it('나간 결제자와 분담자는 읽기 전용 상세에도 이름과 나감 표시가 남는다', async () => {
    const w = await openWithLeftMember(false)
    expect(chosen(w, 0)).toEqual(['준호 나감'])
    expect(chosen(w, 1)).toContain('준호 나감')
  })

  /** 준호(4)가 탈퇴한 경비. */
  function withdrawnExpenses() {
    const base = mockExpenses()
    return {
      ...base,
      members: base.members.map((m) =>
        m.memberId === 4 ? { ...m, name: '탈퇴한 멤버', left: true, withdrawn: true } : m,
      ),
    }
  }

  it("NT113 결제한 사람이 탈퇴했으면 목록과 상세에 '나감' 없이 '탈퇴한 멤버'로 보인다", async () => {
    const base = withdrawnExpenses()
    const { w } = await open((id) => ({ ...mockExpense(id)!, payerMemberId: 4 }), undefined, {
      ...base,
      items: base.items.map((e) => (e.title === '숙소 3박' ? { ...e, payerMemberId: 4 } : e)),
    })
    expect(row(w, '숙소 3박').text()).toContain('탈퇴한 멤버결제 · 4명')
    await row(w, '숙소 3박').trigger('click')
    await flushPromises()
    expect(chosen(w, 0)).toEqual(['탈퇴한 멤버'])
    expect(chosen(w, 1)).toContain('탈퇴한 멤버')
    expect(w.text()).not.toContain('나감')
  })

  it.each([
    ['탈퇴했으면', 4, '탈퇴한 멤버가 등록한 지출이에요. 고치거나 지우려면 방장에게 말해 주세요.'],
    [
      '나가서 지출에 이름이 없으면',
      99,
      '나간 멤버가 등록한 지출이에요. 고치거나 지우려면 방장에게 말해 주세요.',
    ],
  ])('등록한 사람이 %s 방장에게만 말하라고 안내한다', async (_name, registeredBy, notice) => {
    const base = withdrawnExpenses()
    // 여러 명이 탈퇴했어도 이 안내에는 번호를 붙이지 않는다.
    base.members[3]!.name = '탈퇴한 멤버 1'
    const { w } = await open(
      (id) => ({ ...mockExpense(id)!, registeredByMemberId: registeredBy, canEdit: false }),
      undefined,
      base,
    )
    await row(w, '숙소 3박').trigger('click')
    await flushPromises()
    expect(w.get('[data-readonly-notice]').text()).toBe(notice)
  })

  it('수정 중 새로 넣은 분담자가 탈퇴하면 이름에 맞는 조사로 알린다', async () => {
    const { w, next } = await open((id) => ({ ...mockExpense(id)!, shareMemberIds: [1, 2, 3] }))
    await row(w, '숙소 3박').trigger('click')
    await flushPromises()
    await dialog(w, '지출 상세')!
      .findAll('fieldset')[1]!
      .get<HTMLInputElement>('input[value="4"]')
      .setValue(true)
    next(withdrawnExpenses())
    document.dispatchEvent(new Event('visibilitychange'))
    await flushPromises()
    expect(w.text()).toContain('탈퇴한 멤버가 나갔어요. 나눌 사람에서 빼 주세요.')
  })

  it('제목만 고치면 나간 결제자와 분담자를 다시 보내지 않는다', async () => {
    const sent = updateIs()
    const w = await openWithLeftMember(true)
    await field(w, '어디에 썼나요?').setValue('숙소 수정')
    await button(w, '저장').trigger('click')
    await flushPromises()
    expect(sent).toEqual([{ version: 0, title: '숙소 수정', amountWon: 880000 }])
  })

  it('NT93 원래 있던 나간 분담자를 남긴 채 다른 사람을 더해 저장한다', async () => {
    const sent = updateIs()
    const base = mockExpenses()
    const { w } = await open(
      (id) => ({ ...mockExpense(id)!, payerMemberId: 4, shareMemberIds: [1, 2, 4] }),
      undefined,
      { ...base, members: base.members.map((m) => ({ ...m, left: m.memberId === 4 })) },
    )
    await row(w, '숙소 3박').trigger('click')
    await flushPromises()
    const shares = dialog(w, '지출 상세')!.findAll('fieldset')[1]!
    await shares.get<HTMLInputElement>('input[value="3"]').setValue(true)
    expect(shares.text()).toContain('나눌 사람 · 4명, 1명당 220,000원')
    expect(w.text()).not.toContain('나간 멤버를 제외해 주세요')
    await button(w, '저장').trigger('click')
    await flushPromises()
    expect(sent[0]?.shareMemberIds).toEqual([1, 2, 4, 3])
    expect(sent[0]).not.toHaveProperty('payerMemberId')
  })

  it('원래 있던 나간 분담자를 남긴 채 다른 사람을 빼고 저장한다', async () => {
    const sent = updateIs()
    const w = await openWithLeftMember(true)
    const shares = dialog(w, '지출 상세')!.findAll('fieldset')[1]!
    await shares.get<HTMLInputElement>('input[value="2"]').setValue(false)
    expect(button(w, '저장').attributes('disabled')).toBeUndefined()
    await button(w, '저장').trigger('click')
    await flushPromises()
    expect(sent[0]?.shareMemberIds).toEqual([1, 3, 4])
  })

  it('나간 분담자는 뺄 수만 있고, 빼면 칩이 사라진다', async () => {
    const sent = updateIs()
    const w = await openWithLeftMember(true)
    const shares = dialog(w, '지출 상세')!.findAll('fieldset')[1]!
    await shares.get<HTMLInputElement>('input[value="4"]').setValue(false)
    expect(shares.findAll('label').map((l) => l.text().trim())).toEqual(['시온', '하람', '민지'])
    await button(w, '저장').trigger('click')
    await flushPromises()
    expect(sent[0]?.shareMemberIds).toEqual([1, 2, 3])
  })

  it('수정 중 새로 넣은 분담자가 나가면 안내하고 저장을 막는다', async () => {
    const { w, next } = await open((id) => ({ ...mockExpense(id)!, shareMemberIds: [1, 2, 3] }))
    await row(w, '숙소 3박').trigger('click')
    await flushPromises()
    const shares = dialog(w, '지출 상세')!.findAll('fieldset')[1]!
    await shares.get<HTMLInputElement>('input[value="4"]').setValue(true)
    const base = mockExpenses()
    next({ ...base, members: base.members.map((m) => ({ ...m, left: m.memberId === 4 })) })
    document.dispatchEvent(new Event('visibilitychange'))
    await flushPromises()
    expect(button(w, '저장').attributes('disabled')).toBeDefined()
    expect(w.text()).toContain('준호 님이 나갔어요. 나눌 사람에서 빼 주세요.')
  })

  it('수정 중 새로 고른 결제자가 나가면 저장 전에 다시 고르게 한다', async () => {
    const { w, next } = await open()
    await row(w, '숙소 3박').trigger('click')
    await flushPromises()
    await dialog(w, '지출 상세')!.get<HTMLInputElement>('input[type="radio"][value="2"]').setValue()
    const base = mockExpenses()
    next({ ...base, members: base.members.map((m) => ({ ...m, left: m.memberId === 2 })) })
    document.dispatchEvent(new Event('visibilitychange'))
    await flushPromises()
    expect(button(w, '저장').attributes('disabled')).toBeDefined()
    expect(w.text()).toContain('결제자를 다시 선택해 주세요')
  })

  it('NT72 고친 값을 받아 둔 version과 함께 저장하고, 시트를 닫고 여행 금액을 다시 불러온다', async () => {
    const sent = updateIs()
    const { w, next } = await open()
    await row(w, '숙소 3박').trigger('click')
    await flushPromises()
    await field(w, '금액').setValue('900000')
    const base = mockExpenses()
    next({ ...base, tripAmountWon: base.tripAmountWon + 20000 })
    await button(w, '저장').trigger('click')
    await flushPromises()
    expect(sent).toEqual([
      {
        version: 0,
        amountWon: 900000,
        title: '숙소 3박',
      },
    ])
    expect(dialog(w, '지출 상세')).toBeUndefined()
    expect(w.text()).toContain('1,304,000원')
    expect(document.activeElement).toBe(row(w, '숙소 3박').element)
  })

  it('NT73 다른 사람이 먼저 고쳤으면 최신 값으로 다시 채우고 시트 안에 알린 뒤, 최신 version으로 다시 저장한다', async () => {
    const latest = { ...mockExpense(4)!, amountWon: 960000, version: 3 }
    const sent = updateIs((n) =>
      n === 0
        ? HttpResponse.json(
            {
              code: 'EXPENSE_VERSION_CONFLICT',
              message: '다른 사람이 먼저 수정했어요.',
              latest,
            } satisfies components['schemas']['ExpenseConflictResponse'],
            { status: 409 },
          )
        : undefined,
    )
    const { w } = await open()
    await row(w, '숙소 3박').trigger('click')
    await flushPromises()
    await field(w, '금액').setValue('900000')
    await button(w, '저장').trigger('click')
    await flushPromises()
    const sheet = dialog(w, '지출 상세')!
    expect(sheet.text()).toContain(
      '다른 사람이 먼저 수정했어요. 최신 내용으로 바꿨으니 확인하고 다시 저장해 주세요.',
    )
    expect(field(w, '금액').element.value).toBe('960,000')
    expect(hasButton(w, '저장')).toBe(true)

    await button(w, '저장').trigger('click')
    await flushPromises()
    expect(sent[1]).toMatchObject({ version: 3, amountWon: 960000 })
    expect(dialog(w, '지출 상세')).toBeUndefined()
  })

  it('NT72 고칠 수 없는 멤버에게는 같은 모양을 읽기 전용으로 보이고 버튼 대신 등록한 사람을 알린다', async () => {
    const sent = updateIs()
    const { w } = await open((id) => ({
      ...mockExpense(id)!,
      registeredByMemberId: 3,
      canEdit: false,
    }))
    await row(w, '이자카야 저녁').trigger('click')
    await flushPromises()
    const sheet = dialog(w, '지출 상세')!
    expect(sheet.text()).toContain(
      '민지 님이 등록한 지출이에요. 고치거나 지우려면 민지 님이나 방장에게 말해 주세요.',
    )
    expect(field(w, '금액').attributes('readonly')).toBeDefined()
    // 읽기 전용 결제자는 고른 사람만 보인다(1122:9954).
    expect(sheet.findAll('fieldset')[0]!.findAll('input')).toHaveLength(1)
    expect(hasButton(w, '지출 삭제')).toBe(false)
    expect(hasButton(w, '저장')).toBe(false)

    await field(w, '금액').trigger('keydown', { key: '1' })
    expect(sheet.get('[data-readonly-notice]').attributes('data-flashing')).toBe('true')
    expect(sent).toEqual([])
  })

  it('저장하다 권한이 없다고 거부되면 서버 문구를 띄우고 지출을 다시 불러 읽기 전용으로 바꾼다', async () => {
    updateIs(() => error(403, 'FORBIDDEN', '등록한 사람과 방장만 고칠 수 있어요.'))
    let canEdit = true
    const { w } = await open((id) => ({ ...mockExpense(id)!, canEdit }))
    await row(w, '숙소 3박').trigger('click')
    await flushPromises()
    await field(w, '금액').setValue('900000')
    canEdit = false
    await button(w, '저장').trigger('click')
    await flushPromises()
    expect(w.get('[role="status"]').text()).toBe('등록한 사람과 방장만 고칠 수 있어요.')
    expect(dialog(w, '지출 상세')!.text()).toContain('시온 님이 등록한 지출이에요.')
    expect(field(w, '금액').element.value).toBe('880,000')
    expect(hasButton(w, '저장')).toBe(false)
  })

  it('충돌 뒤 다시 저장하다 다른 이유로 거부되면 충돌 안내를 지운다', async () => {
    updateIs((n) =>
      n === 0
        ? HttpResponse.json(
            {
              code: 'EXPENSE_VERSION_CONFLICT',
              message: '다른 사람이 먼저 수정했어요.',
              latest: { ...mockExpense(4)!, version: 3 },
            } satisfies components['schemas']['ExpenseConflictResponse'],
            { status: 409 },
          )
        : error(400, 'INVALID_INPUT', '이 여행방 멤버만 고를 수 있어요.'),
    )
    const { w } = await open()
    await row(w, '숙소 3박').trigger('click')
    await flushPromises()
    await field(w, '금액').setValue('900000')
    await button(w, '저장').trigger('click')
    await flushPromises()
    await button(w, '저장').trigger('click')
    await flushPromises()
    expect(dialog(w, '지출 상세')!.text()).not.toContain('먼저 수정했어요')
  })

  it('NT42 서버가 입력을 거부하면 서버 문구를 띄우고 시트와 입력값을 둔다', async () => {
    updateIs(() => error(400, 'INVALID_INPUT', '이 여행방 멤버만 고를 수 있어요.'))
    const { w } = await open()
    await row(w, '숙소 3박').trigger('click')
    await flushPromises()
    await field(w, '금액').setValue('900000')
    await button(w, '저장').trigger('click')
    await flushPromises()
    expect(w.get('[role="status"]').text()).toBe('이 여행방 멤버만 고를 수 있어요.')
    expect(field(w, '금액').element.value).toBe('900,000')
    expect(button(w, '저장').attributes('disabled')).toBeUndefined()
  })

  it('저장을 보낸 뒤 다른 방으로 옮기면 늦게 온 충돌은 시트를 다시 열지 않는다', async () => {
    const hold = deferred()
    updateIs(async () => {
      await hold.promise
      return HttpResponse.json(
        {
          code: 'EXPENSE_VERSION_CONFLICT',
          message: '다른 사람이 먼저 수정했어요.',
          latest: { ...mockExpense(4)!, version: 3 },
        } satisfies components['schemas']['ExpenseConflictResponse'],
        { status: 409 },
      )
    })
    const { w } = await open()
    await row(w, '숙소 3박').trigger('click')
    await flushPromises()
    await field(w, '금액').setValue('900000')
    await button(w, '저장').trigger('click')
    await w.vm.$router.push('/trips/osakaTrip_43/expenses')
    hold.resolve()
    await flushPromises()
    expect(w.find('[role="dialog"]').exists()).toBe(false)
    expect([undefined, 'false']).toContain(w.get('main').attributes('inert'))
  })

  it('상세를 불러오는 동안 누른 줄을 바쁨으로 알리고 다시 눌러도 한 번만 부른다', async () => {
    const hold = deferred()
    const asked: number[] = []
    const { w } = await open()
    server.use(
      http.get('*/api/trips/:tripId/expenses/:expenseId', async ({ params }) => {
        asked.push(Number(params.expenseId))
        await hold.promise
        return HttpResponse.json(mockExpense(Number(params.expenseId))!)
      }),
    )
    await row(w, '숙소 3박').trigger('click')
    await row(w, '숙소 3박').trigger('click')
    expect(row(w, '숙소 3박').attributes('aria-busy')).toBe('true')
    hold.resolve()
    await flushPromises()
    expect(asked).toEqual([4])
    expect(row(w, '숙소 3박').attributes('aria-busy')).toBeUndefined()
  })

  it('보내는 동안은 저장과 지출 삭제를 다시 누를 수 없다', async () => {
    const hold = deferred()
    const sent = updateIs(async () => {
      await hold.promise
      return undefined
    })
    const { w } = await open()
    await row(w, '숙소 3박').trigger('click')
    await flushPromises()
    await field(w, '금액').setValue('900000')
    await button(w, '저장').trigger('click')
    await flushPromises()
    expect(button(w, '저장').attributes('disabled')).toBeDefined()
    expect(button(w, '지출 삭제').attributes('disabled')).toBeDefined()
    await button(w, '저장').trigger('click')
    hold.resolve()
    await flushPromises()
    expect(sent).toHaveLength(1)
  })

  it('이미 지워진 지출이면 열지 않고 서버 문구를 띄운 뒤 목록을 다시 불러온다', async () => {
    const { w, listCalls } = await open(() =>
      error(404, 'EXPENSE_NOT_FOUND', '지출을 찾을 수 없어요.'),
    )
    const before = listCalls.length
    await row(w, '숙소 3박').trigger('click')
    await flushPromises()
    expect(w.get('[role="status"]').text()).toBe('지출을 찾을 수 없어요.')
    expect(dialog(w, '지출 상세')).toBeUndefined()
    expect(listCalls.length).toBe(before + 1)
  })

  it('저장하려는데 그사이 지워졌으면 시트를 닫고 목록을 다시 불러온다', async () => {
    updateIs(() => error(404, 'EXPENSE_NOT_FOUND', '지출을 찾을 수 없어요.'))
    const { w, listCalls } = await open()
    await row(w, '숙소 3박').trigger('click')
    await flushPromises()
    await field(w, '금액').setValue('900000')
    const before = listCalls.length
    await button(w, '저장').trigger('click')
    await flushPromises()
    expect(w.get('[role="status"]').text()).toBe('지출을 찾을 수 없어요.')
    expect(dialog(w, '지출 상세')).toBeUndefined()
    expect(listCalls.length).toBe(before + 1)
  })

  it('NT08 상세를 열다 방에서 빠졌으면 토스트를 띄우고 내 여행으로 보낸다', async () => {
    const { w } = await open(() => error(404, 'TRIP_NOT_FOUND', '여행방을 찾을 수 없어요.'))
    await row(w, '숙소 3박').trigger('click')
    await flushPromises()
    expect(w.get('[role="status"]').text()).toBe('여행방을 찾을 수 없어요.')
    await vi.waitFor(() => expect(w.vm.$route.name).toBe('trips'))
  })

  it('로그인이 풀렸으면 경비 화면으로 돌아오게 로그인으로 보낸다', async () => {
    updateIs(() => error(401, 'UNAUTHENTICATED', '로그인이 필요해요.'))
    const { w } = await open()
    await row(w, '숙소 3박').trigger('click')
    await flushPromises()
    await field(w, '금액').setValue('900000')
    await button(w, '저장').trigger('click')
    await flushPromises()
    expect(goToLogin).toHaveBeenCalledWith('/trips/tokyoTrip_42/expenses')
  })

  it('열면 지출 상세 제목에 포커스를 둔다', async () => {
    const { w } = await open()
    await row(w, '숙소 3박').trigger('click')
    await flushPromises()
    const title = w.findAll('h2').find((h) => h.text() === '지출 상세')!
    expect(document.activeElement).toBe(title.element)
  })

  it('Esc를 누르면 저장하지 않고 닫고 누른 줄로 포커스를 돌려준다', async () => {
    const sent = updateIs()
    const { w } = await open()
    await row(w, '숙소 3박').trigger('click')
    await flushPromises()
    await field(w, '금액').setValue('900000')
    await dialog(w, '지출 상세')!.trigger('keydown', { key: 'Escape' })
    await flushPromises()
    expect(dialog(w, '지출 상세')).toBeUndefined()
    expect(sent).toEqual([])
    expect([undefined, 'false']).toContain(w.get('main').attributes('inert'))
    expect(document.activeElement).toBe(row(w, '숙소 3박').element)
  })

  it('상세를 연 채 다른 방으로 옮기면 시트를 닫는다', async () => {
    const { w } = await open()
    await row(w, '숙소 3박').trigger('click')
    await flushPromises()
    await w.vm.$router.push('/trips/osakaTrip_43/expenses')
    await flushPromises()
    expect(w.find('[role="dialog"]').exists()).toBe(false)
  })
})

describe('지출 삭제', () => {
  it('NT43 지우기 전에 확인을 받고, 지우면 두 시트를 닫고 목록을 다시 불러온다', async () => {
    const sent = deleteIs()
    const { w, next } = await open()
    await row(w, '숙소 3박').trigger('click')
    await flushPromises()
    await button(w, '지출 삭제').trigger('click')
    const confirm = dialog(w, '지출을 지울까요?')!
    expect(confirm.text()).toContain('숙소 3박 880,000원이 정산에서 빠져요.')
    expect(dialog(w, '지출 상세')).toBeUndefined()
    expect(sent).toEqual([])

    const base = mockExpenses()
    next({ ...base, items: base.items.slice(1), tripAmountWon: base.tripAmountWon - 880000 })
    await button(w, '지우기').trigger('click')
    await flushPromises()
    expect(sent).toEqual([4])
    expect(w.find('[role="dialog"]').exists()).toBe(false)
    expect(w.text()).toContain('404,000원')
    expect(w.text()).not.toContain('숙소 3박')
    expect(document.activeElement).toBe(w.get('button[aria-label="지출 추가"]').element)
  })

  it("구매 지출이면 짐이 '새로 사야 해요'로 돌아간다고 알린다", async () => {
    deleteIs()
    const { w } = await open()
    await row(w, '110V 어댑터').trigger('click')
    await flushPromises()
    await button(w, '지출 삭제').trigger('click')
    expect(dialog(w, '지출을 지울까요?')!.text()).toContain(
      "110V 어댑터 24,000원이 정산에서 빠지고, 공용 짐 110V 어댑터는 다시 '새로 사야 해요'로 돌아가요.",
    )
  })

  it("취소하면 고치던 값 그대로 상세로 돌아가 '지출 삭제'에 포커스를 둔다", async () => {
    const sent = deleteIs()
    const { w } = await open()
    await row(w, '숙소 3박').trigger('click')
    await flushPromises()
    await field(w, '금액').setValue('900000')
    await button(w, '지출 삭제').trigger('click')
    await button(w, '취소').trigger('click')
    await flushPromises()
    expect(dialog(w, '지출 상세')).toBeDefined()
    expect(field(w, '금액').element.value).toBe('900,000')
    expect(document.activeElement).toBe(button(w, '지출 삭제').element)
    expect(sent).toEqual([])
  })

  it('지우다 권한이 없다고 거부되면 서버 문구를 띄우고 상세로 돌아간다', async () => {
    deleteIs(() => error(403, 'FORBIDDEN', '등록한 사람과 방장만 지울 수 있어요.'))
    const { w } = await open()
    await row(w, '숙소 3박').trigger('click')
    await flushPromises()
    await button(w, '지출 삭제').trigger('click')
    await button(w, '지우기').trigger('click')
    await flushPromises()
    expect(w.get('[role="status"]').text()).toBe('등록한 사람과 방장만 지울 수 있어요.')
    expect(dialog(w, '지출을 지울까요?')).toBeUndefined()
    expect(dialog(w, '지출 상세')).toBeDefined()
    expect(document.activeElement).toBe(button(w, '지출 삭제').element)
  })

  it('지우려는데 그사이 지워졌으면 두 시트를 닫고 목록을 다시 불러온다', async () => {
    deleteIs(() => error(404, 'EXPENSE_NOT_FOUND', '지출을 찾을 수 없어요.'))
    const { w, listCalls } = await open()
    await row(w, '숙소 3박').trigger('click')
    await flushPromises()
    await button(w, '지출 삭제').trigger('click')
    const before = listCalls.length
    await button(w, '지우기').trigger('click')
    await flushPromises()
    expect(w.find('[role="dialog"]').exists()).toBe(false)
    expect(listCalls.length).toBe(before + 1)
  })
})

describe('경비에서 지출 보기로 연 경비', () => {
  it('주소의 지출로 상세를 열고 주소에서 지출을 뺀다', async () => {
    const { w, router } = await open(mockExpense, '/trips/tokyoTrip_42/expenses?expense=1')
    const sheet = dialog(w, '지출 상세')!
    expect(sheet).toBeDefined()
    expect(field(w, '어디에 썼나요?').element.value).toBe('110V 어댑터')
    expect(router.currentRoute.value.fullPath).toBe('/trips/tokyoTrip_42/expenses')
  })

  it('닫으면 머리글의 지출 추가로 포커스를 둔다', async () => {
    const { w } = await open(mockExpense, '/trips/tokyoTrip_42/expenses?expense=1')
    await dialog(w, '지출 상세')!.trigger('keydown', { key: 'Escape' })
    await flushPromises()
    expect(dialog(w, '지출 상세')).toBeUndefined()
    expect(document.activeElement?.getAttribute('aria-label')).toBe('지출 추가')
  })

  it('그사이 지워진 지출이면 열지 않고 서버 문구를 띄운다', async () => {
    const { w, router } = await open(
      () =>
        HttpResponse.json(
          { code: 'EXPENSE_NOT_FOUND', message: '지출을 찾을 수 없어요.' } satisfies ErrorResponse,
          { status: 404 },
        ),
      '/trips/tokyoTrip_42/expenses?expense=1',
    )
    expect(dialog(w, '지출 상세')).toBeUndefined()
    expect(w.get('[role="status"]').text()).toBe('지출을 찾을 수 없어요.')
    expect(router.currentRoute.value.fullPath).toBe('/trips/tokyoTrip_42/expenses')
  })
})
