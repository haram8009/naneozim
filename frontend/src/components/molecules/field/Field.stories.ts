import type { Meta, StoryObj } from '@storybook/vue3-vite'
import { ref } from 'vue'
import { Field, FieldHint, FieldInput, FieldLabel, FieldTextarea } from '.'

const meta = {
  title: 'Molecules/Field',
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

/** 칸 안 오른쪽 단위: 수하물 허용량(1122:7825)의 무게 칸 */
export const WithUnit: Story = {
  render: () => ({
    components: { Field, FieldLabel, FieldInput },
    setup: () => ({ kg: ref('') }),
    template: `
      <div class="p-5"><Field>
        <FieldLabel>기내 허용 무게</FieldLabel>
        <FieldInput v-model="kg" unit="kg" inputmode="decimal" placeholder="예: 7" />
      </Field></div>`,
  }),
}

/** 빈 칸의 예시 글자: 이름 입력(1122:5444)의 '예: 준호' */
export const Placeholder: Story = {
  render: () => ({
    components: { Field, FieldLabel, FieldInput },
    setup: () => ({ name: ref('') }),
    template: `
      <div class="p-5"><Field>
        <FieldLabel>이름</FieldLabel>
        <FieldInput v-model="name" placeholder="예: 준호" />
      </Field></div>`,
  }),
}

/**
 * Figma Input state=error: aria-invalid면 danger 테두리(이름 입력 · 중복 오류 1122:6435의 칸).
 * 안내 글에 error를 주면 빨간 글자로 이유를 알린다.
 */
export const Invalid: Story = {
  render: () => ({
    components: { Field, FieldLabel, FieldInput, FieldHint },
    setup: () => ({ name: ref('시온') }),
    template: `
      <div class="p-5"><Field>
        <FieldLabel>이름</FieldLabel>
        <FieldInput v-model="name" aria-invalid="true" unit="2/10" />
        <FieldHint error>이미 쓰고 있는 이름이에요</FieldHint>
      </Field></div>`,
  }),
}

/** Figma Input interaction=disabled: line 테두리와 muted 글자(구매 금액 입력 1122:9483의 '무엇을 샀나요?') */
export const Disabled: Story = {
  render: () => ({
    components: { Field, FieldLabel, FieldInput },
    setup: () => ({ name: ref('전기포트 (공용 짐)') }),
    template: `
      <div class="p-5"><Field>
        <FieldLabel>무엇을 샀나요?</FieldLabel>
        <FieldInput v-model="name" disabled />
      </Field></div>`,
  }),
}

/** 여러 줄 칸과 글자 수: 의견 보내기(1414:31502)의 '내용' */
export const Multiline: Story = {
  render: () => ({
    components: { Field, FieldLabel, FieldTextarea },
    setup: () => ({ text: ref('짐을 저장하고 돌아오면 목록이 맨 위로 올라가요.') }),
    template: `
      <div class="p-5"><Field>
        <FieldLabel>내용</FieldLabel>
        <FieldTextarea v-model="text" :maxlength="1000" />
      </Field></div>`,
  }),
}
