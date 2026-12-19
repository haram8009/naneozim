import type { Meta, StoryObj } from '@storybook/vue3-vite'
import Tag from './Tag.vue'

const meta = {
  title: 'Atoms/Tag',
  component: Tag,
  render: (args) => ({
    components: { Tag },
    setup: () => ({ args, label: args.variant === 'solid' ? '새 방장' : '나감' }),
    template: `<p class="flex items-center gap-1 text-16 text-ink">하람 <Tag v-bind="args">{{ label }}</Tag></p>`,
  }),
} satisfies Meta<typeof Tag>

export default meta
type Story = StoryObj<typeof meta>

/** 나간 멤버(경비 · 나간 멤버 1304:6480). */
export const Soft: Story = { args: { variant: 'soft' } }

/** 바뀐 방장을 처음 볼 때(여행방 홈 · 새 방장 1304:6364). */
export const Solid: Story = { args: { variant: 'solid' } }
