<script setup lang="ts" generic="T extends string | number">
import { useField } from '.'

/** 글자 칸(Figma Input). maxlength·type·inputmode 같은 input 속성은 그대로 넘긴다. */
const model = defineModel<T>({ required: true })
const { id, hintId, hasHint } = useField('FieldInput')
</script>

<template>
  <input
    :id="id"
    v-model="model"
    :aria-describedby="hasHint ? hintId : undefined"
    class="h-12 w-full rounded-md border border-line-strong px-4 text-16 text-ink focus:border-brand focus:outline-none"
  />
</template>
