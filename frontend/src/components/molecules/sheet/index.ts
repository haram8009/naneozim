import { inject, type InjectionKey, type Ref } from 'vue'

export { default as Sheet } from './Sheet.vue'
export { default as SheetDescription } from './SheetDescription.vue'
export { default as SheetFooter } from './SheetFooter.vue'
export { default as SheetHandle } from './SheetHandle.vue'
export { default as SheetTitle } from './SheetTitle.vue'

/** Sheet가 안의 제목·설명에 나눠 주는 id. 설명이 있을 때만 대화 상자의 설명으로 잇는다. */
export interface SheetContext {
  titleId: string
  descriptionId: string
  hasDescription: Ref<boolean>
}

export const sheetKey: InjectionKey<SheetContext> = Symbol('Sheet')

export function useSheet(part: string): SheetContext {
  const context = inject(sheetKey, null)
  if (!context) throw new Error(`${part}는 Sheet 안에 둔다.`)
  return context
}
