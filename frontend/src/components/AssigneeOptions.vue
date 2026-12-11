<script setup lang="ts">
import { useId } from 'vue'
import type { AssigneeOption } from '@/utils/assignee'
import MemberAvatar from './MemberAvatar.vue'

/**
 * '누가 가져갈까요?' 줄 묶음(Figma Assignee option, 담당자 선택 1127:6500 · 공용 짐 수정 1122:7344).
 * 라디오 하나를 고른다. 이름은 `labelledby`가 가리키는 제목에서 온다.
 */
defineProps<{ options: AssigneeOption[]; labelledby: string }>()
const selected = defineModel<number | null>({ required: true })

const name = useId()
</script>

<template>
  <div role="radiogroup" :aria-labelledby="labelledby" class="flex flex-col">
    <label
      v-for="option in options"
      :key="option.memberId ?? 'none'"
      class="flex min-h-15 cursor-pointer items-center gap-3 border-b border-line py-2 last:border-b-0"
    >
      <svg
        v-if="option.colorIndex === null"
        class="size-8 shrink-0"
        viewBox="0 0 32 32"
        aria-hidden="true"
      >
        <circle
          cx="16"
          cy="16"
          r="15.25"
          fill="none"
          stroke-width="1.5"
          stroke-dasharray="3 2"
          class="stroke-line-control"
        />
      </svg>
      <MemberAvatar v-else :name="option.name" :color-index="option.colorIndex" size="md" />
      <span class="flex min-w-0 flex-1 flex-col">
        <span class="truncate text-16 font-bold text-ink">{{ option.label }}</span>
        <span class="text-14 text-muted">{{ option.hint }}</span>
      </span>
      <input
        v-model="selected"
        type="radio"
        :name="name"
        :value="option.memberId"
        class="peer sr-only"
      />
      <span
        aria-hidden="true"
        class="flex size-5.5 shrink-0 items-center justify-center rounded-pill border-2 border-line-control peer-checked:border-brand peer-checked:bg-brand peer-focus-visible:outline-2 peer-focus-visible:outline-offset-2 peer-focus-visible:outline-brand"
      >
        <span
          class="size-2 rounded-pill bg-paper"
          :class="selected !== option.memberId && 'invisible'"
        />
      </span>
    </label>
  </div>
</template>
