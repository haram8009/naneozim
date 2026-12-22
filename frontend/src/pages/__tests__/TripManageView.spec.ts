import { afterEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import { delay, http, HttpResponse } from 'msw'
import type { components } from '@/api/schema'
import App from '@/App.vue'
import { mockTripHome } from '@/mocks/handlers'
import { server } from '@/mocks/server'
import { createAppRouter } from '@/router'
import { goToLogin } from '@/router/goToLogin'

vi.mock('@/router/goToLogin', () => ({ goToLogin: vi.fn<(path: string) => void>() }))

type TripHome = components['schemas']['TripHomeResponse']
type ErrorCode = components['schemas']['ErrorCode']

let wrapper: VueWrapper | undefined
afterEach(() => {
  wrapper?.unmount()
  vi.useRealTimers()
  vi.mocked(goToLogin).mockClear()
})

let router: ReturnType<typeof createAppRouter>

async function open(path = '/trips/tokyoTrip_42/manage') {
  router = createAppRouter(createMemoryHistory())
  wrapper = mount(App, { global: { plugins: [createPinia(), router] }, attachTo: document.body })
  await router.push(path)
  await router.isReady()
  await flushPromises()
  return wrapper
}

/** 하람(2)이 보는 홈. 방장은 시온(1) 그대로다. */
function asMember() {
  const home: TripHome = mockTripHome('tokyoTrip_42')
  home.me = { memberId: 2, isHost: false }
  return home
}

/** 홈 GET이 차례로 `homes`를 돌려준다. 마지막 것은 계속 돌려준다. */
function homes(...list: TripHome[]) {
  let calls = 0
  server.use(
    http.get('*/api/trips/:tripId', () => {
      const home = list[Math.min(calls, list.length - 1)]!
      calls += 1
      return HttpResponse.json(home)
    }),
  )
  return () => calls
}

/** 화면 낭독기가 읽는 글자. 아바타 첫 글자(aria-hidden)는 뺀다. */
function readText(el: Element) {
  const copy = el.cloneNode(true) as Element
  copy.querySelectorAll('[aria-hidden="true"]').forEach((hidden) => hidden.remove())
  return (copy.textContent ?? '').replace(/\s+/g, ' ').trim()
}

/** 멤버 목록에서 이름으로 줄을 찾는다. */
function memberRow(w: VueWrapper, name: string) {
  return w
    .get('main')
    .findAll('li')
    .find((li) => readText(li.element).startsWith(name))!
}

function dialog(w: VueWrapper) {
  return w.get('[role="dialog"]')
}

function dialogButton(w: VueWrapper, text: string) {
  const found = dialog(w)
    .findAll('button')
    .find((b) => b.text() === text)
  if (!found) throw new Error(`시트에 '${text}' 버튼이 없다`)
  return found
}

async function openMember(w: VueWrapper, name: string) {
  await memberRow(w, name).get('button').trigger('click')
}

async function typeName(w: VueWrapper, value: string) {
  await dialog(w).get('input').setValue(value)
}

function recordRename(status = 200, error?: { code: ErrorCode; message: string }) {
  const sent: { memberId: string; body: unknown }[] = []
  server.use(
    http.patch('*/api/trips/:tripId/members/:memberId', async ({ params, request }) => {
      const body = (await request.json()) as { name: string }
      sent.push({ memberId: String(params.memberId), body })
      if (error) return HttpResponse.json(error, { status })
      return HttpResponse.json({ memberId: Number(params.memberId), name: body.name })
    }),
  )
  return sent
}

function recordRemove(status = 204, error?: { code: ErrorCode; message: string }) {
  const sent: string[] = []
  server.use(
    http.delete('*/api/trips/:tripId/members/:memberId', ({ params }) => {
      sent.push(String(params.memberId))
      if (error) return HttpResponse.json(error, { status })
      return new HttpResponse(null, { status: 204 })
    }),
  )
  return sent
}

describe('여행방 관리', () => {
  it('홈 앱 바의 여행방 관리 버튼을 누르면 관리 화면이 열린다', async () => {
    const w = await open('/trips/tokyoTrip_42')
    await w.get('a[aria-label="여행방 관리"]').trigger('click')
    await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('trip-manage'))
    await flushPromises()
    expect(w.get('h1').text()).toBe('여행방 관리')
    expect(document.title).toContain('여행방 관리')
  })

  it('방장에게는 모든 멤버 줄을 누를 수 있게 보인다', async () => {
    const w = await open()
    expect(w.text()).toContain('멤버 4/6')
    expect(w.findAll('a').some((a) => a.text() === '여행 정보 수정')).toBe(false)
    expect(readText(memberRow(w, '시온').element)).toBe('시온 (나)방장')
    for (const name of ['시온', '하람', '민지', '준호']) {
      expect(memberRow(w, name).find('button').exists()).toBe(true)
    }
  })

  it('멤버에게는 여행 정보 수정이 숨겨지고 내 줄만 누를 수 있다', async () => {
    homes(asMember())
    const w = await open()
    expect(w.findAll('a').some((a) => a.text().includes('여행 정보 수정'))).toBe(false)
    expect(readText(w.get('main').element)).not.toContain('여행 정보 수정')
    expect(readText(memberRow(w, '하람').element)).toBe('하람 (나)')
    expect(memberRow(w, '하람').find('button').exists()).toBe(true)
    for (const name of ['시온', '민지', '준호']) {
      expect(memberRow(w, name).find('button').exists()).toBe(false)
    }
  })

  it('보이는 동안 5초마다 다시 불러와 바뀐 멤버를 보인다', async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true })
    const renamed = mockTripHome('tokyoTrip_42')
    renamed.members[1]!.name = '하람2'
    homes(mockTripHome('tokyoTrip_42'), renamed)
    const w = await open()
    expect(memberRow(w, '하람2')).toBeUndefined()
    await vi.advanceTimersByTimeAsync(5000)
    await flushPromises()
    expect(memberRow(w, '하람2')).toBeTruthy()
  })

  it('준비 중 메뉴를 숨기고 서비스 안내에서 관리로 돌아온다', async () => {
    const w = await open()
    expect(w.text()).not.toContain('내 여행')
    expect(w.text()).not.toContain('계정 설정')
    expect(w.text()).not.toContain('삭제 요청')
    await w
      .findAll('a')
      .find((a) => a.text() === '서비스 안내BETA')!
      .trigger('click')
    await vi.waitFor(() => expect(w.text()).toContain('관리로 돌아가기'))
    await w
      .findAll('button')
      .find((b) => b.text() === '관리로 돌아가기')!
      .trigger('click')
    await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('trip-manage'))
  })

  describe('멤버 할 일', () => {
    it('방장이 다른 멤버 줄을 누르면 이름 고치기와 내보내기가 뜬다', async () => {
      const w = await open()
      await openMember(w, '하람')
      expect(dialog(w).get('h2').text()).toBe('하람')
      expect(
        dialog(w)
          .findAll('button')
          .map((b) => b.text()),
      ).toEqual(['이름 고치기', '내보내기'])
    })

    it('내 줄을 누르면 이름 고치기와 방 나가기가 뜨고, 고치는 시트 제목은 방에서 쓸 내 이름이다', async () => {
      const w = await open()
      await openMember(w, '시온')
      expect(
        dialog(w)
          .findAll('button')
          .map((b) => b.text()),
      ).toEqual(['이름 고치기', '방 나가기'])
      await dialogButton(w, '이름 고치기').trigger('click')
      expect(dialog(w).get('h2').text()).toBe('방에서 쓸 내 이름')
    })
  })

  describe('이름 고치기', () => {
    it('NT88 앞뒤 공백을 지운 이름을 보내고, 토스트를 띄운 뒤 바뀐 이름을 보인다', async () => {
      const sent = recordRename()
      const renamed = mockTripHome('tokyoTrip_42')
      renamed.members[1]!.name = '하람2'
      homes(mockTripHome('tokyoTrip_42'), renamed)
      const w = await open()
      await openMember(w, '하람')
      await dialogButton(w, '이름 고치기').trigger('click')
      expect(dialog(w).get('h2').text()).toBe('하람 님 이름 고치기')
      expect(dialog(w).text()).toContain('이 여행방에서만 바뀌어요.')
      expect(dialog(w).get('input').element.value).toBe('하람')
      expect(dialog(w).text()).toContain('2/10')

      await typeName(w, ' 하람2 ')
      await dialogButton(w, '저장').trigger('click')
      await flushPromises()

      expect(sent).toEqual([{ memberId: '2', body: { name: '하람2' } }])
      expect(w.find('[role="dialog"]').exists()).toBe(false)
      expect(w.text()).toContain('이름을 바꿨어요.')
      expect(memberRow(w, '하람2')).toBeTruthy()
    })

    it('NT88 이 방의 다른 멤버 이름이면 보내지 않고 칸 아래에 알린다', async () => {
      const sent = recordRename()
      const w = await open()
      await openMember(w, '하람')
      await dialogButton(w, '이름 고치기').trigger('click')
      await typeName(w, '민지')
      expect(dialog(w).text()).toContain('이미 쓰고 있는 이름이에요')
      expect(dialog(w).get('input').attributes('aria-invalid')).toBe('true')
      expect(dialogButton(w, '저장').attributes('disabled')).toBeDefined()
      expect(sent).toEqual([])
    })

    it('비우거나 그대로면 저장을 누를 수 없다', async () => {
      const w = await open()
      await openMember(w, '하람')
      await dialogButton(w, '이름 고치기').trigger('click')
      expect(dialogButton(w, '저장').attributes('disabled')).toBeDefined()
      await typeName(w, '   ')
      expect(dialogButton(w, '저장').attributes('disabled')).toBeDefined()
    })

    it('NT88 서버가 이미 쓰는 이름이라고 하면(409) 시트를 두고 칸 아래에 알린다', async () => {
      recordRename(409, { code: 'MEMBER_NAME_DUPLICATE', message: '이미 쓰고 있는 이름이에요.' })
      const w = await open()
      await openMember(w, '하람')
      await dialogButton(w, '이름 고치기').trigger('click')
      await typeName(w, '새이름')
      await dialogButton(w, '저장').trigger('click')
      await flushPromises()
      expect(dialog(w).text()).toContain('이미 쓰고 있는 이름이에요')
      expect(dialogButton(w, '저장').attributes('disabled')).toBeDefined()
    })

    it.each([
      [403, 'FORBIDDEN', '다른 멤버 이름은 방장만 고칠 수 있어요.'],
      [404, 'NOT_FOUND', '멤버를 찾을 수 없어요.'],
    ] as const)(
      'NT88 권한이 바뀌었거나 멤버가 없으면(%i) 서버 문구를 띄우고 시트를 닫은 뒤 다시 불러온다',
      async (status, code, message) => {
        recordRename(status, { code, message })
        const calls = homes(mockTripHome('tokyoTrip_42'), asMember())
        const w = await open()
        await openMember(w, '하람')
        await dialogButton(w, '이름 고치기').trigger('click')
        await typeName(w, '새이름')
        await dialogButton(w, '저장').trigger('click')
        await flushPromises()
        expect(w.text()).toContain(message)
        expect(w.find('[role="dialog"]').exists()).toBe(false)
        expect(calls()).toBe(2)
        expect(memberRow(w, '민지').find('button').exists()).toBe(false)
      },
    )
  })

  describe('내보내기', () => {
    it('NT89 맡은 공용 짐 수와 함께 묻고, 내보내면 토스트를 띄우고 다시 불러온다', async () => {
      const sent = recordRemove()
      const removed = mockTripHome('tokyoTrip_42')
      removed.members.splice(1, 1)
      homes(mockTripHome('tokyoTrip_42'), removed)
      const w = await open()
      await openMember(w, '하람')
      await dialogButton(w, '내보내기').trigger('click')
      expect(dialog(w).get('h2').text()).toBe('하람 님을 내보낼까요?')
      expect(dialog(w).text()).toContain(
        "하람 님이 가져가기로 한 공용 짐 1개는 미정이 돼요. 지출과 정산 기록은 '나감'으로 남아요. 초대 링크는 새로 바뀌어서 지금 링크로는 다시 들어올 수 없어요.",
      )
      await dialogButton(w, '내보내기').trigger('click')
      await flushPromises()

      expect(sent).toEqual(['2'])
      expect(w.find('[role="dialog"]').exists()).toBe(false)
      expect(w.text()).toContain('하람 님을 내보냈어요.')
      expect(w.text()).toContain('멤버 3/6')
    })

    it('맡은 공용 짐이 없으면 짐 문장을 빼고 묻는다', async () => {
      const home = mockTripHome('tokyoTrip_42')
      home.sharedItems = home.sharedItems.map((item) =>
        item.assigneeMemberId === 4 ? { ...item, assigneeMemberId: null } : item,
      )
      homes(home)
      const w = await open()
      await openMember(w, '준호')
      await dialogButton(w, '내보내기').trigger('click')
      expect(dialog(w).text()).not.toContain('공용 짐')
      expect(dialog(w).text()).toContain("지출과 정산 기록은 '나감'으로 남아요.")
    })

    it('취소하면 보내지 않고 닫는다', async () => {
      const sent = recordRemove()
      const w = await open()
      await openMember(w, '하람')
      await dialogButton(w, '내보내기').trigger('click')
      await dialogButton(w, '취소').trigger('click')
      expect(sent).toEqual([])
      expect(w.find('[role="dialog"]').exists()).toBe(false)
    })

    it.each([
      [403, 'FORBIDDEN', '방장만 할 수 있어요.'],
      [404, 'NOT_FOUND', '멤버를 찾을 수 없어요.'],
    ] as const)(
      '방장이 바뀌었거나 이미 나갔으면(%i) 서버 문구를 띄우고 다시 불러온다',
      async (status, code, message) => {
        recordRemove(status, { code, message })
        const calls = homes(mockTripHome('tokyoTrip_42'))
        const w = await open()
        await openMember(w, '하람')
        await dialogButton(w, '내보내기').trigger('click')
        await dialogButton(w, '내보내기').trigger('click')
        await flushPromises()
        expect(w.text()).toContain(message)
        expect(w.find('[role="dialog"]').exists()).toBe(false)
        expect(calls()).toBe(2)
      },
    )

    it('자기 자신이라 내보낼 수 없으면(400) 시트를 닫고 서버 문구를 띄운다', async () => {
      recordRemove(400, {
        code: 'INVALID_INPUT',
        message: '나를 내보낼 수는 없어요. 방 나가기를 써 주세요.',
      })
      const w = await open()
      await openMember(w, '하람')
      await dialogButton(w, '내보내기').trigger('click')
      await dialogButton(w, '내보내기').trigger('click')
      await flushPromises()
      expect(w.find('[role="dialog"]').exists()).toBe(false)
      expect(w.text()).toContain('나를 내보낼 수는 없어요. 방 나가기를 써 주세요.')
    })
  })

  describe('내가 방에 없거나 로그인이 풀렸을 때', () => {
    it('내보내진 뒤 보낸 요청이 404 TRIP_NOT_FOUND면 시트를 닫고 사이트 입구로 간다', async () => {
      recordRename(404, { code: 'TRIP_NOT_FOUND', message: '여행방을 찾을 수 없어요.' })
      const w = await open()
      await openMember(w, '시온')
      await dialogButton(w, '이름 고치기').trigger('click')
      await typeName(w, '새이름')
      await dialogButton(w, '저장').trigger('click')
      await flushPromises()
      expect(w.find('[role="dialog"]').exists()).toBe(false)
      expect(w.text()).toContain('여행방을 찾을 수 없어요.')
      await vi.waitFor(() =>
        expect(router.currentRoute.value.path).not.toBe('/trips/tokyoTrip_42/manage'),
      )
    })

    it('로그인이 풀렸으면(401) 이 화면으로 돌아오게 로그인으로 보낸다', async () => {
      recordRemove(401, { code: 'UNAUTHENTICATED', message: '로그인이 필요해요.' })
      const w = await open()
      await openMember(w, '하람')
      await dialogButton(w, '내보내기').trigger('click')
      await dialogButton(w, '내보내기').trigger('click')
      await flushPromises()
      expect(goToLogin).toHaveBeenCalledWith('/trips/tokyoTrip_42/manage')
    })
  })

  it('NT88 멤버도 자기 이름은 고칠 수 있다', async () => {
    const sent = recordRename()
    homes(asMember())
    const w = await open()
    await openMember(w, '하람')
    await dialogButton(w, '이름 고치기').trigger('click')
    await typeName(w, '하람2')
    await dialogButton(w, '저장').trigger('click')
    await flushPromises()
    expect(sent).toEqual([{ memberId: '2', body: { name: '하람2' } }])
    expect(w.text()).toContain('이름을 바꿨어요.')
  })

  it('할 일 시트를 연 채 다시 불러와도 시트 아바타 색은 그 멤버 색이다(색은 글자로 드러나지 않아 클래스로 본다)', async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true })
    const w = await open()
    await openMember(w, '하람')
    await vi.advanceTimersByTimeAsync(5000)
    await flushPromises()
    expect(dialog(w).get('[aria-hidden="true"]').classes()).toContain('bg-member-2')
  })

  it('시트를 연 채 다시 불러오면 그 멤버의 바뀐 이름을 시트에 보인다', async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true })
    const renamed = mockTripHome('tokyoTrip_42')
    renamed.members[1]!.name = '하람2'
    homes(mockTripHome('tokyoTrip_42'), renamed)
    const w = await open()
    await openMember(w, '하람')
    await dialogButton(w, '내보내기').trigger('click')
    await vi.advanceTimersByTimeAsync(5000)
    await flushPromises()
    expect(dialog(w).get('h2').text()).toBe('하람2 님을 내보낼까요?')
  })

  it('내보낸 뒤 그 줄이 없어지면 남은 멤버 줄로 포커스를 옮긴다', async () => {
    recordRemove()
    const removed = mockTripHome('tokyoTrip_42')
    removed.members.splice(1, 1)
    homes(mockTripHome('tokyoTrip_42'), removed)
    const w = await open()
    await openMember(w, '하람')
    await dialogButton(w, '내보내기').trigger('click')
    await dialogButton(w, '내보내기').trigger('click')
    await flushPromises()
    expect(document.activeElement?.closest('main li')).not.toBeNull()
  })

  it('다른 기기에서 내보내져 다시 불러오기가 404 TRIP_NOT_FOUND면 토스트를 띄우고 사이트 입구로 간다', async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true })
    const w = await open()
    server.use(
      http.get('*/api/trips/:tripId', () =>
        HttpResponse.json(
          { code: 'TRIP_NOT_FOUND', message: '여행방을 찾을 수 없어요.' },
          { status: 404 },
        ),
      ),
    )
    await vi.advanceTimersByTimeAsync(5000)
    await flushPromises()
    expect(w.text()).toContain('여행방을 찾을 수 없어요.')
    await vi.waitFor(() =>
      expect(router.currentRoute.value.path).not.toBe('/trips/tokyoTrip_42/manage'),
    )
  })

  it('응답 전에 내보내기를 두 번 눌러도 한 번만 보낸다', async () => {
    const sent: string[] = []
    server.use(
      http.delete('*/api/trips/:tripId/members/:memberId', async ({ params }) => {
        sent.push(String(params.memberId))
        await delay(50)
        return new HttpResponse(null, { status: 204 })
      }),
    )
    const w = await open()
    await openMember(w, '하람')
    await dialogButton(w, '내보내기').trigger('click')
    const confirm = dialogButton(w, '내보내기')
    await confirm.trigger('click')
    await confirm.trigger('click')
    await vi.waitFor(() => expect(w.find('[role="dialog"]').exists()).toBe(false))
    expect(sent).toEqual(['2'])
  })
})
