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
export const Group: Story = {
  args: { value: null, name: 'who', modelValue: null },
  render: () => ({
    components: { Radio },
    setup: () => ({ picked: ref<number | null>(2) }),
    template: `
      <div class="flex flex-col gap-3 p-5">
        <label class="flex items-center justify-between text-16 text-ink">아직 미정 <Radio v-model="picked" name="who" :value="null" /></label>
        <label class="flex items-center justify-between text-16 text-ink">하람 <Radio v-model="picked" name="who" :value="2" /></label>
      </div>`,
  }),
}
