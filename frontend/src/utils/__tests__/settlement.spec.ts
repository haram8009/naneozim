import { describe, expect, it } from 'vitest'
import { balanceText, formatWon, personOf } from '@/utils/settlement'

describe('formatWon', () => {
  it('원 정수를 세 자리마다 쉼표로 나눈다', () => {
    expect(formatWon(583000)).toBe('583,000')
    expect(formatWon(0)).toBe('0')
    expect(formatWon(33334)).toBe('33,334')
  })
})

describe('balanceText', () => {
  it('차액이 양수면 받을 돈이다', () => {
    expect(balanceText(583000)).toEqual({ text: '583,000원 받아요', receives: true })
  })

  it('차액이 음수면 보낼 돈을 양수로 쓴다', () => {
    expect(balanceText(-201000)).toEqual({ text: '201,000원 보내요', receives: false })
  })

  it('NT47 차액이 0이면 송금할 것이 없다', () => {
    expect(balanceText(0)).toEqual({ text: '송금할 것이 없어요', receives: false })
  })
})

describe('personOf', () => {
  const members = [
    { memberId: 7, name: '시온' },
    { memberId: 9, name: '하람', left: true },
  ]

  it('멤버 목록 순서로 이름과 색 번호를 찾는다', () => {
    expect(personOf(members, 7)).toEqual({
      name: '시온',
      colorIndex: 0,
      left: false,
      withdrawn: false,
    })
  })

  it('나간 멤버는 회색이고 left로 알린다', () => {
    expect(personOf(members, 9)).toEqual({
      name: '하람',
      colorIndex: 5,
      left: true,
      withdrawn: false,
    })
  })

  it('나간 멤버 뒤의 멤버는 홈처럼 나가지 않은 멤버 순서로 색을 정한다', () => {
    const withLeft = [...members, { memberId: 11, name: '민지', left: false }]
    expect(personOf(withLeft, 11)).toEqual({
      name: '민지',
      colorIndex: 1,
      left: false,
      withdrawn: false,
    })
  })

  it("탈퇴한 멤버는 '나감'을 달지 않고, 남은 멤버와 서로가 쓰지 않는 색이다", () => {
    const withWithdrawn = [
      { memberId: 7, name: '시온', left: false, withdrawn: false },
      { memberId: 9, name: '탈퇴한 멤버 1', left: true, withdrawn: true },
      { memberId: 10, name: '탈퇴한 멤버 2', left: true, withdrawn: true },
      { memberId: 11, name: '준호', left: false, withdrawn: false },
    ]
    expect(withWithdrawn.map((m) => personOf(withWithdrawn, m.memberId))).toEqual([
      { name: '시온', colorIndex: 0, left: false, withdrawn: false },
      { name: '탈퇴한 멤버 1', colorIndex: 2, left: false, withdrawn: true },
      { name: '탈퇴한 멤버 2', colorIndex: 3, left: false, withdrawn: true },
      { name: '준호', colorIndex: 1, left: false, withdrawn: false },
    ])
  })

  it('목록에 없는 멤버는 회색으로 보인다', () => {
    expect(personOf(members, 3)).toEqual({
      name: '나간 멤버',
      colorIndex: 5,
      left: false,
      withdrawn: false,
    })
  })
})
