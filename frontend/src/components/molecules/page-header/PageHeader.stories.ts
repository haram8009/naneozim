import type { Meta, StoryObj } from '@storybook/vue3-vite'
import PageHeader from './PageHeader.vue'

const meta = {
  title: 'Molecules/PageHeader',
  component: PageHeader,
  args: { back: { name: 'my-items', params: { tripId: 'tokyoTrip_42' } } },
} satisfies Meta<typeof PageHeader>

export default meta
type Story = StoryObj<typeof meta>

/** 짐 수정 */
export const ItemEdit: Story = { args: { title: '짐 수정' } }

/** 짐 추가 */
export const ItemCreate: Story = { args: { title: '짐 추가' } }

/** 수하물 허용량: 닫기(X) + 가운데 제목 */
export const Close: Story = { args: { title: '수하물 허용량', close: true } }

/** 뒤로 + 가운데 제목. 초기 짐 고르기 · 방 만들기(1314:5111) */
export const Center: Story = { args: { title: '새 여행방', center: true } }
