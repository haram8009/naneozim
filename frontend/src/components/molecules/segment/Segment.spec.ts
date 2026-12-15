import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import { defineComponent, ref } from 'vue'
import { Segment, SegmentOption } from '@/components/molecules/segment'

describe('Segment', () => {
  const Form = defineComponent({
    components: { Segment, SegmentOption },
    setup: () => ({ noFlight: ref(false) }),
    template: `
      <Segment v-model="noFlight" legend="비행기를 타요?">
        <SegmentOption :value="true">항공편 없음</SegmentOption>
        <SegmentOption :value="false">비행기 타요</SegmentOption>
      </Segment>`,
  })

  function radio(wrapper: ReturnType<typeof mount>, label: string) {
    return wrapper
      .findAll('label')
      .find((l) => l.text() === label)!
      .get<HTMLInputElement>('input')
  }

  it('묶음 이름을 legend로 보이고, v-model 값의 칸이 골라져 있다', () => {
    const wrapper = mount(Form)

    expect(wrapper.get('legend').text()).toBe('비행기를 타요?')
    expect(radio(wrapper, '비행기 타요').element.checked).toBe(true)
    expect(radio(wrapper, '항공편 없음').element.checked).toBe(false)
  })

  it('다른 칸을 고르면 v-model이 그 값(불리언도)이 된다', async () => {
    const wrapper = mount(Form)

    await radio(wrapper, '항공편 없음').setValue(true)

    expect(wrapper.vm.noFlight).toBe(true)
    expect(radio(wrapper, '비행기 타요').element.checked).toBe(false)
  })

  it('SegmentOption을 Segment 밖에 두면 오류를 낸다', () => {
    expect(() => mount(SegmentOption, { props: { value: 1 } })).toThrow(
      'SegmentOption은 Segment 안에 둔다.',
    )
  })

  it('disabled면 칸을 모두 잠근다', () => {
    const Locked = defineComponent({
      components: { Segment, SegmentOption },
      setup: () => ({ value: ref(true) }),
      template: `
        <Segment v-model="value" legend="준비 방법" disabled>
          <SegmentOption :value="false">이미 있어요</SegmentOption>
          <SegmentOption :value="true">새로 사야 해요</SegmentOption>
        </Segment>`,
    })
    const wrapper = mount(Locked)

    expect(wrapper.get('fieldset').attributes('disabled')).toBeDefined()
    expect(radio(wrapper, '새로 사야 해요').element.checked).toBe(true)
  })
})
