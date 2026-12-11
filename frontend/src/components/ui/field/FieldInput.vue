<script setup lang="ts" generic="T extends string | number">
import { computed } from 'vue'
import { useField } from '.'

/**
 * 글자 칸(Figma Input). maxlength·type·inputmode 같은 input 속성은 그대로 넘긴다.
 * `unit`(kg 등)을 주면 칸 안 오른쪽에 보이고, 칸의 설명으로 이어 화면 낭독기가 함께 읽는다.
 */
defineOptions({ inheritAttrs: false })
const { unit } = defineProps<{ unit?: string }>()
const model = defineModel<T>({ required: true })
const { id, hintId, hasHint } = useField('FieldInput')
const unitId = `${id}-unit`

const describedBy = computed(
  () => [hasHint.value && hintId, unit && unitId].filter(Boolean).join(' ') || undefined,
)
</script>

<template>
  <div class="relative">
    <input
      :id="id"
      v-model="model"
      v-bind="$attrs"
      :aria-describedby="describedBy"
      class="h-12 w-full rounded-md border border-line-strong px-4 text-16 text-ink focus:border-brand focus:outline-none"
      :class="{ 'pr-12': unit }"
    />
    <span
      v-if="unit"
      :id="unitId"
      class="pointer-events-none absolute inset-y-0 right-4 flex items-center text-16 text-ink-2"
    >
      {{ unit }}
    </span>
  </div>
</template>
