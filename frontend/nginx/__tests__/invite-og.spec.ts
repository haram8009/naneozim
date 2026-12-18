import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { components } from '@/api/schema'
import { formatTripDates } from '@/utils/format'
// njs 모듈(frontend/nginx.conf). 타입 검사 밖이라 쓰는 모양만 여기서 적는다
// @ts-expect-error JS 모듈이라 선언 파일이 없다
import inviteOg from '../invite-og.js'

// 명세의 미리보기 응답 모양을 따른다. 필드 이름이 바뀌면 여기서 타입 오류가 난다
type Preview = Pick<
  components['schemas']['InvitePreviewResponse'],
  'destination' | 'startDate' | 'endDate'
>
const fill = inviteOg.fill as (html: string, preview: Preview) => string

const indexHtml = readFileSync(resolve(__dirname, '../../index.html'), 'utf8')

// 컨테이너 안의 index.html 대신 저장소의 것을 읽게 한다
vi.mock('fs', async (importOriginal) => {
  const actual = await importOriginal<typeof import('fs')>()
  const readFileSync = (path: string, encoding: BufferEncoding) =>
    actual.readFileSync(
      path === '/usr/share/nginx/html/index.html' ? resolve(__dirname, '../../index.html') : path,
      encoding,
    )
  return { ...actual, default: { ...actual, readFileSync }, readFileSync }
})
const tokyo: Preview = { destination: '도쿄', startDate: '2026-12-20', endDate: '2026-12-23' }

function meta(html: string, property: string) {
  const match = html.match(new RegExp(`<meta property="${property}" content="([^"]*)" />`))
  return match?.[1]
}

describe('초대 링크 미리보기 카드 (#218)', () => {
  it('제목에 목적지와 날짜를, 설명에 초대 한 줄을 채운다', () => {
    const html = fill(indexHtml, tokyo)

    expect(meta(html, 'og:title')).toBe('도쿄 여행 · 12월 20일 – 23일')
    expect(meta(html, 'og:description')).toBe('나눠, 짐!에서 함께 짐을 준비해요')
  })

  it.each([
    ['2026-12-20', '2026-12-23'],
    ['2026-12-30', '2027-01-02'],
    ['2026-12-20', '2026-12-20'],
  ])('날짜는 공유 창 문구와 같은 형식이다 (%s ~ %s)', (startDate, endDate) => {
    const html = fill(indexHtml, { destination: '도쿄', startDate, endDate })

    expect(meta(html, 'og:title')).toBe(`도쿄 여행 · ${formatTripDates(startDate, endDate)}`)
  })

  it('목적지의 HTML 특수 문자를 이스케이프한다', () => {
    const html = fill(indexHtml, { ...tokyo, destination: '"><script>&\'' })

    expect(meta(html, 'og:title')).toBe(
      '&quot;&gt;&lt;script&gt;&amp;&#39; 여행 · 12월 20일 – 23일',
    )
    expect(html).not.toContain('<script>&')
  })

  it('다른 태그와 이미지 주소 자리(__ORIGIN__)는 그대로 둔다', () => {
    const html = fill(indexHtml, tokyo)

    expect(html.replace(/<meta property="og:(title|description)" content="[^"]*" \/>/g, '')).toBe(
      indexHtml.replace(/<meta property="og:(title|description)" content="[^"]*" \/>/g, ''),
    )
    expect(meta(html, 'og:image')).toBe('__ORIGIN__/og-image.png')
  })
})

describe('초대 링크 미리보기 응답 (#218)', () => {
  type Reply = { status: number; html: string; headers: Record<string, string>; warned: boolean }

  afterEach(() => vi.unstubAllGlobals())

  type Fetch = () => Promise<{ status: number; json: () => Promise<unknown> }>

  async function open(fetch: Fetch) {
    const fetchSpy = vi.fn<Fetch>(fetch)
    vi.stubGlobal('ngx', { fetch: fetchSpy })
    const reply: Reply = { status: 0, html: '', headers: {}, warned: false }
    await inviteOg.page({
      variables: { invite_token: 'abc_-1', origin_proto: 'https', host: 'x.example' },
      headersOut: reply.headers,
      warn: () => (reply.warned = true),
      return: (status: number, html: string) => Object.assign(reply, { status, html }),
    })
    return { reply, fetchSpy }
  }

  it('공개 미리보기 API를 불러 카드에 목적지와 날짜를 채운다', async () => {
    const { reply, fetchSpy } = await open(async () => ({ status: 200, json: async () => tokyo }))

    expect(fetchSpy).toHaveBeenCalledWith('http://backend:8080/api/invites/abc_-1')
    expect(reply.status).toBe(200)
    expect(meta(reply.html, 'og:title')).toBe('도쿄 여행 · 12월 20일 – 23일')
    expect(meta(reply.html, 'og:image')).toBe('https://x.example/og-image.png')
    expect(reply.headers['Content-Type']).toBe('text/html; charset=utf-8')
    expect(reply.headers['Cache-Control']).toBe('no-cache')
  })

  it('없는 토큰(404)이면 기본 카드를 보낸다', async () => {
    const { reply } = await open(async () => ({
      status: 404,
      json: async () => ({ code: 'INVITE_NOT_FOUND', message: '열 수 없는 초대 링크예요.' }),
    }))

    expect(reply.warned).toBe(false)
    expect(reply.status).toBe(200)
    expect(meta(reply.html, 'og:title')).toBe('나눠, 짐!')
    expect(meta(reply.html, 'og:description')).toBe('함께 준비하는 여행, 함께 나누는 짐')
    expect(meta(reply.html, 'og:image')).toBe('https://x.example/og-image.png')
  })

  it('미리보기를 받지 못하면(시간 초과·연결 실패) 경고를 남기고 기본 카드를 보낸다', async () => {
    const { reply } = await open(async () => {
      throw new Error('upstream timed out')
    })

    expect(reply.warned).toBe(true)
    expect(reply.status).toBe(200)
    expect(meta(reply.html, 'og:title')).toBe('나눠, 짐!')
  })
})
