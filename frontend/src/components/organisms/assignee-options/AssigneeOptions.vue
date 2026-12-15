<script setup lang="ts">
import { useId } from 'vue'
import type { AssigneeOption } from '@/utils/assignee'
import Radio from '@/components/atoms/radio/Radio.vue'
import MemberAvatar from '@/components/organisms/member-avatar/MemberAvatar.vue'

/** '누가 가져갈까요?' 라디오 묶음(Figma Assignee option, 1127:6500 · 1122:7344). 이름은 `labelledby`의 제목. */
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
      <Radio v-model="selected" :name="name" :value="option.memberId" />
    </label>
  </div>
</template>
