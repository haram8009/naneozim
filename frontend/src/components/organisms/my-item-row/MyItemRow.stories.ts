import type { Meta, StoryObj } from '@storybook/vue3-vite'
import { mockMyItems } from '@/mocks/handlers'
import MyItemRow from './MyItemRow.vue'

const items = mockMyItems().items.map(({ item }) => item)

const meta = {
  title: 'Organisms/MyItemRow',
  component: MyItemRow,
  decorators: [() => ({ template: '<ul class="px-5"><story /></ul>' })],
} satisfies Meta<typeof MyItemRow>

export default meta
type Story = StoryObj<typeof meta>

/** 안 챙김 · 위탁 · 예상 무게 */
export const Unchecked: Story = { args: { tripId: 'tokyoTrip_42', item: items[6]! } }

/** 챙김 · 몸에 지님 */
export const Checked: Story = { args: { tripId: 'tokyoTrip_42', item: items[2]! } }

/** 공용 짐 · 무게를 아는 짐(예상 없음) · 기내. 누르면 공용 짐 수정 */
export const SharedKnownWeight: Story = { args: { tripId: 'tokyoTrip_42', item: items[0]! } }

/** 무게를 모르는 짐 */
export const NoWeight: Story = {
  args: { tripId: 'tokyoTrip_42', item: { ...items[3]!, weightG: null } },
}

/** 띄어쓰기 없는 긴 이름(최대 20자) */
export const LongName: Story = {
  args: { tripId: 'tokyoTrip_42', item: { ...items[5]!, name: 'PortableBatteryPackX' } },
}

/** 가방별 보기: 보조 글씨가 '분류 · 무게'(개인 짐은 무게만) */
export const ByBag: Story = { args: { tripId: 'tokyoTrip_42', item: items[0]!, by: 'bag' } }

/** 금지된 위치(빨강). 보조 글씨 대신 문제를 보인다 */
export const IssueDanger: Story = {
  args: {
    tripId: 'tokyoTrip_42',
    item: { ...items[5]!, location: 'CHECKED' },
    issue: { text: '위탁에 넣을 수 없어요', tone: 'danger' },
  },
}

/** 조건부 허용·확인 필요(주황) */
export const IssueWarn: Story = {
  args: { tripId: 'tokyoTrip_42', item: items[5]!, issue: { text: '조건이 있어요', tone: 'warn' } },
}

/** 같은 품목의 수량 합계가 한도를 넘음 */
export const QuantityExceeded: Story = {
  args: {
    tripId: 'tokyoTrip_42',
    item: { ...items[5]!, quantity: 3 },
    issue: { text: '수량을 1개 줄여 주세요', tone: 'danger' },
  },
}

/** 금지 + 바로 고치는 버튼('기내로') */
export const IssueWithFix: Story = {
  args: {
    tripId: 'tokyoTrip_42',
    item: { ...items[5]!, location: 'CHECKED' },
    issue: { text: '위탁에 넣을 수 없어요', tone: 'danger', fixTo: 'CABIN' },
  },
}

/** 꾹 눌러 든 줄: 제자리에서 기울고 그림자(Figma 1127:5648 '보조배터리' 줄) */
export const Lifted: Story = {
  args: {
    tripId: 'tokyoTrip_42',
    item: { ...items[5]!, location: 'CHECKED' },
    issue: { text: '위탁에 넣을 수 없어요', tone: 'danger', fixTo: 'CABIN' },
    lifted: true,
  },
}
