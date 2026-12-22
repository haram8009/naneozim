import type { Meta, StoryObj } from '@storybook/vue3-vite'
import TripInfoFields from './TripInfoFields.vue'

const meta = {
  title: 'Organisms/TripInfoFields',
  component: TripInfoFields,
  args: {
    today: '2026-12-01',
    routeHint: '반입 기준이 달라져요.',
    destination: '도쿄',
    route: 'INTERNATIONAL',
    startDate: '2026-12-03',
    endDate: '2026-12-06',
  },
  decorators: [
    () => ({ template: '<div class="flex max-w-90 flex-col gap-6 p-5"><story /></div>' }),
  ],
} satisfies Meta<typeof TripInfoFields>

export default meta
type Story = StoryObj<typeof meta>

/** 여행 정보 수정(Figma 1436:7606) */
export const Filled: Story = {}

/** 여행방 만들기 · 처음 진입(Figma 1122:5481) */
export const Empty: Story = {
  args: {
    routeHint: '짐 목록과 반입 기준이 달라져요.',
    destination: '',
    route: null,
    startDate: null,
    endDate: null,
  },
}

/** 이미 출발한 여행. 지난 출발일을 그대로 고를 수 있다. */
export const Departed: Story = { args: { today: '2026-12-04', departed: '2026-12-03' } }
