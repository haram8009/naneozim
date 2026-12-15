import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import Checkbox from './Checkbox.vue'

describe('Checkbox', () => {
  it('이름을 주면 그 이름의 체크 상자가 되고 받은 값을 보인다', () => {
    const wrapper = mount(Checkbox, { props: { checked: true, label: '여권' } })
    const input = wrapper.get<HTMLInputElement>('input[type="checkbox"]')

    expect(input.attributes('aria-label')).toBe('여권')
    expect(input.element.checked).toBe(true)
  })

  it('누르면 바꿀 값을 알리고, 화면이 값을 바꾸기 전까지 받은 값을 그대로 보인다', async () => {
    const wrapper = mount(Checkbox, { props: { checked: false, label: '여권' } })
    const input = wrapper.get<HTMLInputElement>('input')

    await input.setValue(true)

    expect(wrapper.emitted('change')).toEqual([[true]])
    expect(input.element.checked).toBe(false)
  })

  it('이름이 없으면 누를 수 없는 모양만 보인다', () => {
    const wrapper = mount(Checkbox, { props: { checked: true } })

    expect(wrapper.find('input').exists()).toBe(false)
    expect(wrapper.attributes('aria-hidden')).toBe('true')
  })
})
