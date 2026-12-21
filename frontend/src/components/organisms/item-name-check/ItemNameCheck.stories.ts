import type { Meta, StoryObj } from '@storybook/vue3-vite'
import ItemNameCheck from './ItemNameCheck.vue'

const meta = {
  title: 'Organisms/ItemNameCheck',
  component: ItemNameCheck,
  args: { tripId: 'okinawaTrip_7', name: '배터리', state: 'unmatched' },
} satisfies Meta<typeof ItemNameCheck>

export default meta
type Story = StoryObj<typeof meta>

/** 사전에 없는 이름(Figma 확인 필요 1314:7638). 찾기를 누르면 처음에는 외부 처리 안내가 열린다 */
export const Unmatched: Story = {}

/** 후보를 고른 뒤(1314:8051). 바꾸기는 후보 시트를 다시 연다 */
export const Chosen: Story = {
  args: { state: 'chosen', chosen: { catalogItemId: 2301, name: '보조배터리' } },
}

/** 서버가 이름 확인을 꺼 두었을 때. 찾기 링크 없이 '확인 필요'만 남는다 */
export const Off: Story = {
  args: { off: true },
}
