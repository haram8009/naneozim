import type { Meta, StoryObj } from '@storybook/vue3-vite'
import AppButton from './AppButton.vue'

const meta = {
  title: 'UI/AppButton',
  component: AppButton,
  render: (args) => ({
    components: { AppButton },
    setup: () => ({ args }),
    template: '<AppButton v-bind="args">여행방 만들기</AppButton>',
  }),
  decorators: [() => ({ template: '<div class="p-5"><story /></div>' })],
} satisfies Meta<typeof AppButton>

export default meta
type Story = StoryObj<typeof meta>

/** Figma Button {type=primary, interaction=default} */
export const Primary: Story = {}

/** {type=quiet} */
export const Quiet: Story = { args: { variant: 'quiet' } }

/** {type=primary, interaction=disabled}: 빈 칸이 있을 때 */
export const Disabled: Story = { args: { disabled: true } }

/** {type=quiet, interaction=disabled} */
export const QuietDisabled: Story = { args: { variant: 'quiet', disabled: true } }

/** 보내는 동안: 잠그고 aria-busy */
export const Busy: Story = { args: { busy: true } }
