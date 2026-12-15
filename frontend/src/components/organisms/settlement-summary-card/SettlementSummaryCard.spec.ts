import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import SettlementSummaryCard from '@/components/organisms/settlement-summary-card/SettlementSummaryCard.vue'

describe('SettlementSummaryCard', () => {
  it('받을 돈이 있으면 내 이름과 받을 금액을 보인다', () => {
    const wrapper = mount(SettlementSummaryCard, { props: { name: '시온', balanceWon: 583000 } })
    expect(wrapper.text()).toContain('시온 님은')
    expect(wrapper.text()).toContain('583,000원 받아요')
  })

  it('보낼 돈이 있으면 보낼 금액을 보인다', () => {
    const wrapper = mount(SettlementSummaryCard, { props: { name: '하람', balanceWon: -201000 } })
    expect(wrapper.text()).toContain('201,000원 보내요')
  })

  it('NT47 차액이 0이면 송금할 것이 없다고 하고 송금 버튼이나 계좌 입력란이 없다', () => {
    const wrapper = mount(SettlementSummaryCard, { props: { name: '시온', balanceWon: 0 } })
    expect(wrapper.text()).toContain('송금할 것이 없어요')
    expect(wrapper.find('button').exists()).toBe(false)
    expect(wrapper.find('input').exists()).toBe(false)
  })
})
