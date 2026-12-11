import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import type { components } from '@/api/schema'
import MemberCard from '@/components/MemberCard.vue'

type HomeMember = components['schemas']['HomeMember']

function member(change: Partial<HomeMember> = {}): HomeMember {
  return {
    memberId: 2,
    name: '하람',
    isHost: false,
    progress: { checkedCount: 8, totalCount: 25 },
    hasUncheckedRequired: false,
    confirmed: false,
    bagRemainingPercent: 63,
    ...change,
  }
}

function card(change: Partial<HomeMember> = {}, isMe = false) {
  return mount(MemberCard, { props: { member: member(change), colorIndex: 1, isMe } })
}

describe('MemberCard', () => {
  it('이름, 체크 수, 확정 전, 버린 퍼센트를 보인다', () => {
    const text = card().text()
    expect(text).toContain('하람')
    expect(text).toContain('8/25')
    expect(text).toContain('확정 전')
    expect(text).toContain('32%')
  })

  it('내 카드는 이름 뒤에 (나)를 붙인다', () => {
    expect(card({ name: '시온' }, true).text()).toContain('시온 (나)')
    expect(card({ name: '시온' }).text()).not.toContain('(나)')
  })

  it('확정했으면 확정함을 보인다', () => {
    const text = card({ confirmed: true }).text()
    expect(text).toContain('확정함')
    expect(text).not.toContain('확정 전')
  })

  it('짐이 하나도 없으면 0%다', () => {
    expect(card({ progress: { checkedCount: 0, totalCount: 0 } }).text()).toContain('0%')
  })

  it('NT59 가방이 남은 정도를 %로 보이고 kg은 보이지 않는다 / 넘었으면 0%', () => {
    const left = card({ bagRemainingPercent: 74 })
    expect(left.text()).toContain('가방 74% 남음')
    expect(left.text()).not.toContain('kg')
    expect(card({ bagRemainingPercent: 0 }).text()).toContain('가방 0% 남음')
  })

  it.each([
    ['NT60 항공편 없음', null],
    ['NT61 허용량 미입력', null],
    ['NT67 기내·위탁 모두 0kg', null],
  ])('%s이면(bagRemainingPercent null) 가방 막대가 없다', (_, bagRemainingPercent) => {
    expect(card({ bagRemainingPercent }).text()).not.toContain('가방')
  })

  it('안 챙긴 필수 짐이 있으면 아바타에 알림 뱃지를 달고 화면 낭독기에 알린다', () => {
    const badge = card({ hasUncheckedRequired: true })
    expect(badge.find('img').exists()).toBe(true)
    expect(badge.text()).toContain('안 챙긴 필수 짐이 있어요')

    const none = card()
    expect(none.find('img').exists()).toBe(false)
    expect(none.text()).not.toContain('안 챙긴 필수 짐이 있어요')
  })
})
