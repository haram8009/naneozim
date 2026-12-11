import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import { defineComponent, ref } from 'vue'
import { Chip, ChipGroup } from '@/components/ui/chip-group'

describe('ChipGroup', () => {
  const Group = defineComponent({
    components: { ChipGroup, Chip },
    setup: () => ({ location: ref<string | null>(null) }),
    template: `
      <ChipGroup v-model="location" legend="어디에 넣나요?">
        <Chip value="CABIN">기내</Chip>
        <Chip value="CHECKED">위탁</Chip>
      </ChipGroup>`,
  })

  function radio(wrapper: ReturnType<typeof mount>, label: string) {
    return wrapper
      .findAll('label')
      .find((l) => l.text() === label)!
      .get<HTMLInputElement>('input')
  }

  it('묶음 이름을 legend로 보이고, 처음에는 아무것도 고르지 않는다', () => {
    const wrapper = mount(Group)

    expect(wrapper.get('legend').text()).toBe('어디에 넣나요?')
    expect(radio(wrapper, '기내').element.checked).toBe(false)
    expect(radio(wrapper, '위탁').element.checked).toBe(false)
  })

  it('칩을 고르면 v-model이 그 값이 되고 하나만 골라진다', async () => {
    const wrapper = mount(Group)

    await radio(wrapper, '위탁').setValue(true)
    expect(wrapper.vm.location).toBe('CHECKED')

    await radio(wrapper, '기내').setValue(true)
    expect(wrapper.vm.location).toBe('CABIN')
    expect(radio(wrapper, '위탁').element.checked).toBe(false)
  })

  it('숫자 값도 고르고, 고른 칩 하나만 골라진 상태다', async () => {
    const Payers = defineComponent({
      components: { ChipGroup, Chip },
      setup: () => ({ payer: ref<number>(1) }),
      template: `
        <ChipGroup v-model="payer" legend="누가 냈나요?">
          <Chip :value="1">시온</Chip>
          <Chip :value="2">하람</Chip>
        </ChipGroup>`,
    })
    const wrapper = mount(Payers)

    expect(radio(wrapper, '시온').element.checked).toBe(true)
    await radio(wrapper, '하람').setValue(true)

    expect(wrapper.vm.payer).toBe(2)
    expect(radio(wrapper, '시온').element.checked).toBe(false)
  })
})
