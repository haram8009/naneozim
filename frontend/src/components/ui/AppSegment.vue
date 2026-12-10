<script setup lang="ts" generic="T extends string">
import { useId } from 'vue'

/**
 * Figma Forms/Segment field(433:8950) = 제목 + Controls/Segment + Segment option(21:46).
 * surface 트랙(안쪽 4) 안에 칸(높이 44)을 고르게 나누고, 고른 칸만 paper + shadow-segment.
 * 한 묶음의 라디오라 Tab으로 들어와 화살표로 오간다. 글자는 단계 A 16 Bold(`[확정]` 1122:8205).
 */
defineProps<{
  label: string
  options: readonly { value: T; label: string }[]
  hint?: string
}>()
const model = defineModel<T | null>({ default: null })
const name = useId()
</script>

<template>
  <fieldset class="flex flex-col">
    <legend class="pb-2 text-14 font-bold text-ink-2">{{ label }}</legend>
    <div class="flex gap-1 rounded-md bg-surface p-1">
      <label
        v-for="option in options"
        :key="option.value"
        class="flex h-11 min-w-0 flex-1 cursor-pointer items-center justify-center rounded-sm text-16 font-bold text-ink-2 active:bg-line has-checked:bg-paper has-checked:text-ink has-checked:shadow-segment has-checked:active:bg-surface has-focus-visible:outline-2 has-focus-visible:outline-offset-2 has-focus-visible:outline-brand has-disabled:cursor-default has-disabled:text-muted"
      >
        <input
          v-model="model"
          type="radio"
          :name="name"
          :value="option.value"
          class="sr-only"
        />{{ option.label }}
      </label>
    </div>
    <p v-if="hint" class="pt-2 text-14 text-muted">{{ hint }}</p>
  </fieldset>
</template>
