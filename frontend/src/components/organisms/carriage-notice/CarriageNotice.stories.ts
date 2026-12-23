import type { Meta, StoryObj } from '@storybook/vue3-vite'
import CarriageNotice from './CarriageNotice.vue'

const meta = {
  title: 'Organisms/CarriageNotice',
  component: CarriageNotice,
  decorators: [() => ({ template: '<div class="px-5 py-4"><story /></div>' })],
} satisfies Meta<typeof CarriageNotice>

export default meta
type Story = StoryObj<typeof meta>

const rule = {
  kind: 'rule',
  note: '위탁 수하물에 넣을 수 없어요',
  effectiveDate: '2026-12-23',
  sourceUrl: 'https://www.korea.kr/news/policyNewsView.do?newsId=148962298',
} as const

/** 규칙 있음: 위탁 금지(1386:7143) */
export const Rule: Story = { args: { notice: rule } }

/** 규칙 있음: 조건부 허용의 긴 문구 */
export const RuleLong: Story = {
  args: {
    notice: {
      ...rule,
      note: '1인 2개, 160Wh 이하. 100Wh 초과는 항공사 승인 필요. 기내에서 충전·사용 금지',
    },
  },
}

/** 규칙에 없는 이름(확인 필요) */
export const Unknown: Story = { args: { notice: { kind: 'unknown' } } }

/** 규칙 있음: 기준일·출처가 없으면 '최종 확인은 항공사에서'만 남는다 */
export const RuleWithoutSource: Story = {
  args: { notice: { ...rule, effectiveDate: null, sourceUrl: null } },
}

/** 안내 없음: 낭독기용 자리만 비어 있다 */
export const Empty: Story = { args: { notice: null } }

/** 이름 확인으로 고른 품목이 이 위치에 금지(Figma 고른 뒤 판정 1314:8051) */
export const Blocked: Story = {
  args: { notice: { kind: 'blocked', text: '위탁에는 넣을 수 없어요' } },
}
