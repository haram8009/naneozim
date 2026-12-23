import type { Meta, StoryObj } from '@storybook/vue3-vite'
import { mockMyItems } from '@/mocks/handlers'
import { draft, reviewRows } from './photo'
import PhotoReview from './PhotoReview.vue'

const items = mockMyItems()
  .items.map(({ item }) => item)
  .filter((i) => i.category === 'PERSONAL')
const rows = [
  draft({ name: '옷', quantity: 1, uncertain: false, candidates: [{ itemId: 202, version: 0 }] }),
  draft({ name: '칫솔', quantity: 1, uncertain: false, candidates: [] }),
]
const meta = {
  component: PhotoReview,
  args: {
    items,
    results: reviewRows(rows, items),
    total: 2,
    checks: 1,
    creates: 1,
    disabled: false,
  },
} satisfies Meta<typeof PhotoReview>
export default meta
export const Ready: StoryObj<typeof meta> = {}
export const NeedsReview: StoryObj<typeof meta> = {
  args: {
    results: reviewRows(
      [...rows, draft({ name: '티셔츠', quantity: 2, uncertain: true, candidates: [] })],
      items,
    ),
  },
}
