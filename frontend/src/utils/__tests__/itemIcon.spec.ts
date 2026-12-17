import { describe, expect, it } from 'vitest'
import { itemIconKey } from '../itemIcon'

describe('itemIconKey', () => {
  it.each([
    ['멀티탭', 'plug'],
    ['휴대폰 충전기', 'plug'],
    ['보조배터리 10000mAh', 'plug'],
    ['구급상자', 'aid'],
    ['상비약', 'aid'],
    ['헤어드라이어', 'dryer'],
    ['무선 고데기', 'dryer'],
    ['포켓 와이파이', 'wifi'],
    ['eSIM', 'wifi'],
    ['110V 어댑터', 'adapter'],
    ['돼지코', 'adapter'],
    ['세면도구', 'soap'],
    ['칫솔', 'soap'],
    ['우산', 'umbrella'],
    ['여권', 'passport'],
    ['Passport', 'passport'],
  ] as const)('%s는 %s 아이콘이다', (name, key) => {
    expect(itemIconKey(name)).toBe(key)
  })

  it('맞는 낱말이 없으면 가방 아이콘이다', () => {
    expect(itemIconKey('보온병')).toBe('bag')
    expect(itemIconKey('')).toBe('bag')
  })

  it('겹치는 낱말은 더 좁은 쪽을 고른다', () => {
    // '변환 플러그'는 플러그(멀티탭)가 아니라 어댑터, '마스크팩'은 마스크(구급)가 아니라 세면이다.
    expect(itemIconKey('변환 플러그')).toBe('adapter')
    expect(itemIconKey('마스크팩')).toBe('soap')
    // 약 한 글자로 고르지 않는다. 예약 확인서는 약이 아니다.
    expect(itemIconKey('숙소 예약 확인서')).toBe('bag')
  })
})
