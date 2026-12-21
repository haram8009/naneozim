import type { Meta, StoryObj } from '@storybook/vue3-vite'
import { mockTripHome } from '@/mocks/handlers'
import SharedItemRow from './SharedItemRow.vue'

const items = mockTripHome('tokyoTrip_42').sharedItems

const meta = {
  title: 'Organisms/SharedItemRow',
  component: SharedItemRow,
  decorators: [() => ({ template: '<ul class="px-5"><story /></ul>' })],
} satisfies Meta<typeof SharedItemRow>

export default meta
type Story = StoryObj<typeof meta>

/** 담당 없음 · 체크 가능 · 점선 + */
export const Unassigned: Story = {
  args: { tripId: 'tokyoTrip_42', item: items[0]!, assignee: { kind: 'none' } },
}

/** 담당 없음 · 챙김 (펼친 '챙긴 짐' 안) */
export const UnassignedChecked: Story = {
  args: {
    tripId: 'tokyoTrip_42',
    item: { ...items[0]!, checked: true },
    assignee: { kind: 'none' },
  },
}

/** 내가 가져감 · 안 챙김 */
export const MineUnchecked: Story = {
  args: {
    tripId: 'tokyoTrip_42',
    item: items[2]!,
    assignee: { kind: 'me', name: '시온', colorIndex: 0 },
  },
}

/** 내가 가져감 · 챙김 */
export const MineChecked: Story = {
  args: {
    tripId: 'tokyoTrip_42',
    item: items[5]!,
    assignee: { kind: 'me', name: '시온', colorIndex: 0 },
  },
}

/** 남의 짐 · 상태 글자 · 안 챙김 */
export const OtherUnchecked: Story = {
  args: {
    tripId: 'tokyoTrip_42',
    item: items[3]!,
    assignee: { kind: 'other', name: '하람', colorIndex: 1 },
  },
}

/** 남의 짐 · 상태 글자 · 챙김 */
export const OtherChecked: Story = {
  args: {
    tripId: 'tokyoTrip_42',
    item: items[6]!,
    assignee: { kind: 'other', name: '민지', colorIndex: 2 },
  },
}

/** 무게를 모르는 짐 */
export const NoWeight: Story = {
  args: {
    tripId: 'tokyoTrip_42',
    item: { ...items[3]!, weightG: null },
    assignee: { kind: 'other', name: '하람', colorIndex: 1 },
  },
}

/** 띄어쓰기 없는 긴 이름(최대 20자)과 긴 멤버 이름(최대 10자) */
export const LongNames: Story = {
  args: {
    tripId: 'tokyoTrip_42',
    item: { ...items[3]!, name: 'PortableBatteryPackX' },
    assignee: { kind: 'other', name: '가나다라마바사아자차', colorIndex: 1 },
  },
}
