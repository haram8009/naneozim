<script setup lang="ts">
import { computed } from 'vue'
import type { components } from '@/api/schema'
import { Chip, ChipGroup } from '@/components/molecules/chip-group'

/**
 * 지출의 사람 칩 줄(log 12/07 '경비 칩'). 값이 숫자 하나면 결제자(single), 배열이면 나눌 사람(multi).
 * 칩은 네 칸 같은 폭이고 넘치는 인원은 다음 줄로 간다(log 12/13 '360px').
 * 나눌 사람은 1명 이상 남아야 해서 마지막 한 명은 뺄 수 없다(S11).
 * 읽기 전용 결제자는 고른 사람만 보인다(Figma 지출 상세 · 읽기 전용 1122:9954).
 */
const props = defineProps<{
  legend: string
  /** legend 뒤 ' · '로 잇는 요약. 나눌 사람의 'N명, 1명당 N원'. */
  summary?: string
  members: (Pick<components['schemas']['ExpenseMember'], 'memberId' | 'name'> & {
    left?: boolean
  })[]
  readonly?: boolean
  /** 나갔어도 고르지 않은 채로 남겨 둘 멤버. 지출을 고칠 때 원래 결제자·나눌 사람이다(S22, 다시 넣을 수 있다). */
  kept?: number[]
}>()
const model = defineModel<number | number[]>({ required: true })
const emit = defineEmits<{ blocked: [] }>()

const shown = computed(() => {
  const selected = model.value
  return props.members.filter((member) => {
    const chosen = Array.isArray(selected)
      ? selected.includes(member.memberId)
      : selected === member.memberId
    if (member.left && !props.readonly && props.kept?.includes(member.memberId)) return true
    if (member.left || (props.readonly && !Array.isArray(selected))) return chosen
    return true
  })
})
</script>

<template>
  <ChipGroup
    v-model="model"
    :legend="summary ? `${legend} · ${summary}` : legend"
    layout="grid"
    :readonly="readonly"
    :min="1"
    @blocked="emit('blocked')"
  >
    <Chip
      v-for="member in shown"
      :key="member.memberId"
      :value="member.memberId"
      :class="{ 'col-span-2': member.left }"
    >
      <span v-if="member.left" class="flex items-center gap-1">
        <span class="truncate">{{ member.name }}</span
        >{{ ' ' }}<span class="shrink-0">나감</span>
      </span>
      <template v-else>{{ member.name }}</template>
    </Chip>
  </ChipGroup>
</template>
