import type { Meta, StoryObj } from '@storybook/vue3-vite'
import { ref } from 'vue'
import Radio from './Radio.vue'

const meta = {
  title: 'Atoms/Radio',
  component: Radio,
} satisfies Meta<typeof Radio>

export default meta
type Story = StoryObj<typeof meta>

/** 감싸는 label이 줄 전체를 누르게 한다(담당자 고르기 1127:6500). */
export const Unchecked: Story = {
  args: { value: 2, name: 'who', modelValue: null },
  render: (args) => ({
    components: { Radio },
    setup: () => ({ args, picked: ref(args.modelValue) }),
    template: `
      <label class="flex min-h-11 cursor-pointer items-center justify-between p-5 text-16 text-ink">
        하람 <Radio v-model="picked" :name="args.name" :value="args.value" />
      </label>`,
  }),
}

export const Checked: Story = { ...Unchecked, args: { value: 2, name: 'who', modelValue: 2 } }
