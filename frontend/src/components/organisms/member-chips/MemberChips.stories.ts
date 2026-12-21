import type { Meta, StoryObj } from '@storybook/vue3-vite'
import { ref } from 'vue'
import MemberChips from './MemberChips.vue'

const four = [
  { memberId: 1, name: '시온' },
  { memberId: 2, name: '하람' },
  { memberId: 3, name: '민지' },
  { memberId: 4, name: '준호' },
]
const six = [...four, { memberId: 5, name: '서연' }, { memberId: 6, name: '도윤' }]

const meta = {
  title: 'Organisms/MemberChips',
  component: MemberChips,
} satisfies Meta<typeof MemberChips>

export default meta
type Story = StoryObj<typeof meta>

function story(args: Story['args']): Story {
  return {
    args,
    render: (args) => ({
      components: { MemberChips },
      setup: () => ({ args, value: ref(args.modelValue) }),
      template: '<div class="p-5"><MemberChips v-bind="args" v-model="value" /></div>',
    }),
  }
}

/** 누가 냈나요?(Forms/Select chip · single) */
export const Payer = story({ legend: '누가 냈나요?', members: four, modelValue: 1 })

/** 나눌 사람(Forms/Select chip · multi). 민지를 뺀 세 명 */
export const ShareMembers = story({
  legend: '나눌 사람',
  summary: '3명, 1명당 33,333원 (남는 1원은 시온)',
  members: four,
  modelValue: [1, 2, 4],
})

/** 여섯 명이면 다섯째부터 다음 줄로 간다(log 12/13) */
export const SixMembers = story({
  legend: '나눌 사람',
  summary: '6명 전원',
  members: six,
  modelValue: [1, 2, 3, 4, 5, 6],
})

/** 읽기 전용 결제자: 고른 사람만 보인다(Figma 1122:9954) */
export const ReadonlyPayer = story({
  legend: '누가 냈나요?',
  members: four,
  modelValue: 1,
  readonly: true,
})

/** 읽기 전용 나눌 사람 */
export const ReadonlyShareMembers = story({
  legend: '나눌 사람',
  summary: '4명, 1명당 7,500원',
  members: four,
  modelValue: [1, 2, 3, 4],
  readonly: true,
})

/** 지출을 고칠 때 원래 있던 나간 멤버: 빼도 '나감'과 함께 남아 다시 넣을 수 있다(S22, log 12/21) */
export const KeptLeftMember = story({
  legend: '나눌 사람',
  summary: '3명, 1명당 10,000원',
  members: four.map((m) => (m.memberId === 4 ? { ...m, left: true } : m)),
  modelValue: [1, 2, 3],
  kept: [1, 2, 3, 4],
})

/** 나눌 사람이 한 명만 남음: 그 칩은 뺄 수 없다(log 12/13) */
export const LastShareMember = story({
  legend: '나눌 사람',
  summary: '1명, 1명당 40,000원',
  members: four,
  modelValue: [2],
})
