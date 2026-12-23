import { afterEach, describe, expect, it } from 'vitest'
import { http, HttpResponse } from 'msw'
import { server } from '../../mocks/server'
import type { components } from '../schema'
import { api, ApiError, call, confirmationBlockers, itemConflictLatest, loginUrl } from '../client'

type ErrorResponse = components['schemas']['ErrorResponse']
type ItemConflictResponse = components['schemas']['ItemConflictResponse']
type ItemResponse = components['schemas']['ItemResponse']
type ConfirmIssue = components['schemas']['ConfirmIssue']

function setCookie(value: string) {
  document.cookie = value
}

afterEach(() => {
  document.cookie = 'XSRF-TOKEN=; expires=Thu, 01 Jan 1970 00:00:00 GMT; path=/'
})

describe('call', () => {
  it('정상 응답이면 본문을 돌려준다', async () => {
    await expect(call(api.GET('/me'))).resolves.toEqual({ lastTripId: null, email: null })
  })

  it('오류 응답이면 상태·code·message를 담은 ApiError를 던진다', async () => {
    server.use(
      http.get('*/api/me', () =>
        HttpResponse.json(
          { code: 'UNAUTHENTICATED', message: '로그인이 필요해요.' } satisfies ErrorResponse,
          { status: 401 },
        ),
      ),
    )
    const error = await call(api.GET('/me')).catch((e: unknown) => e)
    expect(error).toBeInstanceOf(ApiError)
    expect(error).toMatchObject({
      status: 401,
      code: 'UNAUTHENTICATED',
      message: '로그인이 필요해요.',
    })
  })

  it('409의 latest를 그대로 넘긴다', async () => {
    const latest: ItemResponse = {
      id: 2,
      category: 'SHARED',
      name: '멀티탭',
      quantity: 1,
      weightG: null,
      weightEstimated: false,
      location: null,
      checked: false,
      version: 3,
      visible: null,
      needsPurchase: false,
      assigneeMemberId: 7,
      purchaseExpense: null,
      catalogItem: null,
      conditions: null,
    }
    server.use(
      http.get('*/api/me', () =>
        HttpResponse.json(
          {
            code: 'ITEM_VERSION_CONFLICT',
            message: '다른 멤버가 먼저 바꿨어요.',
            latest,
          } satisfies ItemConflictResponse,
          { status: 409 },
        ),
      ),
    )
    const error = await call(api.GET('/me')).catch((e: unknown) => e)
    expect(error).toMatchObject({ status: 409, code: 'ITEM_VERSION_CONFLICT', latest })
  })

  it('본문이 오류 형식이 아니면 INTERNAL_ERROR와 다시 시도 안내를 준다', async () => {
    server.use(http.get('*/api/me', () => new HttpResponse('Bad Gateway', { status: 502 })))
    const error = await call(api.GET('/me')).catch((e: unknown) => e)
    expect(error).toMatchObject({
      status: 502,
      code: 'INTERNAL_ERROR',
      message: '잠시 후 다시 시도해 주세요.',
    })
  })

  it('네트워크가 끊기면 INTERNAL_ERROR와 다시 시도 안내를 준다', async () => {
    server.use(http.get('*/api/me', () => HttpResponse.error()))
    const error = await call(api.GET('/me')).catch((e: unknown) => e)
    expect(error).toMatchObject({
      status: 0,
      code: 'INTERNAL_ERROR',
      message: '잠시 후 다시 시도해 주세요.',
    })
  })
})

describe('CSRF 헤더', () => {
  it('바꾸는 요청에 XSRF-TOKEN 쿠키 값을 X-XSRF-TOKEN 헤더로 싣는다', async () => {
    setCookie('XSRF-TOKEN=abc%20123; path=/')
    let header: string | null = null
    server.use(
      http.post('*/api/trips/:tripId/visits', ({ request }) => {
        header = request.headers.get('X-XSRF-TOKEN')
        return new HttpResponse(null, { status: 204 })
      }),
    )
    await call(api.POST('/trips/{tripId}/visits', { params: { path: { tripId: 'firstTrip_01' } } }))
    expect(header).toBe('abc 123')
  })

  it('조회 요청에는 싣지 않는다', async () => {
    setCookie('XSRF-TOKEN=abc; path=/')
    let header: string | null = 'unset'
    server.use(
      http.get('*/api/me', ({ request }) => {
        header = request.headers.get('X-XSRF-TOKEN')
        return HttpResponse.json({ lastTripId: null })
      }),
    )
    await call(api.GET('/me'))
    expect(header).toBeNull()
  })
})

describe('loginUrl', () => {
  it('돌아올 경로를 redirect로 담은 카카오 로그인 주소를 만든다', () => {
    expect(loginUrl('/invites/abc?x=1')).toBe(
      '/api/auth/kakao/login?redirect=%2Finvites%2Fabc%3Fx%3D1',
    )
  })
})

describe('itemConflictLatest', () => {
  const latest = { id: 4, name: '고데기', version: 3 }

  it('짐 버전 충돌이면 최신 짐을 돌려준다', () => {
    const error = new ApiError(409, 'ITEM_VERSION_CONFLICT', '다른 멤버가 먼저 바꿨어요.', latest)
    expect(itemConflictLatest(error)).toBe(latest)
  })

  it('다른 오류이거나 최신 짐이 없으면 null이다', () => {
    expect(itemConflictLatest(new ApiError(409, 'ITEM_VERSION_CONFLICT', '충돌'))).toBeNull()
    expect(itemConflictLatest(new ApiError(404, 'ITEM_NOT_FOUND', '없음', latest))).toBeNull()
    expect(itemConflictLatest(new Error('x'))).toBeNull()
  })
})

describe('confirmationBlockers', () => {
  const latest = [{ type: 'LOCATION_REQUIRED', itemId: 3 }] satisfies ConfirmIssue[]

  it('확정이 막히면 막은 짐들을 돌려준다', () => {
    const error = new ApiError(409, 'CONFIRMATION_BLOCKED', '확인할 짐이 있어요.', latest)
    expect(confirmationBlockers(error)).toBe(latest)
  })

  it('다른 오류이거나 막은 짐이 없으면 빈 목록이다', () => {
    expect(confirmationBlockers(new ApiError(409, 'CONFIRMATION_BLOCKED', '막힘'))).toEqual([])
    expect(
      confirmationBlockers(new ApiError(409, 'ITEM_VERSION_CONFLICT', '충돌', latest)),
    ).toEqual([])
    expect(confirmationBlockers(new Error('x'))).toEqual([])
  })
})
