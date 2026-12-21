import type { Meta, StoryObj } from '@storybook/vue3-vite'
import MemberAvatar from './MemberAvatar.vue'

const meta = {
  title: 'Organisms/MemberAvatar',
  component: MemberAvatar,
  decorators: [() => ({ template: '<div class="p-5"><story /></div>' })],
} satisfies Meta<typeof MemberAvatar>

export default meta
type Story = StoryObj<typeof meta>

/** member-1 ~ member-6. 일곱 번째 멤버부터 다시 member-1. */
export const Member1: Story = { args: { name: '시온', colorIndex: 0 } }
export const Member2: Story = { args: { name: '하람', colorIndex: 1 } }
export const Member3: Story = { args: { name: '민지', colorIndex: 2 } }
export const Member4: Story = { args: { name: '준호', colorIndex: 3 } }
export const Member5: Story = { args: { name: '서연', colorIndex: 4 } }
export const Member6: Story = { args: { name: '도윤', colorIndex: 5 } }

/** 담당자 고르기 줄의 큰 아바타 */
export const Medium: Story = { args: { name: '시온', colorIndex: 0, size: 'md' } }

/** 여행방 관리 멤버 줄의 아바타(1304:5538) */
export const Large: Story = { args: { name: '시온', colorIndex: 0, size: 'lg' } }
