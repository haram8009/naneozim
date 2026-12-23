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
 * `status`는 정보가 없어 판정하지 못했는지(missing), 넣은 값을 확인하는 중인지, 확인하지 못했는지다.
 * 상태가 처음 뜰 때도 낭독기가 읽도록 알림 자리(aria-live)는 늘 둔다.
 * 시트를 닫으면 화면이 `focus()`로 버튼에 포커스를 돌려준다.
 */
const props = defineProps<{
  fields: ConditionField[]
  conditions: ItemConditions | null
  status: 'missing' | 'checking' | 'failed' | null
}>()
const emit = defineEmits<{ edit: []; retry: [] }>()

const summary = computed(() => conditionSummary(props.fields, props.conditions))
const label = computed(() => {
  const [first, ...rest] = conditionSteps(props.fields)
  if (!first) return null
  const title = rest.length > 0 ? '추가 정보' : CONDITION_TITLES[first]
  return `${title} ${summary.value ? '수정' : '입력'}`
})

const button = useTemplateRef('button')
/** [다시 시도]는 누르면 사라지므로 포커스를 옆 버튼으로 옮긴다. */
function retry() {
  emit('retry')
  button.value?.focus()
}
defineExpose({ focus: () => button.value?.focus() })
</script>

<template>
  <div>
    <div
      class="flex flex-wrap items-center justify-between gap-x-3 gap-y-2"
      :class="{ 'mt-3': label || status }"
    >
      <p aria-live="polite" class="min-w-0 text-14 break-keep">
        <span v-if="summary" class="block text-ink">{{ summary }}</span>
        <span v-if="status === 'missing'" class="block font-bold text-warn-ink"
          >추가 정보 필요</span
        >
        <span v-else-if="status === 'checking'" class="block text-muted">확인 중…</span>
        <span v-else-if="status === 'failed'" class="block text-muted"
          >반입 조건을 확인하지 못했어요</span
        >
      </p>
      <div class="flex gap-2">
        <Button v-if="status === 'failed'" variant="secondary" size="md" class="px-4" @click="retry"
          >다시 시도</Button
        >
        <Button
          v-if="label"
          ref="button"
          variant="secondary"
          size="md"
          class="px-4"
          @click="emit('edit')"
          >{{ label }}</Button
        >
      </div>
    </div>
  </div>
</template>
