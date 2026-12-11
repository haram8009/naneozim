import type { Meta, StoryObj } from '@storybook/vue3-vite'
import { ref } from 'vue'
import { Field, FieldHint, FieldInput, FieldLabel } from '.'

const meta = {
  title: 'UI/Field',
  component: Field,
} satisfies Meta<typeof Field>

export default meta
type Story = StoryObj<typeof meta>

/** 이름표 + 글자 칸 */
export const Default: Story = {
  render: () => ({
    components: { Field, FieldLabel, FieldInput },
    setup: () => ({ name: ref('보조배터리 10000mAh') }),
    template: `
      <div class="p-5"><Field>
        <FieldLabel>이름</FieldLabel>
        <FieldInput v-model="name" maxlength="20" />
      </Field></div>`,
  }),
}

/** 칸 아래 안내 글: 내 짐 수정 · 필수의 이름 칸 */
export const WithHint: Story = {
  render: () => ({
    components: { Field, FieldLabel, FieldInput, FieldHint },
    setup: () => ({ name: ref('여권') }),
    template: `
      <div class="p-5"><Field>
        <FieldLabel>이름</FieldLabel>
        <FieldInput v-model="name" maxlength="20" />
        <FieldHint>이름을 바꾸면 모두의 목록에서 바뀌어요.<br />수량과 무게는 내 것만 바뀌어요.</FieldHint>
      </Field></div>`,
  }),
}
