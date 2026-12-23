import { cva, type VariantProps } from 'class-variance-authority'
import { inject, type ComputedRef, type InjectionKey } from 'vue'

export { default as Chip } from './Chip.vue'
export { default as ChipGroup } from './ChipGroup.vue'

/** 칩을 늘어놓는 모양. */
export const chipGroupVariants = cva('', {
  variants: {
    layout: {
      /** 한 줄에 칸을 나눠 채운다(짐의 분류·위치) */
      row: 'flex gap-2',
      /** 네 칸 같은 폭, 넘치면 다음 줄(지출의 사람, log 12/13 '360px') */
      grid: 'grid grid-cols-4 gap-1.5',
      /** 글자 길이만큼의 폭, 넘치면 다음 줄(의견 종류 1414:31421) */
      wrap: 'flex flex-wrap gap-2',
    },
  },
  defaultVariants: { layout: 'row' },
})

/**
 * 칩 하나의 모양(Figma Forms/Select chip). 하나 고르기(single)는 brand 채움 + on-brand 글자,
 * 여러 개 고르기(multi)는 brand-soft + 체크. 누르는 영역은 높이 44 이상이다.
 */
export const chipVariants = cva(
  'flex min-h-11 items-center justify-center gap-1 rounded-pill border border-line-strong text-14 font-bold text-ink-2 has-checked:border-brand has-focus-visible:outline-2 has-focus-visible:outline-brand',
  {
    variants: {
      multi: {
        false: 'has-checked:bg-brand has-checked:text-on-brand',
        true: 'has-checked:bg-brand-soft has-checked:text-brand-ink',
      },
      layout: {
        row: 'flex-1 px-3',
        /** 360px에서 칩 안 좌우 여백 8, 390px 이상 14(log 12/13) */
        grid: 'min-w-0 px-2 xs:px-3.5',
        wrap: 'px-4',
      },
      readonly: { false: 'cursor-pointer', true: 'cursor-default' },
    },
    defaultVariants: { multi: false, layout: 'row', readonly: false },
  },
)

export type ChipGroupVariants = VariantProps<typeof chipGroupVariants>

/** ChipGroup이 안의 Chip에 나눠 주는 것. */
export interface ChipGroupContext {
  name: string
  multi: ComputedRef<boolean>
  layout: ComputedRef<NonNullable<ChipGroupVariants['layout']>>
  readonly: ComputedRef<boolean>
  isSelected: (value: unknown) => boolean
  /** 더 뺄 수 없는 칩(여러 개 고르기에서 min만큼 남음). */
  isLocked: (value: unknown) => boolean
  select: (value: unknown, checked: boolean) => void
  blocked: () => void
}

export const chipGroupKey: InjectionKey<ChipGroupContext> = Symbol('ChipGroup')

export function useChipGroup(): ChipGroupContext {
  const context = inject(chipGroupKey, null)
  if (!context) throw new Error('Chip은 ChipGroup 안에 둔다.')
  return context
}
