import type { Meta, StoryObj } from '@storybook/vue3-vite'
import NameCheckNotice from './NameCheckNotice.vue'

const meta = {
  title: 'Organisms/NameCheckNotice',
  component: NameCheckNotice,
  args: { state: 'unmatched' },
} satisfies Meta<typeof NameCheckNotice>

export default meta
type Story = StoryObj<typeof meta>

/** 사전에서 찾지 못한 이름(Figma 확인 필요 1314:7638) */
export const Unmatched: Story = {}

/** 후보를 기다리는 동안 */
export const Searching: Story = { args: { busy: true } }

/** 후보가 없음(1314:7715) */
export const NotFound: Story = { args: { state: 'notFound' } }

/** 하루 횟수를 다 씀(P0 · 04 1471:53931) */
export const Limit: Story = { args: { state: 'limit' } }

/** 시간 초과나 외부 오류 */
export const Failed: Story = { args: { state: 'failed' } }

/** 서버가 기능을 꺼 두었을 때. 찾은 적이 없으니 확인 필요 문구 그대로 링크만 숨긴다 */
export const Off: Story = { args: { state: 'unmatched', searchable: false } }

/** 후보를 고른 뒤(1314:8051) */
export const Chosen: Story = { args: { state: 'chosen', chosenName: '보조배터리' } }
