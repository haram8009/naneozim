import { cva, type VariantProps } from 'class-variance-authority'

export { default as Button } from './Button.vue'

/**
 * 버튼 모양. 주 버튼(Figma 짐 추가·수정의 '추가'·'저장')이 기본이다.
 * 고르는 칩은 Button이 아니라 ChipGroup·Chip이다.
 */
export const buttonVariants = cva('rounded-md font-bold', {
  variants: {
    variant: {
      /** brand 채움. 화면의 주 동작 하나 */
      primary: 'bg-brand text-on-brand disabled:opacity-50',
      /** surface 채움. 확인 시트의 '취소'처럼 주 버튼 옆의 물러서는 동작 */
      secondary: 'bg-surface text-ink-2',
      /** 바탕 없는 글자. '짐 삭제'처럼 주 버튼 아래의 덜 쓰는 동작 */
      ghost: 'text-muted disabled:opacity-50',
    },
    size: {
      /** 높이 52, 16 */
      lg: 'h-13 text-16',
      /** 높이 44(누르는 영역 최소), 14 */
      md: 'h-11 text-14',
    },
  },
  defaultVariants: { variant: 'primary', size: 'lg' },
})

export type ButtonVariants = VariantProps<typeof buttonVariants>
