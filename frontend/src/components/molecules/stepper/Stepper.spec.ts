import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import { defineComponent, ref } from 'vue'
import { Stepper } from '@/components/molecules/stepper'

describe('Stepper', () => {
  function mountWith(start: number) {
    return mount(
      defineComponent({
        components: { Stepper },
        setup: () => ({ quantity: ref(start) }),
        template: `<Stepper v-model="quantity" label="수량" />`,
      }),
    )
  }

  function button(wrapper: ReturnType<typeof mount>, name: string) {
    return wrapper.get(`button[aria-label="${name}"]`)
  }

  it('이름표로 묶음 이름을 달고 가운데에 지금 수를 보인다', () => {
    const wrapper = mountWith(3)

    const group = wrapper.get('[role="group"]')
    const labelId = group.attributes('aria-labelledby')!
    expect(wrapper.get(`[id="${labelId}"]`).text()).toBe('수량')
    expect(group.text()).toContain('3')
  })

  it('하나 늘리기를 누르면 v-model이 하나 커진다', async () => {
    const wrapper = mountWith(1)

    await button(wrapper, '하나 늘리기').trigger('click')

    expect(wrapper.vm.quantity).toBe(2)
    expect(wrapper.get('[role="group"]').text()).toContain('2')
  })

  it('하나 줄이기를 누르면 v-model이 하나 작아진다', async () => {
    const wrapper = mountWith(3)

    await button(wrapper, '하나 줄이기').trigger('click')

    expect(wrapper.vm.quantity).toBe(2)
  })

  it('1에서는 하나 줄이기가 잠긴다', async () => {
    const wrapper = mountWith(1)

    expect(button(wrapper, '하나 줄이기').attributes('aria-disabled')).toBe('true')
    await button(wrapper, '하나 줄이기').trigger('click')
    expect(wrapper.vm.quantity).toBe(1)
  })

  it('위로는 상한 없이 늘어난다', async () => {
    const wrapper = mountWith(999)

    await button(wrapper, '하나 늘리기').trigger('click')

    expect(wrapper.vm.quantity).toBe(1000)
    expect(button(wrapper, '하나 늘리기').attributes('aria-disabled')).not.toBe('true')
  })
})
