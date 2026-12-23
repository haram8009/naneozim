import type { Meta, StoryObj } from '@storybook/vue3-vite'
import { mockCarriagePreview } from '@/mocks/handlers'
import { carriageFix } from '@/utils/carriageFix'
import CarriageFixSheet from './CarriageFixSheet.vue'

/** 보조배터리를 `quantity`개 넣고, 이미 `mine`개가 있을 때의 시트 */
function fix(location: 'CABIN' | 'CHECKED', quantity: number, mine: number) {
  const { carriage } = mockCarriagePreview('보조배터리', quantity + mine)
  return carriageFix({
    name: '보조배터리',
    location,
    quantity,
    weightG: 200,
    carriage,
    bags: null,
  })!
}

const meta = {
  title: 'Organisms/CarriageFixSheet',
  component: CarriageFixSheet,
} satisfies Meta<typeof CarriageFixSheet>

export default meta
type Story = StoryObj<typeof meta>

/** 위치 변경(1453:8971) */
export const Location: Story = { args: { fix: fix('CHECKED', 1, 0) } }

/** 합산 수량 초과(1453:9042) */
export const Quantity: Story = { args: { fix: fix('CABIN', 2, 1) } }

/** 이미 한도가 참: 수량 변경 대신 돌아가기 */
export const Full: Story = { args: { fix: fix('CABIN', 1, 2) } }
