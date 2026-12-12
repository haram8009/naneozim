<script setup lang="ts" generic="T">
import { computed, provide, useId } from 'vue'
import { chipGroupKey, chipGroupVariants, type ChipGroupVariants } from '.'

/**
 * 칩 줄(Figma Forms/Select chip). v-model이 값 하나면 하나 고르기(single, 고르지 않았으면 null),
 * 배열이면 여러 개 고르기(multi)다. multi는 `min`만큼 남은 칩을 뺄 수 없다.
 * 읽기 전용이면 고른 것을 바꾸지 않고 누를 때마다 `blocked`를 알린다(figma-map '구현할 때').
 */
const props = withDefaults(
  defineProps<{
    legend: string
    layout?: ChipGroupVariants['layout']
    readonly?: boolean
    min?: number
  }>(),
  { layout: 'row', readonly: false, min: 0 },
)
const model = defineModel<T | T[]>({ required: true })
const emit = defineEmits<{ blocked: [] }>()

const multi = computed(() => Array.isArray(model.value))
const chosen = computed<unknown[]>(() => (Array.isArray(model.value) ? model.value : [model.value]))

provide(chipGroupKey, {
  name: useId(),
  multi,
  layout: computed(() => props.layout ?? 'row'),
  readonly: computed(() => props.readonly),
  isSelected: (value) => chosen.value.includes(value),
  isLocked: (value) =>
    multi.value && chosen.value.length <= props.min && chosen.value.includes(value),
  select(value, checked) {
    if (!Array.isArray(model.value)) {
      model.value = value as T
      return
    }
    const rest = model.value.filter((v) => v !== value)
    model.value = checked ? [...rest, value as T] : rest
  },
  blocked: () => emit('blocked'),
})
</script>

<template>
  <fieldset class="flex min-w-0 flex-col gap-2">
    <legend class="pb-2 text-14 font-bold text-ink-2">{{ legend }}</legend>
    <div :class="chipGroupVariants({ layout })">
      <slot />
    </div>
  </fieldset>
</template>
