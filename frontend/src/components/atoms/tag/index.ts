import { cva, type VariantProps } from 'class-variance-authority'

export { default as Tag } from './Tag.vue'

/** 이름 옆에 붙는 작은 알약 태그(높이 20, 12 굵게). */
export const tagVariants = cva(
  'inline-flex shrink-0 items-center rounded-pill px-1.75 py-0.5 text-12 font-bold',
  {
    variants: {
      variant: {
        /** brand-soft 바탕. '나감'(Figma 경비 · 나간 멤버 1304:6480), '방장' */
        soft: 'bg-brand-soft text-brand-ink',
        /** brand 채움. '새 방장'(Figma 여행방 홈 · 새 방장 1304:6364) */
        solid: 'bg-brand text-on-brand',
      },
    },
    defaultVariants: { variant: 'soft' },
  },
)

export type TagVariants = VariantProps<typeof tagVariants>
