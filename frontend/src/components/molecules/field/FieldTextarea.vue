<script setup lang="ts">
import { computed } from 'vue'
import { useField } from '.'

/**
 * 여러 줄 글자 칸(Figma 의견 보내기 1414:31421의 Textarea). 테두리와 포커스는 FieldInput과 같다.
 * 칸 안 아래에 쓴 글자 수를 보이고 `maxlength`에서 멈춘다. 그 밖의 textarea 속성은 그대로 넘긴다.
 */
defineOptions({ inheritAttrs: false })
defineProps<{ maxlength: number }>()
const model = defineModel<string>({ required: true })
const { id, hintId, hasHint } = useField('FieldTextarea')
const countId = `${id}-count`
const describedBy = computed(() => [hasHint.value && hintId, countId].filter(Boolean).join(' '))
</script>

<template>
  <div
    class="flex flex-col rounded-md border-control bg-paper px-4 pt-3.5 pb-2.5 focus-within:border-control-brand"
  >
    <textarea
      :id="id"
      v-model="model"
      v-bind="$attrs"
      :maxlength="maxlength"
      :aria-describedby="describedBy"
      rows="4"
      class="w-full resize-none text-16 text-ink placeholder:text-muted focus:outline-hidden"
    />
    <span :id="countId" class="self-end text-14 text-muted"
      >{{ model.length }}/{{ maxlength }}</span
    >
  </div>
</template>
