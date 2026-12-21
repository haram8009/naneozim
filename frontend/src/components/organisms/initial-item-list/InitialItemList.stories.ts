import type { Meta, StoryObj } from '@storybook/vue3-vite'
import { mockInitialItems, mockPackingSuggestion } from '@/mocks/handlers'
import InitialItemList, { type InitialItemSection } from './InitialItemList.vue'

const items = mockPackingSuggestion.items
const checked = (list: { catalogItemId: number; recommended: boolean }[]) =>
  new Set(list.filter((i) => !i.recommended).map((i) => i.catalogItemId))
const byCategory = (list: typeof items): InitialItemSection[] => [
  { id: 'shared', title: '공용 짐', items: list.filter((i) => i.category === 'SHARED') },
  { id: 'required', title: '필수 짐', items: list.filter((i) => i.category === 'REQUIRED') },
]

const meta = {
  title: 'Organisms/InitialItemList',
  component: InitialItemList,
  args: { sections: byCategory(items), checkedIds: checked(items) },
} satisfies Meta<typeof InitialItemList>

export default meta
type Story = StoryObj<typeof meta>

/** 방 만들기 · 추천 있음(1314:5111). 기본 짐은 체크, 추천 짐은 칸 끝에 체크하지 않은 채. */
export const Recommended: Story = {}

/** 방 만들기 · 불러오는 중(1314:5216). */
export const Loading: Story = {
  args: {
    sections: [
      { id: 'shared', title: '공용 짐', items: null, skeleton: ['w-30', 'w-24', 'w-35', 'w-27.5'] },
      { id: 'required', title: '필수 짐', items: null, skeleton: ['w-22.5', 'w-32.5'] },
    ],
  },
}

/** 방 만들기 · 기본 짐만(1314:5389). */
export const DefaultsOnly: Story = {
  args: { sections: byCategory(items.filter((i) => !i.recommended)) },
}

/** 참여 직후 개인 짐(1314:5713). 추천 칸과 늘 챙기는 짐 칸, 반입 주의. */
export const Personal: Story = {
  args: {
    sections: [
      {
        id: 'recommended',
        title: '오키나와라서 챙기면 좋은 짐',
        items: mockInitialItems.items.filter((i) => i.recommended),
      },
      {
        id: 'defaults',
        title: '늘 챙기는 짐',
        items: mockInitialItems.items.filter((i) => !i.recommended),
      },
    ],
    checkedIds: checked(mockInitialItems.items),
  },
}
