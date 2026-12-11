import { inject, type InjectionKey, type Ref } from 'vue'

export { default as Chip } from './Chip.vue'
export { default as ChipGroup } from './ChipGroup.vue'

/** ChipGroup이 안의 Chip에 나눠 주는 고른 값과 radio 이름. */
export interface ChipGroupContext {
  model: Ref<unknown>
  name: string
}

export const chipGroupKey: InjectionKey<ChipGroupContext> = Symbol('ChipGroup')

export function useChipGroup(): ChipGroupContext {
  const context = inject(chipGroupKey, null)
  if (!context) throw new Error('Chip은 ChipGroup 안에 둔다.')
  return context
}
