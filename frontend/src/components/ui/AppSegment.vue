<script setup lang="ts" generic="T extends string">
import { useId } from 'vue'

/**
 * Figma Forms/Segment field(433:8950) = 제목 + Controls/Segment + Segment option(21:46).
 * surface 트랙(안쪽 4) 안에 칸(높이 44)을 고르게 나누고, 고른 칸만 paper + shadow-segment.
 * 한 묶음의 라디오라 Tab으로 들어와 화살표로 오간다. 글자는 단계 A 16 Bold(`[확정]` 1122:8205).
 * disabled면 칸을 고를 수 없고 글자는 muted, 고른 칸은 surface 면(Segment option {interaction=disabled}).
 */
defineProps<{
  label: string
  options: readonly { value: T; label: string }[]
  hint?: string
  disabled?: boolean
}>()
const model = defineModel<T | null>({ default: null })
const name = useId()
</script>

<template>
  <fieldset class="flex flex-col" :aria-describedby="hint ? `${name}-hint` : undefined">
    <legend class="pb-2 text-14 font-bold text-ink-2">{{ label }}</legend>
    <div class="flex gap-1 rounded-md bg-surface p-1">
      <label
        v-for="option in options"
        :key="option.value"
        class="flex h-11 min-w-0 flex-1 cursor-pointer items-center justify-center rounded-sm text-16 font-bold text-ink-2 active:bg-line has-checked:bg-paper has-checked:text-ink has-checked:shadow-segment has-checked:active:bg-surface has-focus-visible:outline-2 has-focus-visible:outline-offset-2 has-focus-visible:outline-brand has-disabled:cursor-default has-disabled:text-muted has-disabled:active:bg-transparent has-checked:has-disabled:bg-surface has-checked:has-disabled:active:bg-surface"
      >
        <input
          v-model="model"
          type="radio"
          :name="name"
          :value="option.value"
          :disabled="disabled"
          class="sr-only"
        />{{ option.label }}
      </label>
    </div>
    <p v-if="hint" :id="`${name}-hint`" class="pt-2 text-14 text-muted">{{ hint }}</p>
  </fieldset>
</template>
