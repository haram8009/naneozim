import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import { defineComponent, ref } from 'vue'
import Radio from './Radio.vue'

describe('Radio', () => {
  const Group = defineComponent({
    components: { Radio },
    setup: () => ({ picked: ref<number | null>(null) }),
    template: `
      <label>아직 미정 <Radio v-model="picked" name="who" :value="null" /></label>
      <label>하람 <Radio v-model="picked" name="who" :value="2" /></label>`,
  })

  const radio = (wrapper: ReturnType<typeof mount>, label: string) =>
    wrapper
      .findAll('label')
      .find((l) => l.text() === label)!
      .get<HTMLInputElement>('input[type="radio"]')

  it('같은 이름의 라디오 묶음이고, 고른 값을 보인다', () => {
    const wrapper = mount(Group)

    expect(radio(wrapper, '하람').attributes('name')).toBe('who')
    expect(radio(wrapper, '아직 미정').element.checked).toBe(true)
    expect(radio(wrapper, '하람').element.checked).toBe(false)
  })

  it('고르면 그 값을 v-model로 돌려준다', async () => {
    const wrapper = mount(Group)

    await radio(wrapper, '하람').setValue(true)

    expect(wrapper.vm.picked).toBe(2)
    expect(radio(wrapper, '아직 미정').element.checked).toBe(false)
  })

  it('넘긴 속성은 라디오 입력에 붙는다', () => {
    const wrapper = mount(Radio, {
      props: { modelValue: 1, value: 1, name: 'who' },
      attrs: { 'aria-describedby': 'hint' },
    })

    expect(wrapper.get('input').attributes('aria-describedby')).toBe('hint')
  })
})
