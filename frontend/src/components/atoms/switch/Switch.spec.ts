import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import Switch from './Switch.vue'

describe('Switch', () => {
  it('모양만 그려 화면 낭독기가 따로 읽지 않는다', () => {
    const wrapper = mount(Switch, { props: { on: true } })

    expect(wrapper.attributes('aria-hidden')).toBe('true')
    expect(wrapper.find('button, input').exists()).toBe(false)
  })
})
