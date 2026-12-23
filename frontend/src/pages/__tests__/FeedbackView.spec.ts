import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createWebHistory } from 'vue-router'
import { delay, http, HttpResponse } from 'msw'
import type { components } from '@/api/schema'
import App from '@/App.vue'
import { server } from '@/mocks/server'
import { createAppRouter } from '@/router'
import { goToLogin } from '@/router/goToLogin'

vi.mock('@/router/goToLogin', () => ({ goToLogin: vi.fn<(path: string) => void>() }))

type Body = components['schemas']['CreateFeedbackRequest']
type ErrorCode = components['schemas']['ErrorCode']

const MY_INFO = '/trips/tokyoTrip_42/my-info'
const TEXT = '짐을 저장하고 돌아오면 목록이 맨 위로 올라가요.'
let wrapper: VueWrapper | undefined

beforeEach(() => sessionStorage.clear())
afterEach(() => {
  wrapper?.unmount()
  vi.mocked(goToLogin).mockClear()
})

/** `from`에서 의견 보내기로 들어온다. */
async function open(from = MY_INFO) {
  wrapper?.unmount()
  const router = createAppRouter(createWebHistory())
  wrapper = mount(App, { global: { plugins: [createPinia(), router] }, attachTo: document.body })
  await router.push(from)
  await router.isReady()
  await flushPromises()
  await router.push('/feedback')
  await vi.waitFor(() => expect(wrapper!.get('h1').text()).toBe('의견 보내기'))
  await flushPromises()
  return { router, w: wrapper }
}

const error = (status: number, code: ErrorCode, message = '잠시 후 다시 시도해 주세요.') =>
  HttpResponse.json({ code, message } satisfies components['schemas']['ErrorResponse'], { status })

/** 보낸 것을 모으고, 차례대로 답한다. 마지막 답은 계속 쓴다. */
function feedback(...replies: (() => Response)[]) {
  const sent: { key: string | null; body: Body }[] = []
  server.use(
    http.post<never, Body>('*/api/feedback', async ({ request }) => {
      sent.push({ key: request.headers.get('Idempotency-Key'), body: await request.json() })
      return replies[Math.min(sent.length, replies.length) - 1]!()
    }),
  )
  return sent
}
const saved = () =>
  HttpResponse.json({ id: 1 } satisfies components['schemas']['FeedbackResponse'], { status: 201 })

const button = (w: VueWrapper, text: string) => w.findAll('button').find((b) => b.text() === text)!

async function write(w: VueWrapper, category = 'INCONVENIENCE', text = TEXT) {
  await w.get(`input[value="${category}"]`).setValue()
  await w.get('textarea').setValue(text)
}

describe('의견 보내기 (#342, Figma 1414:31151)', () => {
  it('종류와 내용을 모두 채워야 보낼 수 있다', async () => {
    const { w } = await open()
    expect(w.findAll('fieldset label').map((l) => l.text())).toEqual([
      '오류',
      '불편',
      '제안',
      '좋았던 점',
    ])
    expect(button(w, '보내기').attributes('disabled')).toBeDefined()
    await write(w, 'BUG', '   ')
    expect(button(w, '보내기').attributes('disabled')).toBeDefined()
    await w.get('textarea').setValue(TEXT)
    expect(w.text()).toContain('27/1000')
    expect(button(w, '보내기').attributes('disabled')).toBeUndefined()
  })

  it('화면 이름과 버전만 함께 보내고, 온 화면으로 돌아가 알리고 쓴 내용을 비운다', async () => {
    const sent = feedback(saved)
    const { router, w } = await open()
    await write(w, 'INCONVENIENCE', `  ${TEXT}  `)
    await button(w, '보내기').trigger('click')
    await vi.waitFor(() => expect(router.currentRoute.value.path).toBe(MY_INFO))
    expect(sent).toHaveLength(1)
    expect(sent[0]!.body).toEqual({
      category: 'INCONVENIENCE',
      text: TEXT,
      screen: 'my-info',
      version: 'dev',
    })
    expect(JSON.stringify(sent[0]!.body)).not.toContain('tokyoTrip_42')
    expect(w.text()).toContain('의견을 보냈어요. 고마워요.')

    const again = await open()
    expect(again.w.get('textarea').element.value).toBe('')
    expect(again.w.find('input:checked').exists()).toBe(false)
  })

  it('초대 화면에서 왔어도 초대 토큰은 보내지 않는다', async () => {
    const sent = feedback(saved)
    const { w } = await open('/invites/secret-token')
    await write(w)
    await button(w, '보내기').trigger('click')
    await vi.waitFor(() => expect(sent).toHaveLength(1))
    expect(sent[0]!.body.screen).toBe('invite-preview')
    expect(JSON.stringify(sent[0]!.body)).not.toContain('secret-token')
  })

  it('보내는 동안 여러 번 눌러도 한 번만 보낸다', async () => {
    const sent: string[] = []
    server.use(
      http.post('*/api/feedback', async () => {
        sent.push('')
        await delay(30)
        return saved()
      }),
    )
    const { w } = await open()
    await write(w)
    const send = button(w, '보내기')
    await Promise.all([send.trigger('click'), send.trigger('click'), send.trigger('click')])
    await vi.waitFor(() => expect(w.text()).toContain('의견을 보냈어요'))
    expect(sent).toHaveLength(1)
  })

  it('실패하면 쓴 내용을 두고, 다시 보내면 같은 멱등키를 쓴다', async () => {
    const sent = feedback(() => error(500, 'INTERNAL_ERROR'), saved)
    const { w } = await open()
    await write(w)
    await button(w, '보내기').trigger('click')
    await vi.waitFor(() =>
      expect(w.get('[role="alert"]').text()).toBe('보내지 못했어요. 쓴 내용은 그대로 있어요.'),
    )
    expect(w.get('textarea').element.value).toBe(TEXT)
    await button(w, '다시 보내기').trigger('click')
    await vi.waitFor(() => expect(sent).toHaveLength(2))
    expect(sent[0]!.key).toMatch(/^[0-9a-f-]{36}$/)
    expect(sent[1]!.key).toBe(sent[0]!.key)
  })

  it('오류 신고 응답이 끊겨도 같은 키로 다시 보내고 200을 받으면 초안을 지운다', async () => {
    const sent = feedback(
      () => HttpResponse.error(),
      () =>
        HttpResponse.json({ id: 1 } satisfies components['schemas']['FeedbackResponse'], {
          status: 200,
        }),
    )
    const { router, w } = await open(
      '/trips/tokyoTrip_42/my-items?photo=private-image&row=private-name',
    )
    await write(w, 'BUG', TEXT)
    await button(w, '보내기').trigger('click')
    await vi.waitFor(() => expect(w.find('[role="alert"]').exists()).toBe(true))
    await button(w, '다시 보내기').trigger('click')
    await vi.waitFor(() =>
      expect(router.currentRoute.value.path).toBe('/trips/tokyoTrip_42/my-items'),
    )
    expect(sent).toHaveLength(2)
    expect(sent[0]!.key).toBeTruthy()
    expect(sent[0]!.body).toEqual({
      category: 'BUG',
      text: TEXT,
      screen: 'my-items',
      version: 'dev',
    })
    expect(sent[1]).toEqual(sent[0])
    const again = await open()
    expect(again.w.get('textarea').element.value).toBe('')
    expect(again.w.find('input:checked').exists()).toBe(false)
  })

  it('실패한 뒤 화면을 나갔다 와도 내용과 멱등키가 남는다', async () => {
    const sent = feedback(() => error(500, 'INTERNAL_ERROR'), saved)
    const first = await open()
    await write(first.w)
    await button(first.w, '보내기').trigger('click')
    await vi.waitFor(() => expect(first.w.find('[role="alert"]').exists()).toBe(true))

    const { w } = await open()
    expect(w.get('textarea').element.value).toBe(TEXT)
    await button(w, '보내기').trigger('click')
    await vi.waitFor(() => expect(sent).toHaveLength(2))
    expect(sent[1]!.key).toBe(sent[0]!.key)
  })

  it('실패한 뒤 내용을 고치면 새 멱등키로 보내 고친 내용이 저장된다', async () => {
    const sent = feedback(() => error(500, 'INTERNAL_ERROR'), saved)
    const { w } = await open()
    await write(w)
    await button(w, '보내기').trigger('click')
    await vi.waitFor(() => expect(w.find('[role="alert"]').exists()).toBe(true))
    await w.get('textarea').setValue('고친 내용')
    await button(w, '다시 보내기').trigger('click')
    await vi.waitFor(() => expect(sent).toHaveLength(2))
    expect(sent[1]!.key).not.toBe(sent[0]!.key)
  })

  it.each([
    ['저장', saved, '의견을 보냈어요. 고마워요.', ''],
    ['로그인 끝남', () => error(401, 'UNAUTHENTICATED'), '의견을 보내지 못했어요.', TEXT],
    ['실패', () => error(500, 'INTERNAL_ERROR'), '의견을 보내지 못했어요.', TEXT],
  ])(
    '보내는 중에 닫으면 늦게 온 응답(%s)이 화면을 옮기지 않고 알리기만 한다',
    async (_name, reply, message, left) => {
      let answer!: () => void
      const waiting = new Promise<void>((resolve) => (answer = resolve))
      server.use(
        http.post('*/api/feedback', async () => {
          await waiting
          return reply()
        }),
      )
      const { router, w } = await open()
      await write(w)
      await button(w, '보내기').trigger('click')
      await w.get('[aria-label="닫기"]').trigger('click')
      await vi.waitFor(() => expect(router.currentRoute.value.path).toBe(MY_INFO))
      const back = vi.spyOn(router, 'back')
      const replace = vi.spyOn(router, 'replace')
      answer()
      await vi.waitFor(() => expect(w.text()).toContain(message))
      expect(back).not.toHaveBeenCalled()
      expect(replace).not.toHaveBeenCalled()
      expect(goToLogin).not.toHaveBeenCalled()
      expect((await open()).w.get('textarea').element.value).toBe(left)
    },
  )

  it('보내는 동안은 종류와 내용을 고칠 수 없다', async () => {
    server.use(http.post('*/api/feedback', () => delay('infinite')))
    const { w } = await open()
    await write(w)
    expect(w.get('form main').attributes('inert')).not.toBe('true')
    await button(w, '보내기').trigger('click')
    expect(w.get('form main').attributes('inert')).toBe('true')
  })

  it('서버가 입력을 거부하면(400) 이유를 그대로 보인다', async () => {
    feedback(() => error(400, 'INVALID_INPUT', '입력값을 확인해 주세요.'))
    const { w } = await open()
    await write(w)
    await button(w, '보내기').trigger('click')
    await vi.waitFor(() => expect(w.get('[role="alert"]').text()).toBe('입력값을 확인해 주세요.'))
  })

  it('이미 저장된 의견이면(200) 보낸 것으로 알린다', async () => {
    feedback(() => HttpResponse.json({ id: 1 }))
    const { w } = await open()
    await write(w)
    await button(w, '보내기').trigger('click')
    await vi.waitFor(() => expect(w.text()).toContain('의견을 보냈어요. 고마워요.'))
  })

  it('로그인하지 않았으면 쓰는 칸 대신 문의 메일을 보인다', async () => {
    server.use(http.get('*/api/me', () => error(401, 'UNAUTHENTICATED')))
    const { w } = await open('/privacy')
    await vi.waitFor(() => expect(w.text()).toContain('로그인하면 여기서 바로 보낼 수 있어요'))
    expect(w.find('textarea').exists()).toBe(false)
    expect(w.get('main a').attributes('href')).toBe('mailto:haram8009@gmail.com')
  })

  it('쓰는 사이 로그인이 끝났으면 내용을 두고 로그인으로 보낸다', async () => {
    feedback(() => error(401, 'UNAUTHENTICATED'))
    const { w } = await open()
    await write(w)
    await button(w, '보내기').trigger('click')
    await vi.waitFor(() => expect(goToLogin).toHaveBeenCalledWith('/feedback'))
    expect((await open()).w.get('textarea').element.value).toBe(TEXT)
  })

  it('내 정보에서 열고 닫으면 같은 줄로 포커스가 돌아온다', async () => {
    const { router, w } = await open()
    await w.get('[aria-label="닫기"]').trigger('click')
    await vi.waitFor(() => expect(router.currentRoute.value.path).toBe(MY_INFO))
    await vi.waitFor(() => expect(document.activeElement?.textContent?.trim()).toBe('의견 보내기'))
  })

  it('접속 오류 화면에서 의견 보내기를 연다', async () => {
    server.use(http.get('*/api/me', () => error(500, 'INTERNAL_ERROR')))
    const router = createAppRouter(createWebHistory())
    wrapper = mount(App, { global: { plugins: [createPinia(), router] }, attachTo: document.body })
    await router.push('/')
    await vi.waitFor(() => expect(router.currentRoute.value.path).toBe('/entry-error'))
    await flushPromises()
    await wrapper
      .findAll('a')
      .find((a) => a.text() === '의견 보내기')!
      .trigger('click')
    await vi.waitFor(() => expect(wrapper!.find('textarea').exists()).toBe(true))
  })
})
