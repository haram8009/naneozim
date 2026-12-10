import type { Meta, StoryObj } from '@storybook/vue3-vite'
import ConfirmSheet from './ConfirmSheet.vue'

const meta = {
  title: 'Components/ConfirmSheet',
  component: ConfirmSheet,
  args: { confirmLabel: '지우기' },
} satisfies Meta<typeof ConfirmSheet>

export default meta
type Story = StoryObj<typeof meta>

/** 개인 짐 삭제 확인(1122:8561) */
export const PersonalItem: Story = {
  args: {
    title: '보조배터리 10000mAh를 지울까요?',
    body: ['내 짐에서 사라져요. 목록을 확정했다면 확정이 풀려요.'],
  },
}

/** 필수 짐 삭제 확인(1122:9019) */
export const RequiredItem: Story = {
  args: {
    title: '여권을 지울까요?',
    body: ['모두의 필수 목록에서 사라져요.', '다른 멤버가 이미 체크했어도 함께 사라져요.'],
  },
}

/** 지우는 중: 확인 버튼 잠김 */
export const Busy: Story = { args: { ...RequiredItem.args, busy: true } }
