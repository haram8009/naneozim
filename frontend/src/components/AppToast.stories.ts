import type { Meta, StoryObj } from '@storybook/vue3-vite'
import AppToast from './AppToast.vue'

const meta = {
  title: 'Components/AppToast',
  component: AppToast,
} satisfies Meta<typeof AppToast>

export default meta
type Story = StoryObj<typeof meta>

export const Default: Story = {
  args: { message: '카카오 로그인에 실패했어요. 다시 시도해 주세요.' },
}

export const Short: Story = {
  args: { message: '저장했어요.' },
}

/** 아래 탭이 있는 화면: 탭 위로 띄운다. */
export const AboveTabBar: Story = {
  args: { message: '여행방을 찾을 수 없어요.', aboveTabBar: true },
}

export const Empty: Story = {
  args: { message: null },
}
