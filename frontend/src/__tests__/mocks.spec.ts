import { describe, expect, it } from 'vitest'
import { http, HttpResponse } from 'msw'
import { server } from '../mocks/server'
import type { components } from '../api/schema'

describe('API 모킹', () => {
  it('로그인한 사용자의 최근 여행방을 계약 형식으로 반환한다', async () => {
    const response = await fetch('http://localhost/api/me')
    expect(response.status).toBe(200)
    expect(await response.json()).toEqual({ lastTripId: null, email: null })
  })

  it('테스트마다 비로그인 응답으로 바꿀 수 있다', async () => {
    server.use(
      http.get('*/api/me', () =>
        HttpResponse.json(
          {
            code: 'UNAUTHENTICATED',
            message: '로그인이 필요해요.',
          } satisfies components['schemas']['ErrorResponse'],
          { status: 401 },
        ),
      ),
    )
    const response = await fetch('http://localhost/api/me')
    expect(response.status).toBe(401)
    expect(await response.json()).toMatchObject({ code: 'UNAUTHENTICATED' })
  })

  it('이전 테스트에서 변경한 응답은 다음 테스트에 남지 않는다', async () => {
    const response = await fetch('http://localhost/api/me')
    expect(response.status).toBe(200)
  })
})
