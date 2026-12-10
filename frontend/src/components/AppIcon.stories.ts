import type { Meta, StoryObj } from '@storybook/vue3-vite'
import bag from '@/assets/icons/bag.svg'
import users from '@/assets/icons/users.svg'
import AppIcon from './AppIcon.vue'

const meta = {
  title: 'Components/AppIcon',
  component: AppIcon,
  decorators: [() => ({ template: '<div class="p-5"><story /></div>' })],
} satisfies Meta<typeof AppIcon>

export default meta
type Story = StoryObj<typeof meta>

/** 크기는 size-…, 색은 글자색을 따른다. */
export const Ink: Story = { args: { src: users, class: 'size-6.5 text-ink-2' } }
export const Brand: Story = { args: { src: bag, class: 'size-6.5 text-brand' } }
