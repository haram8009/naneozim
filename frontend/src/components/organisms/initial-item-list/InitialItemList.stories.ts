import type { Meta, StoryObj } from '@storybook/vue3-vite'
import { mockPackingSuggestion } from '@/mocks/handlers'
import InitialItemList from './InitialItemList.vue'

const items = mockPackingSuggestion.items
const defaults = new Set(items.filter((i) => !i.recommended).map((i) => i.catalogItemId))

const meta = {
  title: 'Organisms/InitialItemList',
  component: InitialItemList,
  args: { items, checkedIds: defaults, categories: ['SHARED', 'REQUIRED'] },
} satisfies Meta<typeof InitialItemList>

export default meta
type Story = StoryObj<typeof meta>

/** 추천 있음(1314:5111). 기본 짐은 체크, 추천 짐은 칸 끝에 체크하지 않은 채. */
export const Recommended: Story = {}

/** 불러오는 중(1314:5216). */
export const Loading: Story = { args: { items: null } }

/** 기본 짐만(1314:5389). */
export const DefaultsOnly: Story = { args: { items: items.filter((i) => !i.recommended) } }

/** 반입 규칙이 있는 짐은 줄 끝에 '반입 주의'. */
export const CarriageCaution: Story = {
  args: {
    items: [
      ...items.filter((i) => i.category === 'SHARED'),
      {
        catalogItemId: 9,
        name: '손소독제',
        category: 'SHARED',
        quantity: 2,
        recommended: true,
        carriageCaution: true,
      },
    ],
  },
}
