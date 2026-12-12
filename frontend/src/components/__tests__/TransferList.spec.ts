import { describe, expect, it } from 'vitest'
import { mount, type VueWrapper } from '@vue/test-utils'
import TransferList from '@/components/TransferList.vue'
import { mockTripHome } from '@/mocks/handlers'
import { mockSettlement } from '@/mocks/settlement'

const members = mockTripHome(42).members

/** 줄마다 화면 읽기 프로그램이 읽는 글자. */
function labels(wrapper: VueWrapper) {
  return wrapper.findAll('li').map((li) => li.attributes('aria-label'))
}

describe('TransferList', () => {
  it('송금마다 보내는 사람, 받는 사람, 금액을 서버가 준 순서대로 보인다', () => {
    const wrapper = mount(TransferList, {
      props: { transfers: mockSettlement.transfers, members },
    })
    expect(wrapper.find('h2').text()).toBe('송금 목록')
    expect(labels(wrapper)).toEqual([
      '준호 → 시온 321,000원',
      '하람 → 시온 201,000원',
      '민지 → 시온 61,000원',
    ])
  })

  it('줄에 보내는 사람, 받는 사람, 금액이 보인다', () => {
    const wrapper = mount(TransferList, {
      props: { transfers: mockSettlement.transfers.slice(0, 1), members },
    })
    expect(wrapper.find('li').text()).toContain('준호')
    expect(wrapper.find('li').text()).toContain('시온')
    expect(wrapper.find('li').text()).toContain('321,000원')
  })

  it('NT44 100,000원 ÷ 3명이면 두 사람이 결제자에게 33,333원씩 보낸다', () => {
    const wrapper = mount(TransferList, {
      props: {
        transfers: [
          { fromMemberId: 3, toMemberId: 2, amountWon: 33333 },
          { fromMemberId: 4, toMemberId: 2, amountWon: 33333 },
        ],
        members,
      },
    })
    expect(labels(wrapper)).toEqual(['민지 → 하람 33,333원', '준호 → 하람 33,333원'])
  })

  it('NT47 송금이 없으면 목록을 그리지 않고 송금 버튼이나 계좌 입력란도 없다', () => {
    const wrapper = mount(TransferList, { props: { transfers: [], members } })
    expect(wrapper.text()).toBe('')
    expect(wrapper.find('button').exists()).toBe(false)
    expect(wrapper.find('input').exists()).toBe(false)
  })
})
