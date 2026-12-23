import type { Meta, StoryObj } from '@storybook/vue3-vite'
import TripInfoFields from './TripInfoFields.vue'

const meta = {
  title: 'Organisms/TripInfoFields',
  component: TripInfoFields,
  args: {
    today: '2026-12-01',
    routeHint: '반입 기준이 달라져요.',
    tripName: '우리들의 졸업 여행',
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
    creating: true,
    tripName: '',
    destination: '',
    route: null,
    startDate: null,
    endDate: null,
  },
}

/** 이미 출발한 여행. 지난 출발일을 그대로 고를 수 있다. */
export const Departed: Story = { args: { today: '2026-12-04', departed: '2026-12-03' } }

/** 여행 정보 수정 · 국내국제 변경(Figma 1436:7679) */
export const RouteChanged: Story = {
  args: {
    route: 'DOMESTIC',
    routeHint: '저장하면 반입 기준이 달라져서 모두의 확정이 풀려요.',
  },
}

/** 고른 출발일이 그사이 지난 날이 됐다. */
export const DateError: Story = {
  args: { today: '2026-12-04', dateError: '출발일은 오늘이나 이후여야 해요' },
}
