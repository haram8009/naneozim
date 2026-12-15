import { afterEach, describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import { defineComponent, nextTick, ref } from 'vue'
import { Chip, ChipGroup } from '@/components/molecules/chip-group'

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

  describe('여러 개 고르기', () => {
    // 브라우저는 문서에 붙은 입력만 누를 때 change를 보낸다.
    afterEach(() => {
      document.body.innerHTML = ''
    })

    function mountShares(initial: number[], extra = '') {
      const Shares = defineComponent({
        components: { ChipGroup, Chip },
        setup: () => ({ shares: ref<number[]>(initial), blocked: ref(0) }),
        template: `
          <ChipGroup v-model="shares" legend="나눌 사람" layout="grid" ${extra} @blocked="blocked++">
            <Chip :value="1">시온</Chip>
            <Chip :value="2">하람</Chip>
            <Chip :value="3">민지</Chip>
          </ChipGroup>`,
      })
      return mount(Shares, { attachTo: document.body })
    }

    async function press(wrapper: ReturnType<typeof mount>, label: string) {
      radio(wrapper, label).element.click()
      await nextTick()
    }

    it('값이 배열이면 체크 상자로 그리고 누르면 넣고 뺀다', async () => {
      const wrapper = mountShares([1])

      expect(radio(wrapper, '하람').attributes('type')).toBe('checkbox')
      await press(wrapper, '민지')
      await press(wrapper, '하람')
      expect(wrapper.vm.shares).toEqual([1, 3, 2])
      await press(wrapper, '시온')
      expect(wrapper.vm.shares).toEqual([3, 2])
    })

    it('min만큼 남으면 남은 칩은 뺄 수 없고 누를 수 없다고 알린다', async () => {
      const wrapper = mountShares([2], ':min="1"')

      expect(radio(wrapper, '하람').attributes('aria-disabled')).toBe('true')
      expect(radio(wrapper, '시온').attributes('aria-disabled')).toBeUndefined()
      await press(wrapper, '하람')
      expect(wrapper.vm.shares).toEqual([2])
      expect(radio(wrapper, '하람').element.checked).toBe(true)
    })

    it('읽기 전용이면 바꾸지 않고 누를 때마다 blocked를 알린다', async () => {
      const wrapper = mountShares([1, 2], 'readonly')

      expect(radio(wrapper, '민지').attributes('aria-disabled')).toBe('true')
      await press(wrapper, '민지')
      await press(wrapper, '시온')
      expect(wrapper.vm.shares).toEqual([1, 2])
      expect(wrapper.vm.blocked).toBe(2)
      expect(radio(wrapper, '민지').element.checked).toBe(false)
    })
  })

  it('읽기 전용 하나 고르기는 이미 고른 칩을 눌러도 blocked를 알린다', async () => {
    const Payer = defineComponent({
      components: { ChipGroup, Chip },
      setup: () => ({ payer: ref(1), blocked: ref(0) }),
      template: `
        <ChipGroup v-model="payer" legend="누가 냈나요?" readonly @blocked="blocked++">
          <Chip :value="1">시온</Chip>
        </ChipGroup>`,
    })
    const wrapper = mount(Payer, { attachTo: document.body })

    radio(wrapper, '시온').element.click()
    await nextTick()
    expect(wrapper.vm.blocked).toBe(1)
    wrapper.unmount()
  })
})
