import { describe, expect, it } from 'vitest'
import { mount, type VueWrapper } from '@vue/test-utils'
import SettlementDetails from '@/components/SettlementDetails.vue'
import { mockTripHome } from '@/mocks/handlers'
import { mockSettlement } from '@/mocks/settlement'

const members = mockTripHome(42).members

/** 줄마다 보이는 글자. 글자 칸을 띄어 잇고 아바타 첫 글자(aria-hidden)는 뺀다. */
function rowTexts(wrapper: VueWrapper) {
  return wrapper.findAll('li').map((li) => {
    const leaves = [...li.element.querySelectorAll('span')].filter(
      (span) => span.children.length === 0 && span.getAttribute('aria-hidden') !== 'true',
    )
    return leaves.map((span) => span.textContent!.trim()).join(' ')
  })
}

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

  it('펼치면 용어 설명과 멤버별 낸 돈, 내 몫, 받을 돈·보낼 돈이 보인다', async () => {
    const wrapper = mountDetails()
    await wrapper.find('button').trigger('click')

    const toggle = wrapper.find('button')
    expect(toggle.text()).toBe('정산 자세히 접기')
    expect(toggle.attributes('aria-expanded')).toBe('true')
    expect(wrapper.text()).toContain(
      '낸 돈은 내가 결제한 금액, 내 몫은 함께 쓴 지출을 나눈 사람 수로 나눈 금액이에요.',
    )
    expect(rowTexts(wrapper)).toEqual([
      '시온 낸 돈 904,000 내 몫 321,000 583,000원 받아요',
      '하람 낸 돈 120,000 내 몫 321,000 201,000원 보내요',
      '민지 낸 돈 260,000 내 몫 321,000 61,000원 보내요',
      '준호 낸 돈 0 내 몫 321,000 321,000원 보내요',
    ])
  })

  it('다시 누르면 접힌다', async () => {
    const wrapper = mountDetails()
    await wrapper.find('button').trigger('click')
    await wrapper.find('button').trigger('click')
    expect(wrapper.find('button').attributes('aria-expanded')).toBe('false')
    expect(wrapper.findAll('li')).toHaveLength(0)
  })

  it('NT47 모두 똑같이 냈으면 멤버마다 송금할 것이 없다고 보인다', async () => {
    const wrapper = mount(SettlementDetails, {
      props: {
        settlementMembers: [
          { memberId: 1, paidWon: 50000, owedWon: 50000, balanceWon: 0 },
          { memberId: 2, paidWon: 50000, owedWon: 50000, balanceWon: 0 },
        ],
        members,
      },
    })
    await wrapper.find('button').trigger('click')
    expect(rowTexts(wrapper)).toEqual([
      '시온 낸 돈 50,000 내 몫 50,000 송금할 것이 없어요',
      '하람 낸 돈 50,000 내 몫 50,000 송금할 것이 없어요',
    ])
    expect(wrapper.find('input').exists()).toBe(false)
  })
})
