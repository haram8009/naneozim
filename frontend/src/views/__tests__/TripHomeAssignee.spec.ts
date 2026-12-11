import { afterEach, describe, expect, it } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import { http, HttpResponse } from 'msw'
import type { components } from '@/api/schema'
import App from '@/App.vue'
import { createAppRouter } from '@/router'
import { mockTripHome } from '@/mocks/handlers'
import { server } from '@/mocks/server'

type AssignItemRequest = components['schemas']['AssignItemRequest']

let wrapper: VueWrapper | undefined
afterEach(() => {
  wrapper?.unmount()
})

async function open() {
  const router = createAppRouter(createMemoryHistory())
  wrapper = mount(App, { global: { plugins: [createPinia(), router] }, attachTo: document.body })
  await router.push('/trips/42')
  await router.isReady()
  await flushPromises()
  return wrapper
}

/** 담당자 정하기 요청을 모은다. */
function recordAssign() {
  const sent: { itemId: string; body: AssignItemRequest }[] = []
  server.use(
    http.post<{ itemId: string }, AssignItemRequest>(
      '*/api/trips/:tripId/items/:itemId/assignee',
      async ({ params, request }) => {
        const body = await request.json()
        sent.push({ itemId: params.itemId, body })
        const item = mockTripHome(42).sharedItems.find(({ id }) => id === Number(params.itemId))!
        return HttpResponse.json({ ...item, assigneeMemberId: body.assigneeMemberId, version: 1 })
      },
    ),
  )
  return sent
}

/** 홈을 몇 번 불렀는지 센다. */
function countHomeLoads() {
  const count = { value: 0 }
  server.use(
    http.get('*/api/trips/:tripId', () => {
      count.value += 1
      return HttpResponse.json(mockTripHome(42))
    }),
  )
  return count
}

function opener(w: VueWrapper, label: string) {
  const found = w.findAll('button').find((b) => b.attributes('aria-label')?.startsWith(label))
  if (!found) throw new Error(`'${label}' 버튼이 없어요`)
  return found
}

function dialog(w: VueWrapper) {
  return w.get('[role="dialog"]')
}

function radio(w: VueWrapper, label: string) {
  const found = dialog(w)
    .findAll('label')
    .find((l) => l.text().includes(label))
  if (!found) throw new Error(`'${label}' 줄이 없어요`)
  return found.get('input[type="radio"]')
}

function dialogButton(w: VueWrapper, text: string) {
  const found = dialog(w)
    .findAll('button')
    .find((b) => b.text() === text)
  if (!found) throw new Error(`'${text}' 버튼이 없어요`)
  return found
}

describe('여행방 홈 · 담당자 선택 시트', () => {
  it('점선 +를 누르면 아직 미정이 골라진 시트가 열린다', async () => {
    const w = await open()
    await opener(w, '멀티탭 가져갈 사람 정하기').trigger('click')
    const sheet = dialog(w)
    expect(sheet.text()).toContain('멀티탭, 누가 가져갈까요?')
    expect(sheet.text()).toContain('기내')
    expect((radio(w, '아직 미정').element as HTMLInputElement).checked).toBe(true)
    expect(sheet.text()).toContain('가져갈 사람 없이 둬요')
    expect(sheet.text()).toContain('시온 (나)')
    expect(sheet.text()).toContain('가져갈 공용 짐 2개')
  })

  it('담당자 아바타를 누르면 지금 가져가는 사람이 골라져 있다', async () => {
    const w = await open()
    await opener(w, '헤어드라이어 가져갈 사람 바꾸기').trigger('click')
    expect((radio(w, '하람').element as HTMLInputElement).checked).toBe(true)
    expect(dialog(w).text()).toContain('지금 가져가는 사람 · 공용 짐 1개')
  })

  it('NT30 다른 멤버를 고르고 확인하면 그 멤버로 정하고 홈을 다시 불러온다', async () => {
    const sent = recordAssign()
    const loads = countHomeLoads()
    const w = await open()
    const before = loads.value
    await opener(w, '헤어드라이어 가져갈 사람 바꾸기').trigger('click')
    await radio(w, '민지').setValue(true)
    await dialogButton(w, '확인').trigger('click')
    await flushPromises()
    expect(sent).toEqual([{ itemId: '4', body: { assigneeMemberId: 3, version: 0 } }])
    expect(w.find('[role="dialog"]').exists()).toBe(false)
    expect(loads.value).toBe(before + 1)
  })

  it('NT30 아직 미정을 고르고 확인하면 한 번 묻고, 담당 비우기를 누르면 비운다', async () => {
    const sent = recordAssign()
    const w = await open()
    await opener(w, '헤어드라이어 가져갈 사람 바꾸기').trigger('click')
    await radio(w, '아직 미정').setValue(true)
    await dialogButton(w, '확인').trigger('click')
    expect(sent).toEqual([])
    expect(dialog(w).text()).toContain('헤어드라이어 담당을 비울까요?')
    expect(dialog(w).text()).toContain('하람 님 짐에서 빠지고 가져갈 사람이 없는 짐이 돼요.')
    await dialogButton(w, '담당 비우기').trigger('click')
    await flushPromises()
    expect(sent).toEqual([{ itemId: '4', body: { assigneeMemberId: null, version: 0 } }])
    expect(w.find('[role="dialog"]').exists()).toBe(false)
  })

  it('내가 가져가는 짐을 비울 때는 내 짐이라고 묻는다', async () => {
    const w = await open()
    await opener(w, '110V 어댑터 가져갈 사람 바꾸기').trigger('click')
    await radio(w, '아직 미정').setValue(true)
    await dialogButton(w, '확인').trigger('click')
    expect(dialog(w).text()).toContain('내 짐에서 빠지고 가져갈 사람이 없는 짐이 돼요.')
  })

  it('담당 비우기에서 취소하면 보내지 않고 닫는다', async () => {
    const sent = recordAssign()
    const w = await open()
    await opener(w, '헤어드라이어 가져갈 사람 바꾸기').trigger('click')
    await radio(w, '아직 미정').setValue(true)
    await dialogButton(w, '확인').trigger('click')
    await dialogButton(w, '취소').trigger('click')
    await flushPromises()
    expect(sent).toEqual([])
    expect(w.find('[role="dialog"]').exists()).toBe(false)
  })

  it('고른 사람이 그대로면 보내지 않고 닫는다', async () => {
    const sent = recordAssign()
    const w = await open()
    await opener(w, '헤어드라이어 가져갈 사람 바꾸기').trigger('click')
    await dialogButton(w, '확인').trigger('click')
    await flushPromises()
    expect(sent).toEqual([])
    expect(w.find('[role="dialog"]').exists()).toBe(false)
  })

  it('닫기를 누르면 보내지 않고 닫고, 연 버튼으로 포커스를 돌려준다', async () => {
    const sent = recordAssign()
    const w = await open()
    const button = opener(w, '멀티탭 가져갈 사람 정하기')
    await button.trigger('click')
    await dialogButton(w, '닫기').trigger('click')
    await flushPromises()
    expect(sent).toEqual([])
    expect(w.find('[role="dialog"]').exists()).toBe(false)
    expect(document.activeElement).toBe(button.element)
  })

  it.each([
    [409, 'SHARED_ITEM_ASSIGNEE_CONFLICT', '담당자가 민지로 먼저 정해졌어요.'],
    [404, 'ITEM_NOT_FOUND', '짐을 찾을 수 없어요.'],
  ] as const)(
    'NT33 %i %s이면 서버 문구를 토스트로 띄우고 홈을 다시 불러온다',
    async (status, code, message) => {
      const latest = { ...mockTripHome(42).sharedItems[0]!, assigneeMemberId: 3, version: 1 }
      server.use(
        http.post('*/api/trips/:tripId/items/:itemId/assignee', () =>
          HttpResponse.json({ code, message, ...(status === 409 && { latest }) }, { status }),
        ),
      )
      const loads = countHomeLoads()
      const w = await open()
      const before = loads.value
      await opener(w, '멀티탭 가져갈 사람 정하기').trigger('click')
      await radio(w, '시온').setValue(true)
      await dialogButton(w, '확인').trigger('click')
      await flushPromises()
      expect(w.text()).toContain(message)
      expect(w.find('[role="dialog"]').exists()).toBe(false)
      expect(loads.value).toBe(before + 1)
    },
  )
})
