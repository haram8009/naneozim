import type { Meta, StoryObj } from '@storybook/vue3-vite'
import Switch from './Switch.vue'

const meta = {
  title: 'Atoms/Switch',
  component: Switch,
} satisfies Meta<typeof Switch>

export default meta
type Story = StoryObj<typeof meta>

export const Off: Story = { args: { on: false } }

export const On: Story = { args: { on: true } }
