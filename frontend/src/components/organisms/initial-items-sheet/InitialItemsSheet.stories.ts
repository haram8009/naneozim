import type { Meta, StoryObj } from '@storybook/vue3-vite'
import { mockInitialItems, mockSavedCandidate } from '@/mocks/handlers'
import InitialItemsSheet from './InitialItemsSheet.vue'

const meta = {
  title: 'Organisms/InitialItemsSheet',
  component: InitialItemsSheet,
  args: { items: mockInitialItems.items, destination: '오키나와' },
} satisfies Meta<typeof InitialItemsSheet>

export default meta
type Story = StoryObj<typeof meta>

/** 참여 직후(1314:5713). 추천 칸과 늘 챙기는 짐 칸. */
export const Recommended: Story = {}

/** 받침이 있는 목적지는 '이라서'. */
export const FinalConsonant: Story = { args: { destination: '부산' } }

/** 추천 없는 방(1314:6693). 늘 챙기는 짐만, 설정 버튼 하나. */
export const DefaultsOnly: Story = {
  args: { items: mockInitialItems.items.filter((i) => !i.recommended) },
}

/** 보내는 중. 버튼을 잠그고 닫지 않는다. */
export const Busy: Story = { args: { busy: true } }

export const Saved: Story = {
  args: {
    picker: {
      tripId: 'tokyoTrip_42',
      candidates: Array.from({ length: 7 }, (_, i) => mockSavedCandidate(i + 1)),
    },
  },
}
