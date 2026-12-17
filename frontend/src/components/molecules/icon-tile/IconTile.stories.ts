import type { Meta, StoryObj } from '@storybook/vue3-vite'
import dryer from '@/assets/icons/dryer.svg'
import passport from '@/assets/icons/passport.svg'
import receipt from '@/assets/icons/receipt.svg'
import IconTile from './IconTile.vue'

const meta = {
  title: 'Molecules/IconTile',
  component: IconTile,
  args: { src: dryer },
} satisfies Meta<typeof IconTile>

export default meta
type Story = StoryObj<typeof meta>

/** 공개한 짐 줄: 이름으로 고른 짐 아이콘 */
export const Item: Story = {}

/** 안 챙긴 필수 짐 줄: 빨간 느낌표 */
export const Alert: Story = { args: { src: passport, alert: true } }

/** 경비의 지출 줄 */
export const Expense: Story = { args: { src: receipt } }
