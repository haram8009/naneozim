import { afterEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import { delay, http, HttpResponse } from 'msw'
import type { components } from '@/api/schema'
import App from '@/App.vue'
import { createAppRouter } from '@/router'
import { server } from '@/mocks/server'
import { deferred } from '@/__tests__/deferred'
import { goToLogin } from '@/router/goToLogin'

type InviteMembersResponse = components['schemas']['InviteMembersResponse']
type JoinTripRequest = components['schemas']['JoinTripRequest']
type ErrorCode = components['schemas']['ErrorCode']
type ErrorResponse = components['schemas']['ErrorResponse']

vi.mock('@/router/goToLogin', () => ({ goToLogin: vi.fn<(path: string) => void>() }))

let wrapper: VueWrapper | undefined
afterEach(() => {
  wrapper?.unmount()
  vi.mocked(goToLogin).mockClear()
})

async function open() {
  const router = createAppRouter(createMemoryHistory())
  wrapper = mount(App, { global: { plugins: [createPinia(), router] }, attachTo: document.body })
  await router.push('/invites/abc/name')
  await router.isReady()
  await flushPromises()
  return { router, w: wrapper }
}

function membersRespond(members: Partial<InviteMembersResponse>) {
  server.use(
    http.get('*/api/invites/:token/members', () =>
      HttpResponse.json({
        memberNames: ['시온', '하람', '민지'],
        full: false,
        joinedTripId: null,
        ...members,
      } satisfies InviteMembersResponse),
    ),
  )
}

const fail = (status: number, code: ErrorCode, message: string) =>
  HttpResponse.json({ code, message } satisfies ErrorResponse, { status })

const nameInput = (w: VueWrapper) => w.get<HTMLInputElement>('input')
const submit = (w: VueWrapper) => w.findAll('button').find((b) => b.text() === '참여 완료')!

describe('이름 입력 (S3, Figma 1122:5444)', () => {
  it('NT09 여행 이름과 이미 참여한 사람을 보이고, 카카오 이름을 채우지 않는다', async () => {
    const { w } = await open()
    expect(w.text()).toContain('도쿄 여행에서')
    expect(w.text()).toContain('뭐라고 부를까요?')
    expect(w.text()).toContain('이미 참여한 사람')
    for (const name of ['시온', '하람', '민지']) expect(w.text()).toContain(name)
    expect(nameInput(w).element.value).toBe('')
    expect(w.text()).toContain('0/10')
    expect(w.text()).toContain('1~10자로 입력해 주세요.')
    expect(submit(w).attributes('disabled')).toBeDefined()
  })

  it('이름 칸은 안내 글과 글자 수를 설명으로 읽는다', async () => {
    const { w } = await open()
    const described = (nameInput(w).attributes('aria-describedby') ?? '')
      .split(' ')
      .map((id) => w.get(`#${id}`).text())
    expect(described).toEqual(['1~10자로 입력해 주세요.', '0/10'])
  })

  it('NT11 공백만 넣으면 참여할 수 없고, 10자보다 길게 넣을 수 없다', async () => {
    const { w } = await open()
    await nameInput(w).setValue('   ')
    expect(submit(w).attributes('disabled')).toBeDefined()
    expect(nameInput(w).attributes('maxlength')).toBe('10')
  })

  it('NT11 이미 있는 이름(" 민지 ")이면 이유를 보이고 참여할 수 없다 (Figma 1122:6435)', async () => {
    const { w } = await open()
    await nameInput(w).setValue(' 민지 ')
    expect(w.text()).toContain('이미 쓰고 있는 이름이에요')
    expect(w.text()).not.toContain('1~10자로 입력해 주세요.')
    expect(nameInput(w).attributes('aria-invalid')).toBe('true')
    expect(submit(w).attributes('disabled')).toBeDefined()
  })

  it('NT09 이름을 넣고 참여 완료를 누르면 앞뒤 공백을 지워 보내고 그 방 홈으로 간다', async () => {
    const bodies: JoinTripRequest[] = []
    let asked = 0
    server.use(
      http.post<{ token: string }, JoinTripRequest>(
        '*/api/invites/:token/join',
        async ({ request }) => {
          bodies.push(await request.json())
          return HttpResponse.json({ tripId: 'tokyoTrip_42', memberId: 5 }, { status: 201 })
        },
      ),
      http.get('*/api/trips/:tripId/me/initial-items', () => {
        asked += 1
        return HttpResponse.json({ pending: false, items: [] })
      }),
    )
    const { router, w } = await open()
    await nameInput(w).setValue(' 준호 ')
    await submit(w).trigger('click')
    await vi.waitFor(() => expect(router.currentRoute.value.fullPath).toBe('/trips/tokyoTrip_42'))
    expect(bodies).toEqual([{ name: '준호' }])
    // 참여 직후 홈이 고를 개인 짐을 묻는다(AI·T)
    await vi.waitFor(() => expect(asked).toBe(1))
  })

  it('보내는 동안은 참여 완료를 잠근다', async () => {
    server.use(http.post('*/api/invites/:token/join', () => delay('infinite')))
    const { w } = await open()
    await nameInput(w).setValue('준호')
    await submit(w).trigger('click')
    await flushPromises()
    expect(submit(w).attributes('disabled')).toBeDefined()
  })

  it('그 사이 같은 이름으로 누가 참여했으면 이유를 보이고 참여한 사람을 다시 불러온다', async () => {
    const { w } = await open()
    membersRespond({ memberNames: ['시온', '하람', '민지', '준호'] })
    server.use(
      http.post('*/api/invites/:token/join', () =>
        fail(409, 'MEMBER_NAME_DUPLICATE', '이미 쓰고 있는 이름이에요'),
      ),
    )
    await nameInput(w).setValue('준호')
    await submit(w).trigger('click')
    await flushPromises()
    expect(w.text()).toContain('이미 쓰고 있는 이름이에요')
    expect(w.findAll('li').some((li) => li.text().endsWith('준호'))).toBe(true)
  })

  it('NT13 그 사이 방이 가득 찼으면 인원 마감 미리보기로 간다', async () => {
    server.use(
      http.post('*/api/invites/:token/join', () => fail(409, 'TRIP_FULL', '인원이 가득 찼어요')),
    )
    const { router, w } = await open()
    await nameInput(w).setValue('준호')
    await submit(w).trigger('click')
    await vi.waitFor(() => expect(router.currentRoute.value.fullPath).toBe('/invites/abc'))
  })

  it('NT10 로그인하지 않고 돌아오면(카카오 로그인 취소) 카카오로 다시 보내지 않고 미리보기로 간다', async () => {
    server.use(
      http.get('*/api/invites/:token/members', () =>
        fail(401, 'UNAUTHENTICATED', '로그인이 필요해요.'),
      ),
    )
    const { router } = await open()
    await vi.waitFor(() => expect(router.currentRoute.value.fullPath).toBe('/invites/abc'))
    expect(goToLogin).not.toHaveBeenCalled()
  })

  it('NT12 이미 참여한 방이면 이름을 묻지 않고 그 방 홈으로 간다', async () => {
    membersRespond({ joinedTripId: 'tokyoTrip_42' })
    const { router } = await open()
    await vi.waitFor(() => expect(router.currentRoute.value.fullPath).toBe('/trips/tokyoTrip_42'))
  })

  it('가득 찬 방이면 인원 마감 미리보기로 간다', async () => {
    membersRespond({ full: true })
    const { router } = await open()
    await vi.waitFor(() => expect(router.currentRoute.value.fullPath).toBe('/invites/abc'))
  })

  it('열 수 없는 링크면 미리보기(열 수 없는 링크 화면)로 간다', async () => {
    server.use(
      http.get('*/api/invites/:token/members', () =>
        fail(404, 'INVITE_NOT_FOUND', '열 수 없는 초대 링크예요. 방장에게 새 링크를 요청하세요.'),
      ),
    )
    const { router } = await open()
    await vi.waitFor(() => expect(router.currentRoute.value.fullPath).toBe('/invites/abc'))
  })

  it('뒤로를 누르면 미리보기로 간다', async () => {
    const { router, w } = await open()
    await w.get('a[aria-label="뒤로"]').trigger('click')
    await vi.waitFor(() => expect(router.currentRoute.value.fullPath).toBe('/invites/abc'))
  })

  it('한글을 조합하는 중에 누른 Enter로는 보내지 않는다', async () => {
    const bodies: JoinTripRequest[] = []
    server.use(
      http.post<{ token: string }, JoinTripRequest>(
        '*/api/invites/:token/join',
        async ({ request }) => {
          bodies.push(await request.json())
          return HttpResponse.json({ tripId: 'tokyoTrip_42', memberId: 5 }, { status: 201 })
        },
      ),
    )
    const { w } = await open()
    await nameInput(w).setValue('준')
    await nameInput(w).trigger('keydown', { key: 'Enter', isComposing: true })
    await flushPromises()
    expect(bodies).toEqual([])
  })

  it('Enter를 누르면 참여 완료와 같이 보낸다', async () => {
    const { router, w } = await open()
    await nameInput(w).setValue('준호')
    await nameInput(w).trigger('keydown', { key: 'Enter' })
    await vi.waitFor(() => expect(router.currentRoute.value.fullPath).toBe('/trips/tokyoTrip_42'))
  })

  it('중복 뒤 참여한 사람을 다시 부를 때 링크가 닫혔으면 미리보기로 간다', async () => {
    const { router, w } = await open()
    server.use(
      http.post('*/api/invites/:token/join', () =>
        fail(409, 'MEMBER_NAME_DUPLICATE', '이미 쓰고 있는 이름이에요.'),
      ),
      http.get('*/api/invites/:token/members', () =>
        fail(404, 'INVITE_NOT_FOUND', '열 수 없는 초대 링크예요. 방장에게 새 링크를 요청하세요.'),
      ),
    )
    await nameInput(w).setValue('준호')
    await submit(w).trigger('click')
    await vi.waitFor(() => expect(router.currentRoute.value.fullPath).toBe('/invites/abc'))
  })

  it('참여할 때 로그인이 풀렸으면 이름 입력으로 돌아오게 카카오 로그인으로 보낸다', async () => {
    server.use(
      http.post('*/api/invites/:token/join', () =>
        fail(401, 'UNAUTHENTICATED', '로그인이 필요해요.'),
      ),
    )
    const { w } = await open()
    await nameInput(w).setValue('준호')
    await submit(w).trigger('click')
    await vi.waitFor(() => expect(goToLogin).toHaveBeenCalledWith('/invites/abc/name'))
  })

  it('참여할 때 링크가 닫혔으면 미리보기(열 수 없는 링크 화면)로 간다', async () => {
    server.use(
      http.post('*/api/invites/:token/join', () =>
        fail(404, 'INVITE_NOT_FOUND', '열 수 없는 초대 링크예요. 방장에게 새 링크를 요청하세요.'),
      ),
    )
    const { router, w } = await open()
    await nameInput(w).setValue('준호')
    await submit(w).trigger('click')
    await vi.waitFor(() => expect(router.currentRoute.value.fullPath).toBe('/invites/abc'))
  })

  it('이름 규칙에 맞지 않다고 하면 서버 문구를 토스트로 띄운다', async () => {
    server.use(
      http.post('*/api/invites/:token/join', () =>
        fail(400, 'INVALID_INPUT', '이름은 1~10자로 입력해 주세요.'),
      ),
    )
    const { w } = await open()
    await nameInput(w).setValue('준호')
    await submit(w).trigger('click')
    await vi.waitFor(() => expect(w.text()).toContain('이름은 1~10자로 입력해 주세요.'))
  })

  it('NT11 입력 칸 제한을 넘겨 11자가 들어와도 참여할 수 없다', async () => {
    const { w } = await open()
    await nameInput(w).setValue('가나다라마바사아자차카')
    expect(w.text()).toContain('11/10')
    expect(submit(w).attributes('disabled')).toBeDefined()
  })

  it('처음 불러오다 서버 오류가 나면 서버 문구를 토스트로 띄운다', async () => {
    server.use(
      http.get('*/api/invites/:token/members', () =>
        fail(500, 'INTERNAL_ERROR', '잠시 후 다시 시도해 주세요.'),
      ),
    )
    const { w } = await open()
    await vi.waitFor(() => expect(w.text()).toContain('잠시 후 다시 시도해 주세요.'))
  })

  it('미리보기를 못 불러왔으면 멤버 응답이 이미 참여라도 홈으로 가지 않는다', async () => {
    membersRespond({ joinedTripId: 'tokyoTrip_42' })
    server.use(
      http.get('*/api/invites/:token', async () => {
        return fail(500, 'INTERNAL_ERROR', '잠시 후 다시 시도해 주세요.')
      }),
      http.get('*/api/invites/:token/members', async () => {
        await delay(50)
        return HttpResponse.json({
          memberNames: ['시온'],
          full: false,
          joinedTripId: 'tokyoTrip_42',
        } satisfies InviteMembersResponse)
      }),
    )
    const { router } = await open()
    await new Promise((resolve) => setTimeout(resolve, 150))
    await flushPromises()
    expect(router.currentRoute.value.fullPath).toBe('/invites/abc/name')
  })

  it('중복 뒤 참여한 사람을 다시 부르다 그 밖의 오류가 나면 토스트로 알린다', async () => {
    const { w } = await open()
    server.use(
      http.post('*/api/invites/:token/join', () =>
        fail(409, 'MEMBER_NAME_DUPLICATE', '이미 쓰고 있는 이름이에요.'),
      ),
      http.get('*/api/invites/:token/members', () =>
        fail(500, 'INTERNAL_ERROR', '잠시 후 다시 시도해 주세요.'),
      ),
    )
    await nameInput(w).setValue('준호')
    await submit(w).trigger('click')
    await vi.waitFor(() => expect(w.text()).toContain('잠시 후 다시 시도해 주세요.'))
    expect(w.text()).toContain('이미 쓰고 있는 이름이에요')
  })

  /** 참여 응답을 붙잡아 두고 그 사이 떠난 뒤 응답을 보낸다. `returning`이면 돌아와 새 이름을 적는다. */
  async function leaveWhileJoining(to: string, response: () => Response, returning = false) {
    const requested = deferred()
    const respond = deferred()
    server.use(
      http.post('*/api/invites/:token/join', async () => {
        requested.resolve()
        await respond.promise
        return response()
      }),
    )
    const { router, w } = await open()
    await nameInput(w).setValue('준호')
    await submit(w).trigger('click')
    await requested.promise
    await router.push(to)
    await flushPromises()
    if (returning) {
      await router.push('/invites/abc/name')
      await flushPromises()
      await nameInput(w).setValue('준서')
    }
    respond.resolve()
    return { router, w }
  }

  describe.each([
    { status: 409, code: 'TRIP_FULL', message: '인원이 가득 찼어요' },
    { status: 404, code: 'INVITE_NOT_FOUND', message: '열 수 없는 초대 링크예요.' },
    { status: 409, code: 'MEMBER_NAME_DUPLICATE', message: '이미 쓰고 있는 이름이에요.' },
  ] as const)('참여하는 동안 떠난 뒤 $code', ({ status, code, message }) => {
    it.each(['/trips', '/trips/osakaTrip_42', '/invites/abc', '/invites/def/name'])(
      '%s에 머무르고 서버 문구를 토스트로 알린다',
      async (to) => {
        const { router, w } = await leaveWhileJoining(to, () => fail(status, code, message))
        await vi.waitFor(() => expect(w.get('[role="status"]').text()).toBe(message))
        await new Promise((resolve) => setTimeout(resolve, 50))
        expect(router.currentRoute.value.fullPath).toBe(to)
      },
    )

    it.each(['/invites/abc', '/invites/def/name'])(
      '%s에 갔다 돌아왔으면 적던 화면에 머무르고 토스트로 알린다',
      async (via) => {
        const { router, w } = await leaveWhileJoining(via, () => fail(status, code, message), true)
        await vi.waitFor(() => expect(w.get('[role="status"]').text()).toBe(message))
        await new Promise((resolve) => setTimeout(resolve, 50))
        expect(router.currentRoute.value.fullPath).toBe('/invites/abc/name')
        expect(nameInput(w).element.value).toBe('준서')
      },
    )
  })

  it('중복 뒤 참여한 사람을 다시 부르는 동안 떠나면 그 화면에 머무른다', async () => {
    const requested = deferred()
    const respond = deferred()
    const { router, w } = await open()
    server.use(
      http.post('*/api/invites/:token/join', () =>
        fail(409, 'MEMBER_NAME_DUPLICATE', '이미 쓰고 있는 이름이에요.'),
      ),
      http.get('*/api/invites/:token/members', async () => {
        requested.resolve()
        await respond.promise
        return fail(404, 'INVITE_NOT_FOUND', '열 수 없는 초대 링크예요.')
      }),
    )
    await nameInput(w).setValue('준호')
    await submit(w).trigger('click')
    await requested.promise
    await router.push('/trips')
    respond.resolve()
    await new Promise((resolve) => setTimeout(resolve, 50))
    expect(router.currentRoute.value.fullPath).toBe('/trips')
  })

  it.each([
    { how: '떠나도', to: '/trips', returning: false },
    { how: '떠났다 돌아와도', to: '/invites/abc', returning: true },
  ])('참여하는 동안 $how 참여에 성공하면 참여한 방으로 간다', async ({ to, returning }) => {
    const joined = {
      tripId: 'tokyoTrip_42',
      memberId: 5,
      betaCohort: 'REAL',
    } satisfies components['schemas']['JoinTripResponse']
    const { router } = await leaveWhileJoining(
      to,
      () => HttpResponse.json(joined, { status: 201 }),
      returning,
    )
    await vi.waitFor(() => expect(router.currentRoute.value.fullPath).toBe('/trips/tokyoTrip_42'))
  })
})
