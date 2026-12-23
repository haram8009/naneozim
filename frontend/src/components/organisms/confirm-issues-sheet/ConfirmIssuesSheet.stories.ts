import type { Meta, StoryObj } from '@storybook/vue3-vite'
import ConfirmIssuesSheet from './ConfirmIssuesSheet.vue'

const meta = {
  title: 'Organisms/ConfirmIssuesSheet',
  component: ConfirmIssuesSheet,
} satisfies Meta<typeof ConfirmIssuesSheet>

export default meta
type Story = StoryObj<typeof meta>

/** 위험 물품 경고 두 개(1127:5452) */
export const Carriage: Story = {
  args: {
    rows: [
      { key: 'item-201', name: '보조배터리 10000mAh', reason: '위탁에 넣을 수 없어요' },
      { key: 'item-205', name: '무선 고데기', reason: '위탁에 넣을 수 없어요' },
    ],
  },
}

/** 무게 초과와 확인 필요. 초과는 이름 자리에 가방 이름 */
export const OverweightAndReview: Story = {
  args: {
    rows: [
      { key: 'over-CABIN', name: '기내', reason: '0.5 kg 넘어요' },
      { key: 'over-CHECKED', name: '위탁', reason: '0.8 kg 넘어요' },
      { key: 'item-206', name: '샴푸 200ml', reason: '확인 필요' },
    ],
  },
}

/** 줄이 많아 목록만 스크롤 */
export const ManyRows: Story = {
  args: {
    rows: Array.from({ length: 24 }, (_, i) => ({
      key: `item-${i}`,
      name: `보조배터리 ${i + 1}`,
      reason: '위탁에 넣을 수 없어요',
    })),
  },
}

/** 확정하는 중: 버튼 잠김 */
export const Busy: Story = { args: { ...Carriage.args, busy: true } }

export const Unresolved: Story = { args: { ...Carriage.args, blocked: true, result: true } }
export const Done: Story = { args: { rows: [], result: true } }
