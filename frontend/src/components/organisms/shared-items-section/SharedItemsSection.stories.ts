import type { Meta, StoryObj } from '@storybook/vue3-vite'
import { mockTripHome } from '@/mocks/handlers'
import SharedItemsSection from './SharedItemsSection.vue'

const home = mockTripHome('tokyoTrip_42')

const meta = {
  title: 'Organisms/SharedItemsSection',
  component: SharedItemsSection,
  decorators: [() => ({ template: '<div class="p-5"><story /></div>' })],
} satisfies Meta<typeof SharedItemsSection>

export default meta
type Story = StoryObj<typeof meta>

/** 여행방 홈 1127:6040. '챙긴 짐'을 누르면 1127:6334처럼 펼쳐진다. */
export const Default: Story = {
  args: {
    items: home.sharedItems,
    progress: home.sharedProgress,
    members: home.members,
    myMemberId: home.me.memberId,
    tripId: home.trip.id,
  },
}

/** 공용 짐 없음 1639:9395. */
export const Empty: Story = {
  args: {
    items: [],
    progress: { checkedCount: 0, totalCount: 0 },
    members: home.members.slice(0, 1),
    myMemberId: home.me.memberId,
    tripId: home.trip.id,
  },
}

/** 아직 챙긴 짐이 없으면 '챙긴 짐' 줄이 없다. */
export const NothingChecked: Story = {
  args: {
    items: home.sharedItems.filter((item) => !item.checked),
    progress: { checkedCount: 0, totalCount: 5 },
    members: home.members,
    myMemberId: home.me.memberId,
    tripId: home.trip.id,
  },
}
