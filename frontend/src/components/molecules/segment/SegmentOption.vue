<script setup lang="ts">
import { useSegment } from '.'

/** Segment의 칸 하나. 높이 44, 고르면 paper 바탕 + ink 글자. Segment나 이 칸이 잠기면 흐리게 보인다. */
const { value } = defineProps<{ value: string | number | boolean | null; disabled?: boolean }>()
const { model, name } = useSegment()
</script>

<template>
  <label
    class="flex min-h-11 flex-1 cursor-pointer items-center justify-center rounded-sm px-2 text-16 whitespace-nowrap font-bold text-ink-2 has-checked:bg-paper has-checked:text-ink has-focus-visible:outline-2 has-focus-visible:outline-brand has-disabled:cursor-not-allowed has-disabled:opacity-50"
  >
    <input
      type="radio"
      class="sr-only"
      :name="name"
      :value="value"
      :checked="model === value"
      :disabled="disabled"
      @change="model = value"
    />
    <slot />
  </label>
</template>
