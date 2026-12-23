<script setup lang="ts">
import { computed, useTemplateRef } from 'vue'
import { Button } from '@/components/atoms/button'
import {
  CONDITION_TITLES,
  conditionSteps,
  conditionSummary,
  type ConditionField,
  type ItemConditions,
} from '@/utils/itemConditions'

/**
 * 짐 추가·수정에서 넣은 추가 조건과 입력 버튼(S25, #443). 물을 조건이 없으면 아무것도 두지 않는다.
 * `missing`이면 정보가 없어 판정하지 못한 것이라 '추가 정보 필요'를 보인다.
 * 시트를 닫으면 화면이 `focus()`로 버튼에 포커스를 돌려준다.
 */
const props = defineProps<{
  fields: ConditionField[]
  conditions: ItemConditions | null
  missing: boolean
}>()
const emit = defineEmits<{ edit: [] }>()

const summary = computed(() => conditionSummary(props.fields, props.conditions))
const label = computed(() => {
  const [first, ...rest] = conditionSteps(props.fields)
  if (!first) return null
  const title = rest.length > 0 ? '추가 정보' : CONDITION_TITLES[first]
  return `${title} ${summary.value ? '수정' : '입력'}`
})

const button = useTemplateRef('button')
defineExpose({ focus: () => button.value?.focus() })
</script>

<template>
  <div v-if="label" class="flex flex-wrap items-center justify-between gap-x-3 gap-y-2">
    <p class="min-w-0 text-14 break-keep">
      <span v-if="summary" class="block text-ink">{{ summary }}</span>
      <span v-if="missing" class="block font-bold text-warn-ink">추가 정보 필요</span>
    </p>
    <Button ref="button" variant="secondary" size="md" class="px-4" @click="emit('edit')">{{
      label
    }}</Button>
  </div>
</template>
