import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import AppButton from '../AppButton.vue'

describe('AppButton', () => {
  it('글자를 보이고 폼을 보내지 않는 버튼으로 그린다', () => {
    const button = mount(AppButton, { slots: { default: '여행방 만들기' } })
    expect(button.text()).toBe('여행방 만들기')
    expect(button.attributes('type')).toBe('button')
  })

  it('보내는 중이면 잠그고 화면 읽기 프로그램에 바쁘다고 알린다', () => {
    const button = mount(AppButton, { props: { busy: true }, slots: { default: '저장하기' } })
    expect(button.attributes('disabled')).toBeDefined()
    expect(button.attributes('aria-busy')).toBe('true')
  })

  it('칸이 다 차서 잠기지 않았어도 보내는 중이면 잠근다', () => {
    const button = mount(AppButton, {
      props: { busy: true, disabled: false },
      slots: { default: '저장하기' },
    })
    expect(button.attributes('disabled')).toBeDefined()
  })

  it('잠긴 버튼은 눌러도 알리지 않는다', async () => {
    const button = mount(AppButton, { props: { disabled: true }, slots: { default: '저장하기' } })
    await button.trigger('click')
    expect(button.emitted('click')).toBeUndefined()
  })
})
