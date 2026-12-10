import { describe, expect, it, vi } from 'vitest'
import { mount } from '@vue/test-utils'
import AppButton from '../AppButton.vue'

function button(props: InstanceType<typeof AppButton>['$props'] = {}) {
  const onClick = vi.fn<() => void>()
  const w = mount(AppButton, {
    props: { ...props, onClick },
    slots: { default: '저장하기' },
    attachTo: document.body,
  })
  return { w, onClick }
}

describe('AppButton', () => {
  it('글자를 보이고 폼을 보내지 않는 버튼으로 그린다', () => {
    const { w } = button()
    expect(w.text()).toBe('저장하기')
    expect(w.attributes('type')).toBe('button')
  })

  it('누르면 알린다', async () => {
    const { w, onClick } = button()
    await w.trigger('click')
    expect(onClick).toHaveBeenCalledOnce()
  })

  it('잠기면 눌러도 알리지 않는다', async () => {
    const { w, onClick } = button({ disabled: true })
    await w.trigger('click')
    expect(w.attributes('disabled')).toBeDefined()
    expect(onClick).not.toHaveBeenCalled()
  })

  it('보내는 중이면 눌러도 알리지 않고 바쁘다고 알린다', async () => {
    const { w, onClick } = button({ busy: true })
    await w.trigger('click')
    expect(onClick).not.toHaveBeenCalled()
    expect(w.attributes('aria-busy')).toBe('true')
    expect(w.attributes('aria-disabled')).toBe('true')
  })

  it('보내는 중에도 누른 버튼에 포커스가 남는다', async () => {
    const { w } = button()
    ;(w.element as HTMLButtonElement).focus()
    await w.setProps({ busy: true })
    expect(document.activeElement).toBe(w.element)
    w.unmount()
  })
})
