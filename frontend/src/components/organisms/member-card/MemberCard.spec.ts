import { describe, expect, it } from 'vitest'
import { mount, RouterLinkStub } from '@vue/test-utils'
import type { components } from '@/api/schema'
import ProgressBar from '@/components/atoms/progress-bar/ProgressBar.vue'
import MemberCard from '@/components/organisms/member-card/MemberCard.vue'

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
  return mount(MemberCard, {
    props: { member: member(change), colorIndex: 1, isMe, tripId: 'tokyoTrip_42' },
    global: { stubs: { RouterLink: RouterLinkStub } },
  })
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
    expect(left.findAllComponents(ProgressBar)).toHaveLength(1)
    expect(left.text()).toContain('가방 74% 남음')
    expect(left.text()).not.toContain('kg')
    expect(card({ bagRemainingPercent: 0 }).text()).toContain('가방 0% 남음')
  })

  it('bagRemainingPercent가 null이면 가방 여유를 숨긴다 (NT60·NT61·NT67의 화면 쪽, 계산은 서버)', () => {
    expect(card({ bagRemainingPercent: null }).text()).not.toContain('가방')
  })

  it('긴 이름에도 (나)를 붙인다', () => {
    const wrapper = card({ name: '아주긴이름을쓰는멤버' }, true)
    expect(wrapper.get('h3').text()).toBe('아주긴이름을쓰는멤버 (나)')
  })

  it('안 챙긴 필수 짐이 있으면 알림 뱃지와 함께 화면 낭독기에 알린다', () => {
    expect(card({ hasUncheckedRequired: true }).text()).toContain('안 챙긴 필수 짐이 있어요')
    expect(card().text()).not.toContain('안 챙긴 필수 짐이 있어요')
  })

  it('다른 멤버의 카드는 그 멤버의 짐으로, 내 카드는 내 짐 탭으로 간다', () => {
    expect(card().getComponent(RouterLinkStub).props('to')).toEqual({
      name: 'member-items',
      params: { tripId: 'tokyoTrip_42', memberId: 2 },
    })
    expect(card({}, true).getComponent(RouterLinkStub).props('to')).toEqual({
      name: 'my-items',
      params: { tripId: 'tokyoTrip_42' },
    })
  })
})
