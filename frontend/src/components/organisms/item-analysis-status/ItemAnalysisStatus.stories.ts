import type { Meta, StoryObj } from '@storybook/vue3-vite'
import { mockItemAnalysis } from '@/mocks/handlers'
import ItemAnalysisStatus from './ItemAnalysisStatus.vue'

const meta = {
  title: 'Organisms/ItemAnalysisStatus',
  component: ItemAnalysisStatus,
  args: { tripId: 'tokyoTrip_42', name: '배터리', phase: 'IDLE', result: null, nameCheck: null },
} satisfies Meta<typeof ItemAnalysisStatus>

export default meta
type Story = StoryObj<typeof meta>

/** 분석 중(Figma 1453:8161) */
export const Analyzing: Story = { args: { phase: 'ANALYZING' } }

/** 저장을 누르고 반입 미리보기만 기다림(#806). 분석이 끝난 까닭 대신 분석 중과 같게 보인다 */
export const Waiting: Story = { args: { phase: 'FAILED', nameCheck: 'unmatched', waiting: true } }

/** 사전에 있고 남은 조건이 없음(1453:8293) */
export const Verified: Story = {
  args: { name: '카메라', phase: 'MATCHED', result: mockItemAnalysis('카메라'), verified: true },
}

/** 사전에 없지만 후보가 있음. 찾기를 누르면 받아 둔 후보를 바로 연다 */
export const Candidates: Story = {
  args: { phase: 'READY', result: mockItemAnalysis('배터리'), nameCheck: 'unmatched' },
}

/** 후보도 무게도 찾지 못함(1453:9102 · 1314:7715) */
export const NoneFound: Story = {
  args: {
    name: '드론',
    phase: 'NONE',
    result: mockItemAnalysis('드론'),
    nameCheck: 'unmatched',
    weightMissing: true,
  },
}

/** 분석 실패(1453:8340). 하루 횟수를 다 쓴 때도 이 줄을 남긴다 */
export const Failed: Story = { args: { phase: 'FAILED', nameCheck: 'unmatched' } }

/** 전송을 거절해 자동 분석이 꺼짐(1471:58517) */
export const Declined: Story = {
  args: { phase: 'CONSENT_REQUIRED', nameCheck: 'unmatched', declined: true },
}

/** 서버가 분석을 꺼 둠. 찾기 없이 '확인 필요'만 남는다 */
export const Off: Story = { args: { phase: 'OFF', nameCheck: 'unmatched', off: true } }
