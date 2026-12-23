import type { Meta, StoryObj } from '@storybook/vue3-vite'
import { ref } from 'vue'
import { Segment, SegmentOption } from '.'

const meta = { title: 'Molecules/Segment', component: Segment } satisfies Meta<typeof Segment>
export default meta

function story(noFlight: boolean): StoryObj<typeof meta> {
  return {
    args: { legend: '비행기를 타요?', modelValue: noFlight },
    render: (args) => ({
      components: { Segment, SegmentOption },
      setup: () => ({ args, value: ref(args.modelValue) }),
      template: `
        <Segment v-model="value" :legend="args.legend">
          <SegmentOption :value="true">항공편 없음</SegmentOption>
          <SegmentOption :value="false">비행기 타요</SegmentOption>
        </Segment>`,
    }),
  }
}

/** 수하물 허용량 · 직접 입력(1122:7825) */
export const 비행기타요 = story(false)
/** 바꾸면 확정 풀림(1122:7804) */
export const 항공편없음 = story(true)

/** 공용 짐 수정 · 지출 있음(1122:7430)의 잠긴 준비 방법 */
export const 잠김: StoryObj<typeof meta> = {
  args: { legend: '준비 방법', modelValue: true, disabled: true },
  render: (args) => ({
    components: { Segment, SegmentOption },
    setup: () => ({ args }),
    template: `
      <Segment :model-value="args.modelValue" :legend="args.legend" :disabled="args.disabled">
        <SegmentOption :value="false">이미 있어요</SegmentOption>
        <SegmentOption :value="true">새로 사야 해요</SegmentOption>
      </Segment>`,
  }),
}

/** 자주 챙기는 짐의 기본 보관 위치(1453:9669). 네 칸이 360px에서 한 줄이고 '미정'은 null이다 */
export const 네칸: StoryObj<typeof meta> = {
  args: { legend: '기본 보관 위치', modelValue: null },
  render: (args) => ({
    components: { Segment, SegmentOption },
    setup: () => ({ args, value: ref(args.modelValue) }),
    template: `
      <Segment v-model="value" :legend="args.legend">
        <SegmentOption :value="null">미정</SegmentOption>
        <SegmentOption value="CABIN">기내</SegmentOption>
        <SegmentOption value="CHECKED">위탁</SegmentOption>
        <SegmentOption value="ON_BODY">몸에 지님</SegmentOption>
      </Segment>`,
  }),
}
