import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import ProgressBar from '@/components/atoms/progress-bar/ProgressBar.vue'

describe('ProgressBar', () => {
  it('이름이 있으면 진행 막대로 읽히고 값만큼 채운다', () => {
    const wrapper = mount(ProgressBar, { props: { value: 55, label: '챙긴 짐' } })
    expect(wrapper.attributes('role')).toBe('progressbar')
    expect(wrapper.attributes('aria-label')).toBe('챙긴 짐')
    expect(wrapper.attributes('aria-valuenow')).toBe('55')
    expect((wrapper.element.firstElementChild as HTMLElement).style.width).toBe('55%')
  })

  it('이름이 없으면 글자가 대신 알리므로 읽히지 않는다', () => {
    const wrapper = mount(ProgressBar, { props: { value: 30 } })
    expect(wrapper.attributes('role')).toBeUndefined()
    expect(wrapper.attributes('aria-hidden')).toBe('true')
  })
})
