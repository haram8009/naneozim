<script setup lang="ts">
import { useChipGroup } from '.'

/** 칩 하나. 누르는 영역은 높이 44 이상이고, 고르면 brand 채움 + on-brand 글자. */
const { value } = defineProps<{ value: string | number }>()
const { model, name } = useChipGroup()
</script>

<template>
  <label
    class="flex min-h-11 flex-1 cursor-pointer items-center justify-center rounded-pill border border-line-strong px-3 text-14 font-bold text-ink-2 has-checked:border-brand has-checked:bg-brand has-checked:text-on-brand has-focus-visible:outline-2 has-focus-visible:outline-brand"
  >
    <input
      type="radio"
      class="sr-only"
      :name="name"
      :value="value"
      :checked="model === value"
      @change="model = value"
    />
    <slot />
  </label>
</template>
