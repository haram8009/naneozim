import type { Meta, StoryObj } from '@storybook/vue3-vite'
import { createPinia, setActivePinia } from 'pinia'
import { mockCarriagePreview } from '@/mocks/handlers'
import CarriageBlockSheet from './CarriageBlockSheet.vue'

const meta = {
  title: 'Organisms/CarriageBlockSheet',
  component: CarriageBlockSheet,
  // 규정 상세의 오류 처리가 토스트 스토어를 쓴다.
  render: (args) => ({
    components: { CarriageBlockSheet },
    setup() {
      setActivePinia(createPinia())
      return { args }
    },
    template: '<CarriageBlockSheet v-bind="args" />',
  }),
  args: {
    tripId: 'tokyoTrip_42',
    block: {
      name: '폭죽',
      saved: false,
      location: 'CABIN',
      verdict: mockCarriagePreview('폭죽').carriage.CABIN,
    },
  },
} satisfies Meta<typeof CarriageBlockSheet>

export default meta
type Story = StoryObj<typeof meta>

/** 품목 자체가 금지 (Figma 1471:49601) */
export const Prohibited: Story = {}

/** 용량이 기준을 넘어 막힘. 저장된 짐을 고치던 중 */
export const OverCapacity: Story = {
  args: {
    block: {
      name: '보조배터리',
      saved: true,
      location: 'CABIN',
      verdict: mockCarriagePreview('보조배터리', 1, { batteryWh: 200 }).carriage.CABIN,
    },
  },
}
