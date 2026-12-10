import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import BottomCta from '../BottomCta.vue'

describe('BottomCta', () => {
  it('버튼 아래에 안내 글을 보인다', () => {
    const cta = mount(BottomCta, {
      props: { caption: '공개 여부만 바꾸면 확정은 유지돼요' },
      slots: { default: '<button>저장하기</button>' },
    })
    expect(cta.get('button').text()).toBe('저장하기')
    expect(cta.text()).toContain('공개 여부만 바꾸면 확정은 유지돼요')
  })

  it('안내 글이 없으면 버튼만 둔다', () => {
    const cta = mount(BottomCta, { slots: { default: '<button>여행방 만들기</button>' } })
    expect(cta.text()).toBe('여행방 만들기')
  })

  it('화면마다 바닥글 랜드마크를 만들지 않는다', () => {
    const cta = mount(BottomCta, { slots: { default: '<button>여행방 만들기</button>' } })
    expect(cta.find('footer').exists()).toBe(false)
  })
})
