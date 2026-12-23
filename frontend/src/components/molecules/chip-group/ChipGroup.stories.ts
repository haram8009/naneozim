import type { Meta, StoryObj } from '@storybook/vue3-vite'
import { ref } from 'vue'
import { Chip, ChipGroup } from '.'

const meta = {
  title: 'Molecules/ChipGroup',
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

function gridStory(selected: number | number[], readonly = false, count = 5): Story {
  return {
    args: { legend: Array.isArray(selected) ? '나눌 사람' : '누가 냈나요?', modelValue: selected },
    render: (args) => ({
      components: { ChipGroup, Chip },
      setup: () => ({
        args,
        value: ref(args.modelValue),
        readonly,
        names: ['시온', '하람', '민지', '준호', '서연'].slice(0, count),
      }),
      template: `
        <div class="p-5"><ChipGroup v-model="value" :legend="args.legend" layout="grid" :min="Array.isArray(value) ? 1 : 0" :readonly="readonly">
          <Chip v-for="(name, index) in names" :key="name" :value="index + 1">{{ name }}</Chip>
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

/** 여러 개 고름에서 한 명만 남음: 그 칩은 뺄 수 없다(aria-disabled) */
export const GridMultiLastOne = gridStory([2])

/** 읽기 전용 하나 고름: 지출 상세 · 읽기 전용(1122:9954)의 '누가 냈나요?'. 고른 사람 칩 하나만 둔다 */
export const GridSingleReadonly = gridStory(1, true, 1)

/** 글자 길이만큼의 폭(의견 보내기 1414:31421의 종류) */
export const Wrap: Story = {
  args: { legend: '어떤 의견인가요?', modelValue: '불편' },
  render: (args) => ({
    components: { ChipGroup, Chip },
    setup: () => ({
      args,
      value: ref(args.modelValue),
      labels: ['오류', '불편', '제안', '좋았던 점'],
    }),
    template: `
      <div class="p-5"><ChipGroup v-model="value" :legend="args.legend" layout="wrap">
        <Chip v-for="label in labels" :key="label" :value="label">{{ label }}</Chip>
      </ChipGroup></div>`,
  }),
}
