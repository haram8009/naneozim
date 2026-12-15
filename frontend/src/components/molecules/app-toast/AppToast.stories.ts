import type { Meta, StoryObj } from '@storybook/vue3-vite'
import AppToast from './AppToast.vue'
import ConfirmSheet from '@/components/molecules/confirm-sheet/ConfirmSheet.vue'

const meta = {
  title: 'Molecules/AppToast',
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

/** 하단 시트가 열린 채 실패해도 토스트는 시트와 어두운 바탕 위에 보인다(#195). */
export const OverSheet: Story = {
  args: { message: '지출을 저장하지 못했어요. 다시 시도해 주세요.' },
  render: (args) => ({
    components: { AppToast, ConfirmSheet },
    setup: () => ({ args }),
    template: `
      <ConfirmSheet title="여권을 지울까요?" :body="['모두의 필수 목록에서 사라져요.']" confirm-label="지우기" />
      <AppToast v-bind="args" />`,
  }),
}
