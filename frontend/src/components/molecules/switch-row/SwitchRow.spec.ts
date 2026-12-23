import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import SwitchRow from '@/components/molecules/switch-row/SwitchRow.vue'

function row(modelValue: boolean) {
  return mount(SwitchRow, {
    props: { modelValue, label: '동행자에게 공개', description: '설명 글자' },
  })
}

describe('SwitchRow', () => {
  it('스위치로 읽히고 이름과 설명이 붙는다', () => {
    const wrapper = row(false)
    const control = wrapper.get('[role="switch"]')
    expect(control.attributes('aria-checked')).toBe('false')
    const name = wrapper.get(`#${control.attributes('aria-labelledby')}`)
    const description = wrapper.get(`#${control.attributes('aria-describedby')}`)
    expect(name.text()).toBe('동행자에게 공개')
    expect(description.text()).toBe('설명 글자')
  })

  it('설명이 없으면 이름만 붙는다', () => {
    const wrapper = mount(SwitchRow, { props: { modelValue: true, label: '이용 기록 전송' } })
    const control = wrapper.get('[role="switch"]')
    expect(control.text()).toBe('이용 기록 전송')
    expect(control.attributes('aria-describedby')).toBeUndefined()
  })

  it('켜져 있으면 aria-checked가 true다', () => {
    expect(row(true).get('[role="switch"]').attributes('aria-checked')).toBe('true')
  })

  it('누르면 반대 값을 내보낸다', async () => {
    const wrapper = row(false)
    await wrapper.get('[role="switch"]').trigger('click')
    expect(wrapper.emitted('update:modelValue')).toEqual([[true]])
  })
})
