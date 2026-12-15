import type { Meta, StoryObj } from '@storybook/vue3-vite'
import { ref } from 'vue'
import { Stepper } from '.'

const meta = { title: 'Molecules/Stepper', component: Stepper } satisfies Meta<typeof Stepper>
export default meta

function story(quantity: number): StoryObj<typeof meta> {
  return {
    args: { label: '수량', modelValue: quantity },
    render: (args) => ({
      components: { Stepper },
      setup: () => ({ args, value: ref(args.modelValue) }),
      template: `<Stepper v-model="value" :label="args.label" />`,
    }),
  }
}

/** 1이면 하나 줄이기가 잠긴다(내 짐 수정 · 개인 1122:8205) */
export const 하나 = story(1)
export const 여럿 = story(3)
