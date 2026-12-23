import type { Meta, StoryObj } from '@storybook/vue3-vite'
import DistributionStatusSheet from './DistributionStatusSheet.vue'

const meta = {
  title: 'Organisms/DistributionStatusSheet',
  component: DistributionStatusSheet,
  parameters: { layout: 'fullscreen' },
  args: { state: 'membersChanged' },
  argTypes: {
    state: {
      control: 'select',
      options: ['membersChanged', 'expired', 'applying', 'blocked', 'warning', 'confirmed'],
    },
  },
} satisfies Meta<typeof DistributionStatusSheet>

export default meta
type Story = StoryObj<typeof meta>

export const MembersChanged: Story = { name: '31 참여자 변경' }
export const Expired: Story = { name: '32 미리보기 만료', args: { state: 'expired' } }
export const Applying: Story = { name: '33 분배 적용 중', args: { state: 'applying' } }
export const Blocked: Story = { name: '34 확정 차단', args: { state: 'blocked' } }
export const Warning: Story = { name: '35 주의 재확인', args: { state: 'warning' } }
export const Confirmed: Story = { name: '36 확정 유지', args: { state: 'confirmed' } }
