import type { Meta, StoryObj } from '@storybook/vue3-vite'
import { ref } from 'vue'
import { Segment, SegmentOption } from '.'

const meta = { title: 'ui/Segment', component: Segment } satisfies Meta<typeof Segment>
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
