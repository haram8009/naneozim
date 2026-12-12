import type { Meta, StoryObj } from '@storybook/vue3-vite'
import MemberChip from './MemberChip.vue'

const meta = {
  title: 'Components/MemberChip',
  component: MemberChip,
  decorators: [() => ({ template: '<div class="flex p-5"><story /></div>' })],
} satisfies Meta<typeof MemberChip>

export default meta
type Story = StoryObj<typeof meta>

export const Default: Story = { args: { name: '시온', colorIndex: 0 } }

/** 이름이 길 때(10자) */
export const LongName: Story = { args: { name: '가나다라마바사아자차', colorIndex: 2 } }
