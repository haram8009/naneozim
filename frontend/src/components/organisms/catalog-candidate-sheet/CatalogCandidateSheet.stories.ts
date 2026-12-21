import type { Meta, StoryObj } from '@storybook/vue3-vite'
import CatalogCandidateSheet from './CatalogCandidateSheet.vue'

const meta = {
  title: 'Organisms/CatalogCandidateSheet',
  component: CatalogCandidateSheet,
  args: {
    name: '배터리',
    candidates: [{ catalogItemId: 2301, name: '보조배터리' }],
    keepsDetail: false,
  },
} satisfies Meta<typeof CatalogCandidateSheet>

export default meta
type Story = StoryObj<typeof meta>

/** '배터리'의 후보(Figma 후보 고르기 1314:7845). 이름 바꾸기는 기본으로 꺼 둔다 */
export const Default: Story = {}

/** 숫자가 있는 이름(1314:7980). 이름 바꾸기를 묻지 않는다 */
export const KeepsDetail: Story = { args: { name: '샤오미 배터리 20000mAh', keepsDetail: true } }

/** 서버가 줄 수 있는 가장 많은 후보 3개 */
export const ThreeCandidates: Story = {
  args: {
    name: '선크림',
    candidates: [
      { catalogItemId: 1101, name: '선크림' },
      { catalogItemId: 1102, name: '선스틱' },
      { catalogItemId: 1103, name: '로션' },
    ],
  },
}

/** [바꾸기]로 다시 연 시트(고른 뒤 판정 1314:8051). 전에 고른 후보를 골라 둔다 */
export const Reopened: Story = {
  args: {
    candidates: [
      { catalogItemId: 2301, name: '보조배터리' },
      { catalogItemId: 2302, name: '카메라 배터리' },
    ],
    chosenId: 2302,
  },
}
