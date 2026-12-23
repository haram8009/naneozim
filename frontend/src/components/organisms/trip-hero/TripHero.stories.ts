import type { Meta, StoryObj } from '@storybook/vue3-vite'
import { mockTripHome } from '@/mocks/handlers'
import TripHero from './TripHero.vue'

const { trip } = mockTripHome('tokyoTrip_42')

const meta = {
  title: 'Organisms/TripHero',
  component: TripHero,
  decorators: [() => ({ template: '<div class="p-5"><story /></div>' })],
} satisfies Meta<typeof TripHero>

export default meta
type Story = StoryObj<typeof meta>

export const Default: Story = { args: { trip, memberCount: 4 } }

/** 여행방 홈. 누르면 방 정보로 간다 */
export const Banner: Story = { args: { trip, memberCount: 4, shape: 'banner', chevron: true } }

/** 달이 바뀌는 여행 */
export const AcrossMonths: Story = {
  args: {
    trip: { ...trip, startDate: '2026-12-30', endDate: '2027-01-02', dDay: 20 },
    memberCount: 2,
  },
}

/** 출발 당일 */
export const DDay: Story = { args: { trip: { ...trip, dDay: 0 }, memberCount: 4 } }

/** 출발 다음 날부터 종료일까지 (종료일을 먼 뒤로 두어 언제 열어도 여행 중) */
export const Traveling: Story = {
  args: {
    trip: { ...trip, startDate: '2026-12-01', endDate: '2099-12-31', dDay: -1 },
    memberCount: 4,
  },
}

/** 종료일이 지나면 배지를 숨긴다 */
export const Ended: Story = {
  args: {
    trip: { ...trip, startDate: '2000-01-01', endDate: '2000-01-03', dDay: -9000 },
    memberCount: 4,
  },
}

/** 내 여행의 지난 여행 */
export const BadgeText: Story = { args: { trip, memberCount: 4, badgeText: '종료' } }

/** 초대 미리보기의 정사각 카드. 인원은 보이지 않는다 */
export const Square: Story = {
  args: { trip, shape: 'square' },
  decorators: [() => ({ template: '<div class="max-w-sm"><story /></div>' })],
}
