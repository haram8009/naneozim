<script setup lang="ts" generic="T">
import { provide, useId, type Ref } from 'vue'
import { segmentKey } from '.'

/**
 * 둘 이상 중 하나를 고르는 붙은 칸(Figma Controls/Segment, 수하물 허용량 1122:7825의 '비행기를 타요?').
 * 칩(ChipGroup)과 달리 회색 바탕 안에서 고른 칸만 흰 바탕으로 떠오른다. 고른 값은 v-model.
 */
/** disabled면 칸을 모두 잠근다(Figma Segment option interaction=disabled, 공용 짐 수정 · 지출 있음 1122:7430). hideLegend면 제목을 낭독기에만 들려준다. */
defineProps<{ legend: string; disabled?: boolean; hideLegend?: boolean }>()
const model = defineModel<T>({ required: true })
provide(segmentKey, { model: model as Ref<unknown>, name: useId() })
</script>

<template>
  <fieldset class="flex flex-col gap-2" :disabled="disabled">
    <legend :class="hideLegend ? 'sr-only' : 'pb-2 text-14 font-bold text-ink-2'">
      {{ legend }}
    </legend>
    <div class="flex gap-1 rounded-md bg-surface p-1">
      <slot />
    </div>
  </fieldset>
</template>
