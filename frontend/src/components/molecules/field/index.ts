import { inject, type InjectionKey, type Ref } from 'vue'

export { default as Field } from './Field.vue'
export { default as FieldHint } from './FieldHint.vue'
export { default as FieldInput } from './FieldInput.vue'
export { default as FieldLabel } from './FieldLabel.vue'
export { default as FieldTextarea } from './FieldTextarea.vue'

/** Field가 안의 이름표·칸·안내 글에 나눠 주는 id. 안내 글이 있을 때만 칸의 설명으로 잇는다. */
export interface FieldContext {
  id: string
  hintId: string
  hasHint: Ref<boolean>
}

export const fieldKey: InjectionKey<FieldContext> = Symbol('Field')

export function useField(part: string): FieldContext {
  const context = inject(fieldKey, null)
  if (!context) throw new Error(`${part}는 Field 안에 둔다.`)
  return context
}
