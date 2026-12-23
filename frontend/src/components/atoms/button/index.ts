import { cva, type VariantProps } from 'class-variance-authority'

export { default as Button } from './Button.vue'

/**
 * 버튼 모양. 주 버튼(Figma 짐 추가·수정의 '추가'·'저장')이 기본이다.
 * 못 누를 때(보내는 중 등)는 variant와 상관없이 흐리게 보인다.
 */
export const buttonVariants = cva('rounded-md font-bold disabled:opacity-50', {
  variants: {
    variant: {
      /** brand 채움. 화면의 주 동작 하나 */
      primary: 'bg-brand text-on-brand',
      /** surface 채움. 확인 시트의 '취소'처럼 주 버튼 옆의 물러서는 동작 */
      secondary: 'bg-surface text-ink-2',
      /** 바탕 없는 글자. '짐 삭제'처럼 주 버튼 아래의 덜 쓰는 동작 */
      ghost: 'text-muted',
      /** status/danger 채움. 돈이 함께 사라지는 삭제의 확인('짐과 지출 지우기', log 12/06), 자주 챙기는 짐 삭제. 글자는 흰색 */
      danger: 'bg-danger text-on-brand',
    },
    size: {
      /** 높이 54(Figma Button), 16 */
      lg: 'h-13.5 text-16',
      /** 높이 44(누르는 영역 최소), 14 */
      md: 'h-11 text-14',
    },
  },
  defaultVariants: { variant: 'primary', size: 'lg' },
})

export type ButtonVariants = VariantProps<typeof buttonVariants>
