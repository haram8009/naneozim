import { describe, expect, it } from 'vitest'
import { mount, type VueWrapper } from '@vue/test-utils'
import TransferList from '@/components/organisms/transfer-list/TransferList.vue'
import { mockTripHome } from '@/mocks/handlers'
import { mockSettlement } from '@/mocks/settlement'

const members = mockTripHome('tokyoTrip_42').members

/** 줄마다 화면 읽기 프로그램이 읽는 글자. 아바타 첫 글자(aria-hidden)는 빼고 띄어쓰기는 무시한다. */
function labels(wrapper: VueWrapper) {
  return wrapper.findAll('li').map((li) => {
    const row = li.element.cloneNode(true) as HTMLElement
    row.querySelectorAll('[aria-hidden="true"]').forEach((node) => node.remove())
    return row.textContent!.replace(/\s+/g, '')
  })
}

describe('TransferList', () => {
  it('송금마다 보내는 사람, 받는 사람, 금액을 서버가 준 순서대로 읽히게 보인다', () => {
    const wrapper = mount(TransferList, {
      props: { transfers: mockSettlement.transfers, members },
    })
    expect(wrapper.find('h2').text()).toBe('송금 목록')
    expect(labels(wrapper)).toEqual([
      '준호님이시온님에게321,000원',
      '하람님이시온님에게201,000원',
      '민지님이시온님에게61,000원',
    ])
  })

  it('제목 id가 겹치지 않아 두 번 그려도 각자 제목을 가리킨다', () => {
    const wrapper = mount({
      components: { TransferList },
      setup: () => ({ transfers: mockSettlement.transfers, members }),
      template: `<TransferList :transfers :members /><TransferList :transfers :members />`,
    })
    const sections = wrapper.findAll('section')
    const ids = sections.map((section) => section.attributes('aria-labelledby'))
    expect(ids[0]).not.toBe(ids[1])
    expect(sections.map((section) => section.find('h2').attributes('id'))).toEqual(ids)
  })

  it('줄에 보내는 사람, 받는 사람, 금액이 보인다', () => {
    const wrapper = mount(TransferList, {
      props: { transfers: mockSettlement.transfers.slice(0, 1), members },
    })
    expect(wrapper.find('li').text()).toContain('준호')
    expect(wrapper.find('li').text()).toContain('시온')
    expect(wrapper.find('li').text()).toContain('321,000원')
  })

  it('서버가 준 송금 두 줄을 33,333원씩 보인다(NT44 계산은 서버)', () => {
    const wrapper = mount(TransferList, {
      props: {
        transfers: [
          { fromMemberId: 3, toMemberId: 2, amountWon: 33333 },
          { fromMemberId: 4, toMemberId: 2, amountWon: 33333 },
        ],
        members,
      },
    })
    expect(labels(wrapper)).toEqual(['민지님이하람님에게33,333원', '준호님이하람님에게33,333원'])
  })

  it("NT114 탈퇴한 멤버는 '나감'과 '님' 없이 번호 이름으로 읽힌다", () => {
    const wrapper = mount(TransferList, {
      props: {
        transfers: [
          { fromMemberId: 2, toMemberId: 1, amountWon: 201000 },
          { fromMemberId: 3, toMemberId: 2, amountWon: 1000 },
        ],
        members: [
          { memberId: 1, name: '시온', left: false, withdrawn: false },
          { memberId: 2, name: '탈퇴한 멤버 1', left: true, withdrawn: true },
          { memberId: 3, name: '탈퇴한 멤버 2', left: true, withdrawn: true },
        ],
      },
    })
    expect(labels(wrapper)).toEqual([
      '탈퇴한멤버1이시온님에게201,000원',
      '탈퇴한멤버2가탈퇴한멤버1에게1,000원',
    ])
  })

  it('NT47 송금이 없으면 목록을 그리지 않고 송금 버튼이나 계좌 입력란도 없다', () => {
    const wrapper = mount(TransferList, { props: { transfers: [], members } })
    expect(wrapper.text()).toBe('')
    expect(wrapper.find('button').exists()).toBe(false)
    expect(wrapper.find('input').exists()).toBe(false)
  })
})
