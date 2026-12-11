import { inject, type InjectionKey, type Ref } from 'vue'

export { default as Segment } from './Segment.vue'
export { default as SegmentOption } from './SegmentOption.vue'

/** Segment가 안의 SegmentOption에 나눠 주는 고른 값과 radio 이름. */
export interface SegmentContext {
  model: Ref<unknown>
  name: string
}

export const segmentKey: InjectionKey<SegmentContext> = Symbol('Segment')

export function useSegment(): SegmentContext {
  const context = inject(segmentKey, null)
  if (!context) throw new Error('SegmentOption은 Segment 안에 둔다.')
  return context
}
