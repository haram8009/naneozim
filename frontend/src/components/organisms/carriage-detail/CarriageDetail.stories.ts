import type { Meta, StoryObj } from '@storybook/vue3-vite'
import { mockCarriagePreview } from '@/mocks/handlers'
import CarriageDetail from './CarriageDetail.vue'

const { CABIN, CHECKED } = mockCarriagePreview('보조배터리').carriage

const meta = {
  title: 'Organisms/CarriageDetail',
  component: CarriageDetail,
  args: { name: '보조배터리', location: 'CHECKED', verdict: CHECKED, route: 'INTERNATIONAL' },
} satisfies Meta<typeof CarriageDetail>

export default meta
type Story = StoryObj<typeof meta>

/** 이 위치에 금지 */
export const Forbidden: Story = {}

/** 조건부 허용: 사유 없이 규칙 문구만 */
export const Limited: Story = { args: { location: 'CABIN', verdict: CABIN } }

/** 용량을 몰라 판정하지 못함: 필요 정보와 입력 버튼 */
export const ConditionRequired: Story = {
  args: {
    location: 'CABIN',
    verdict: mockCarriagePreview('보조배터리', 1, {}).carriage.CABIN,
    fields: ['BATTERY_WH'],
  },
}

/** 확인 필요이고 출처가 없음. 노선은 아직 불러오는 중 */
export const NeedsReview: Story = {
  args: {
    name: '드론 배터리',
    verdict: mockCarriagePreview('드론 배터리').carriage.CHECKED,
    route: null,
  },
}
