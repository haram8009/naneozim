import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import { Button } from '@/components/atoms/button'

describe('Button', () => {
  it('폼 안에서도 제출하지 않게 기본 type은 button이다', () => {
    const wrapper = mount(Button, { slots: { default: '추가' } })

    expect(wrapper.get('button').attributes('type')).toBe('button')
    expect(wrapper.text()).toBe('추가')
  })

  it('focus()로 버튼에 포커스를 줄 수 있다', () => {
    const wrapper = mount(Button, { slots: { default: '짐 삭제' }, attachTo: document.body })

    wrapper.vm.focus()

    expect(document.activeElement).toBe(wrapper.element)
    wrapper.unmount()
  })
})
