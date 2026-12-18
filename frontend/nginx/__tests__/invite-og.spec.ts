import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { describe, expect, it } from 'vitest'
import { formatTripDates } from '@/utils/format'
// njs 모듈(frontend/nginx.conf). 타입 검사 밖이라 쓰는 모양만 여기서 적는다
// @ts-expect-error JS 모듈이라 선언 파일이 없다
import inviteOg from '../invite-og.js'

type Preview = { destination: string; startDate: string; endDate: string }
const fill = inviteOg.fill as (html: string, preview: Preview) => string

const indexHtml = readFileSync(resolve(__dirname, '../../index.html'), 'utf8')
const tokyo = { destination: '도쿄', startDate: '2026-12-20', endDate: '2026-12-23' }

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
