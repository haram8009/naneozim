import type { Meta, StoryObj } from '@storybook/vue3-vite'
import AppButton from './AppButton.vue'
import BottomCta from './BottomCta.vue'

const meta = {
  title: 'UI/BottomCta',
  component: BottomCta,
  decorators: [
    () => ({ template: '<div class="flex min-h-dvh flex-col justify-end"><story /></div>' }),
  ],
} satisfies Meta<typeof BottomCta>

export default meta
type Story = StoryObj<typeof meta>

/** {variant=button} */
export const Button: Story = {
  render: (args) => ({
    components: { BottomCta, AppButton },
    setup: () => ({ args }),
    template: '<BottomCta v-bind="args"><AppButton>여행방 만들기</AppButton></BottomCta>',
  }),
}

/** {variant=button+caption} */
export const ButtonCaption: Story = {
  args: { caption: '카카오 로그인 후 여행방에서 쓸 이름을 정해요' },
  render: Button.render,
}

/** {variant=two-buttons} + 안내 글(내 짐 수정 1122:8205) */
export const TwoButtons: Story = {
  args: { caption: '공개 여부만 바꾸면 확정은 유지돼요' },
  render: (args) => ({
    components: { BottomCta, AppButton },
    setup: () => ({ args }),
    template:
      '<BottomCta v-bind="args"><AppButton variant="quiet">짐 삭제</AppButton><AppButton>저장하기</AppButton></BottomCta>',
  }),
}
