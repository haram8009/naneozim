import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import SettlementDetails from '@/components/organisms/settlement-details/SettlementDetails.vue'
import { mockTripHome } from '@/mocks/handlers'
import { mockSettlement } from '@/mocks/settlement'

const members = mockTripHome('tokyoTrip_42').members

function mountDetails() {
  return mount(SettlementDetails, {
    props: { settlementMembers: mockSettlement.members, members },
  })
}

describe('SettlementDetails', () => {
  it('처음에는 접혀 있고 멤버별 내역이 보이지 않는다', () => {
    const wrapper = mountDetails()
    const toggle = wrapper.find('button')
    expect(toggle.text()).toBe('정산 자세히 보기')
    expect(toggle.attributes('aria-expanded')).toBe('false')
    expect(wrapper.text()).not.toContain('낸 돈 904,000')
  })

  it('펼치면 용어 설명이 보인다(멤버 줄은 경비 화면 테스트에서 본다)', async () => {
    const wrapper = mountDetails()
    await wrapper.find('button').trigger('click')
    const toggle = wrapper.find('button')
    expect(toggle.text()).toBe('정산 자세히 접기')
    expect(toggle.attributes('aria-expanded')).toBe('true')
    expect(wrapper.text()).toContain(
      '낸 돈은 내가 결제한 금액, 내 몫은 함께 쓴 지출을 나눈 사람 수로 나눈 금액이에요.',
    )
    expect(wrapper.findAll('li')).toHaveLength(4)
  })

  it('다시 누르면 접힌다', async () => {
    const wrapper = mountDetails()
    await wrapper.find('button').trigger('click')
    await wrapper.find('button').trigger('click')
    expect(wrapper.find('button').attributes('aria-expanded')).toBe('false')
    expect(wrapper.findAll('li')).toHaveLength(0)
  })
})
