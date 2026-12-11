<script setup lang="ts" generic="T">
import { provide, useId, type Ref } from 'vue'
import { chipGroupKey } from '.'

/**
 * 하나만 고르는 칩 줄(Figma Forms/Select chip · single). 고른 값은 v-model, 고르지 않았으면 null.
 * 여러 개 고르기(multi)는 쓰는 화면이 생길 때 더한다.
 */
defineProps<{ legend: string }>()
const model = defineModel<T>({ required: true })
provide(chipGroupKey, { model: model as Ref<unknown>, name: useId() })
</script>

<template>
  <fieldset class="flex flex-col gap-2">
    <legend class="pb-2 text-14 font-bold text-ink-2">{{ legend }}</legend>
    <div class="flex gap-2">
      <slot />
    </div>
  </fieldset>
</template>
