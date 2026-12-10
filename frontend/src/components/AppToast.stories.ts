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

export const Empty: Story = {
  args: { message: null },
}
