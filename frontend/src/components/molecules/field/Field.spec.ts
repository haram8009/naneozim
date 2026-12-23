import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import { defineComponent, nextTick, ref } from 'vue'
import { Field, FieldHint, FieldInput, FieldLabel } from '@/components/molecules/field'

describe('Field', () => {
  const Form = defineComponent({
    components: { Field, FieldLabel, FieldInput, FieldHint },
    setup: () => ({ name: ref('여권'), quantity: ref<number | ''>(1) }),
    template: `
      <Field>
        <FieldLabel>이름</FieldLabel>
        <FieldInput v-model="name" maxlength="20" />
        <FieldHint>안내</FieldHint>
      </Field>
      <Field>
        <FieldLabel>수량</FieldLabel>
        <FieldInput v-model.number="quantity" type="number" />
      </Field>`,
  })

  function field(wrapper: ReturnType<typeof mount>, label: string) {
    const id = wrapper
      .findAll('label')
      .find((l) => l.text() === label)!
      .attributes('for')
    return wrapper.get<HTMLInputElement>(`#${id}`)
  }

  it('이름표가 같은 묶음의 칸을 가리키고, 칸마다 id가 다르다', () => {
    const wrapper = mount(Form)

    expect(field(wrapper, '이름').element.value).toBe('여권')
    expect(field(wrapper, '이름').attributes('maxlength')).toBe('20')
    expect(field(wrapper, '수량').element.value).toBe('1')
    expect(field(wrapper, '이름').attributes('id')).not.toBe(
      field(wrapper, '수량').attributes('id'),
    )
  })

  it('안내 글이 칸의 설명으로 이어진다', async () => {
    const wrapper = mount(Form)
    await nextTick()
    const hint = wrapper.findAll('p').find((p) => p.text() === '안내')!

    expect(field(wrapper, '이름').attributes('aria-describedby')).toBe(hint.attributes('id'))
    expect(field(wrapper, '수량').attributes('aria-describedby')).toBeUndefined()
  })

  it('오류 안내 글도 칸의 설명으로 이어진다', async () => {
    const wrapper = mount(
      defineComponent({
        components: { Field, FieldLabel, FieldInput, FieldHint },
        setup: () => ({ name: ref('시온') }),
        template: `
          <Field>
            <FieldLabel>이름</FieldLabel>
            <FieldInput v-model="name" aria-invalid="true" />
            <FieldHint error>이미 쓰고 있는 이름이에요</FieldHint>
          </Field>`,
      }),
    )
    await nextTick()
    const id = field(wrapper, '이름').attributes('aria-describedby')

    expect(wrapper.get(`#${id}`).text()).toBe('이미 쓰고 있는 이름이에요')
  })

  it('고친 값을 v-model로 돌려주고, .number면 숫자로 바꾼다', async () => {
    const wrapper = mount(Form)

    await field(wrapper, '이름').setValue('카메라')
    await field(wrapper, '수량').setValue('3')

    expect(wrapper.vm.name).toBe('카메라')
    expect(wrapper.vm.quantity).toBe(3)
  })

  // iPhone Safari는 뒤로 가기로 페이지를 되살릴 때 autocomplete="off"인 칸을 form.reset()처럼 기본값으로 되돌린다.
  it('브라우저가 칸을 기본값으로 되돌려도 적은 값이 남는다', async () => {
    const wrapper = mount({ components: { Form }, template: '<form><Form /></form>' })
    await field(wrapper, '이름').setValue('카메라')
    await field(wrapper, '수량').setValue('3')

    wrapper.get<HTMLFormElement>('form').element.reset()

    expect(field(wrapper, '이름').element.value).toBe('카메라')
    expect(field(wrapper, '수량').element.value).toBe('3')
  })

  it('단위를 주면 칸 오른쪽에 보이고, 칸의 설명에도 이어진다', async () => {
    const wrapper = mount(
      defineComponent({
        components: { Field, FieldLabel, FieldInput },
        setup: () => ({ kg: ref('') }),
        template: `
          <Field>
            <FieldLabel>기내 허용 무게</FieldLabel>
            <FieldInput v-model="kg" unit="kg" placeholder="예: 7" />
          </Field>`,
      }),
    )
    await nextTick()
    const input = field(wrapper, '기내 허용 무게')
    const unit = wrapper.findAll('span').find((s) => s.text() === 'kg')!

    expect(input.attributes('placeholder')).toBe('예: 7')
    expect(input.attributes('aria-describedby')).toBe(unit.attributes('id'))
  })

  it('오류와 못 쓰는 상태를 칸에 그대로 넘긴다', () => {
    const wrapper = mount(
      defineComponent({
        components: { Field, FieldLabel, FieldInput },
        setup: () => ({ name: ref('시온'), item: ref('전기포트') }),
        template: `
          <Field>
            <FieldLabel>이름</FieldLabel>
            <FieldInput v-model="name" aria-invalid="true" />
          </Field>
          <Field>
            <FieldLabel>무엇을 샀나요?</FieldLabel>
            <FieldInput v-model="item" disabled />
          </Field>`,
      }),
    )

    expect(field(wrapper, '이름').attributes('aria-invalid')).toBe('true')
    expect(field(wrapper, '무엇을 샀나요?').element.disabled).toBe(true)
  })
})
