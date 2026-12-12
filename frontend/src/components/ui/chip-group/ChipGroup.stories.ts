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

function gridStory(selected: number | number[], readonly = false): Story {
  return {
    args: { legend: Array.isArray(selected) ? '나눌 사람' : '누가 냈나요?', modelValue: selected },
    render: (args) => ({
      components: { ChipGroup, Chip },
      setup: () => ({ args, value: ref(args.modelValue), readonly }),
      template: `
        <div class="p-5"><ChipGroup v-model="value" :legend="args.legend" layout="grid" :min="1" :readonly="readonly">
          <Chip :value="1">시온</Chip>
          <Chip :value="2">하람</Chip>
          <Chip :value="3">민지</Chip>
          <Chip :value="4">준호</Chip>
          <Chip :value="5">서연</Chip>
        </ChipGroup></div>`,
    }),
  }
}

/** 네 칸 같은 폭, 하나 고름(지출의 '누가 냈나요?'). 다섯째부터 다음 줄 */
export const GridSingle = gridStory(1)

/** 여러 개 고름(Forms/Select chip · multi). 마지막 한 명은 뺄 수 없다(min 1) */
export const GridMulti = gridStory([1, 2, 4])

/** 읽기 전용: 눌러도 바뀌지 않는다 */
export const GridReadonly = gridStory([1, 2, 3, 4, 5], true)
