import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import { defineComponent, nextTick, ref } from 'vue'
import { Field, FieldHint, FieldInput, FieldLabel } from '@/components/ui/field'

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

  it('고친 값을 v-model로 돌려주고, .number면 숫자로 바꾼다', async () => {
    const wrapper = mount(Form)

    await field(wrapper, '이름').setValue('카메라')
    await field(wrapper, '수량').setValue('3')

    expect(wrapper.vm.name).toBe('카메라')
    expect(wrapper.vm.quantity).toBe(3)
  })
})
