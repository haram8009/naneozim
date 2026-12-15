<script setup lang="ts">
/**
 * 켜짐·꺼짐 막대(Figma Controls/Switch). 모양만 그린다. 누르는 것과 이름은 감싸는 `role="switch"` 단추가 맡는다.
 */
const { on } = defineProps<{ on: boolean }>()
</script>

<template>
  <span
    aria-hidden="true"
    class="flex h-7 w-12 shrink-0 items-center rounded-pill p-0.75 transition-colors"
    :class="on ? 'bg-brand' : 'bg-line-control'"
  >
    <span
      class="size-5.5 rounded-pill bg-paper transition-transform motion-reduce:transition-none"
      :class="{ 'translate-x-5': on }"
    />
  </span>
</template>
