import { afterEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import { http, HttpResponse } from 'msw'
import App from '@/App.vue'
import type { components } from '@/api/schema'
import { deferred } from '@/__tests__/deferred'
import { mockMyItems } from '@/mocks/handlers'
import { server } from '@/mocks/server'
import { createAppRouter } from '@/router'

type Schemas = components['schemas']

let wrapper: VueWrapper | undefined
let router: ReturnType<typeof createAppRouter>
afterEach(() => wrapper?.unmount())

const TOKYO = '/trips/tokyoTrip_42'
const OSAKA = '/trips/osakaTrip_42'
const GONE = '여행방을 찾을 수 없어요.'

const fails = (status: number, code: Schemas['ErrorCode'], message: string) =>
  HttpResponse.json({ code, message } satisfies Schemas['ErrorResponse'], { status })

async function go(path: string) {
  await router.push(path)
  await flushPromises()
}
async function open(path: string) {
  router = createAppRouter(createMemoryHistory())
  wrapper = mount(App, { global: { plugins: [createPinia(), router] }, attachTo: document.body })
  await go(path)
  return wrapper
}

/** 글자나 이름이 `text`로 시작하는 버튼. 시트가 열려 있으면 시트에서 찾는다. */
async function press(w: VueWrapper, text: string) {
  const dialog = w.find('[role="dialog"]')
  const found = (dialog.exists() ? dialog : w)
    .findAll('button')
    .find((b) => (b.attributes('aria-label') ?? b.text().trim()).startsWith(text))
  if (!found) throw new Error(`'${text}' 버튼이 없다`)
  await found.trigger('click')
}
const row = (w: VueWrapper, name: string) =>
  w.findAll('main li').find((li) => li.text().includes(name))!
const check = (w: VueWrapper, name: string) =>
  w.get(`input[type="checkbox"][aria-label="${name}"]`).setValue(true)

/** 내 짐의 보조배터리를 위탁 금지로 둔다. `confirmed`면 확정한 목록이다. */
function myItems({ confirmed = false } = {}) {
  const body: Schemas['MyItemsResponse'] = mockMyItems()
  const battery = body.items[5]!
  battery.item.location = 'CHECKED'
  battery.carriage!.CHECKED.result = 'FORBIDDEN'
  body.confirmedAt = confirmed ? '2026-12-13T09:00:00Z' : null
  body.confirmBlockers = []
  body.confirmWarnings = []
  return body
}

const BATTERY = '보조배터리 10000mAh'
const HOME = TOKYO
const MINE = `${TOKYO}/my-items`
const INFO = `${TOKYO}/menu/info`
const trip = '*/api/trips/:tripId'

const actions: {
  what: string
  from: string
  method: 'get' | 'post' | 'patch' | 'delete'
  url: string
  /** 이 응답이 온 뒤의 요청부터 붙잡는다. */
  before?: () => Response
  confirmed?: boolean
  act: (w: VueWrapper) => Promise<void>
}[] = [
  {
    what: '홈의 담당자 정하기',
    from: HOME,
    method: 'post',
    url: `${trip}/items/:itemId/assignee`,
    act: async (w) => {
      await press(w, '멀티탭 가져갈 사람 정하기')
      const label = w.findAll('[role="dialog"] label').find((l) => l.text().includes('민지'))!
      await label.get('input').setValue(true)
      await press(w, '확인')
    },
  },
  {
    what: '홈의 초대',
    from: HOME,
    method: 'get',
    url: `${trip}/invite`,
    before: () => fails(500, 'INTERNAL_ERROR', '잠시 후 다시 시도해 주세요.'),
    act: (w) => press(w, '초대'),
  },
  {
    what: '홈의 공용 짐 체크',
    from: HOME,
    method: 'post',
    url: `${trip}/items/:itemId/check`,
    act: (w) => check(w, '멀티탭'),
  },
  {
    what: '내 짐 체크',
    from: MINE,
    method: 'post',
    url: `${trip}/items/:itemId/check`,
    act: (w) => check(w, BATTERY),
  },
  {
    what: '목록 확정',
    from: MINE,
    method: 'post',
    url: `${trip}/me/confirmation`,
    act: (w) => press(w, '목록 확정'),
  },
  {
    what: '확정 취소',
    from: MINE,
    method: 'delete',
    url: `${trip}/me/confirmation`,
    confirmed: true,
    act: (w) => press(w, '확정 취소'),
  },
  {
    what: '기내로 옮기기',
    from: MINE,
    method: 'patch',
    url: `${trip}/items/:itemId`,
    act: (w) => row(w, BATTERY).get('button').trigger('click'),
  },
  {
    what: '멤버 이름 고치기',
    from: INFO,
    method: 'patch',
    url: `${trip}/members/:memberId`,
    act: async (w) => {
      await row(w, '하람').get('button').trigger('click')
      await press(w, '이름 고치기')
      await w.get('[role="dialog"] input').setValue('하람이')
      await press(w, '저장')
    },
  },
  {
    what: '멤버 내보내기',
    from: INFO,
    method: 'delete',
    url: `${trip}/members/:memberId`,
    act: async (w) => {
      await row(w, '하람').get('button').trigger('click')
      await press(w, '내보내기')
      await press(w, '내보내기')
    },
  },
]

const gone = () => fails(404, 'TRIP_NOT_FOUND', GONE)
/** 동작을 누르고 요청이 나갈 때까지 기다린다. `release`하면 `reply`로 답한다. */
async function start(
  { from, method, url, before, confirmed, act }: (typeof actions)[number],
  reply: () => Response = gone,
) {
  const requested = deferred()
  const respond = deferred()
  let skipped = !before
  server.use(
    http.get(`${trip}/me/items`, () => HttpResponse.json(myItems({ confirmed }))),
    http[method](url, async ({ params }) => {
      if (params.tripId !== 'tokyoTrip_42') return
      if (!skipped) {
        skipped = true
        return before!()
      }
      requested.resolve()
      await respond.promise
      return reply()
    }),
  )
  const w = await open(from)
  await act(w)
  await requested.promise
  return { w, release: respond.resolve }
}

const toast = (w: VueWrapper) => w.get('[role="status"]').text()
/** 늦게 옮기는 것도 잡는다. */
const settle = async () => {
  await new Promise((resolve) => setTimeout(resolve, 50))
  await flushPromises()
}

describe.each(actions)('$what 중 없는 여행방(404)이 오면', (action) => {
  // 같은 화면을 다시 쓰는 다른 방, 다른 화면, 여행방 밖
  it.each([action.from.replace(TOKYO, OSAKA), `${OSAKA}/expenses`, '/account'])(
    '%s로 떠난 뒤에는 그 화면에 머무르고 서버 문구만 알린다',
    async (to) => {
      const { w, release } = await start(action)
      await go(to)
      const focused = w.get('a[href]').element as HTMLElement
      focused.focus()
      release()
      await vi.waitFor(() => expect(toast(w)).toBe(GONE))
      await settle()
      expect(document.activeElement).toBe(focused)
      expect(router.currentRoute.value.fullPath).toBe(to)
    },
  )

  it('떠나지 않았으면 서버 문구를 띄우고 내 여행으로 간다', async () => {
    const { w, release } = await start(action)
    release()
    await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('trips'))
    expect(toast(w)).toBe(GONE)
  })
})

describe('여행방 밖으로 떠난 뒤 응답이 오면', () => {
  const MISSING = '짐을 찾을 수 없어요.'
  it.each(
    actions
      .filter(({ what }) => what !== '홈의 초대')
      .flatMap((action) => [
        { ...action, result: '성공해도', reply: () => HttpResponse.json({}) },
        {
          ...action,
          result: '다시 부르는 오류여도',
          reply: () => fails(404, 'ITEM_NOT_FOUND', MISSING),
        },
      ]),
  )('$what · $result 내려간 화면의 방을 다시 부르지 않고 머무른다', async (action) => {
    const asked: string[] = []
    const lost = ({ request }: { request: Request }) => {
      asked.push(new URL(request.url).pathname)
      return gone()
    }
    const { release } = await start(action, action.reply)
    server.use(http.get(trip, lost), http.get(`${trip}/me/items`, lost))
    await go('/account')
    release()
    await settle()
    expect(asked).toEqual([])
    expect(router.currentRoute.value.fullPath).toBe('/account')
  })
})

it.each([`${OSAKA}/expenses`, '/account'])(
  '짐 수정에서 반입 규정을 여는 중 %s로 떠난 뒤 없는 여행방(404)이 와도 머무른다',
  async (to) => {
    const { release } = await start({
      what: '',
      from: `${MINE}/201`,
      method: 'get',
      url: trip,
      act: async (w) => {
        await vi.waitFor(() => expect(w.text()).toContain('관련 규정 보기'))
        await press(w, '관련 규정 보기')
      },
    })
    await go(to)
    release()
    await settle()
    expect(router.currentRoute.value.fullPath).toBe(to)
  },
)
