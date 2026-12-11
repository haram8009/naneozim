import type { Meta, StoryObj } from '@storybook/vue3-vite'
import { ref } from 'vue'
import { Chip, ChipGroup } from '.'

const meta = {
  title: 'UI/ChipGroup',
  component: ChipGroup,
} satisfies Meta<typeof ChipGroup>

export default meta
type Story = StoryObj<typeof meta>

function story(selected: string | null): Story {
  return {
    args: { legend: '어디에 넣나요?', modelValue: selected },
    render: (args) => ({
      components: { ChipGroup, Chip },
      setup: () => ({ args, location: ref(args.modelValue) }),
      template: `
        <div class="p-5"><ChipGroup v-model="location" :legend="args.legend">
          <Chip value="CABIN">기내</Chip>
          <Chip value="CHECKED">위탁</Chip>
          <Chip value="ON_BODY">몸에 지님</Chip>
        </ChipGroup></div>`,
    }),
  }
}

/** 하나 고름(Forms/Select chip · single · selected) */
export const Selected = story('CHECKED')

/** 아직 고르지 않음: 짐 추가 처음 */
export const NoneSelected = story(null)
