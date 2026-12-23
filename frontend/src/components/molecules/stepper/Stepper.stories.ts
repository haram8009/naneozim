import type { Meta, StoryObj } from '@storybook/vue3-vite'
import { ref } from 'vue'
import { Stepper } from '.'

const meta = { title: 'Molecules/Stepper', component: Stepper } satisfies Meta<typeof Stepper>
export default meta

function story(quantity: number, inline = false): StoryObj<typeof meta> {
  return {
    args: { label: '수량', modelValue: quantity, inline },
    render: (args) => ({
      components: { Stepper },
      setup: () => ({ args, value: ref(args.modelValue) }),
      template: `<Stepper v-model="value" :label="args.label" :inline="args.inline" />`,
    }),
  }
}

/** 1이면 하나 줄이기가 잠긴다(내 짐 수정 · 개인 1386:7143) */
export const 하나 = story(1)
export const 여럿 = story(3)
/** 이름표와 칸을 한 줄로(자주 챙기는 짐 1453:9669) */
export const 한_줄 = story(1, true)
