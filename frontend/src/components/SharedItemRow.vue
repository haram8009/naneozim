<script setup lang="ts">
import { computed } from 'vue'
import type { components } from '@/api/schema'
import { formatKg } from '@/utils/format'
import check from '@/assets/icons/check.svg'
import plus from '@/assets/icons/plus.svg'
import AppIcon from './AppIcon.vue'
import MemberAvatar from './MemberAvatar.vue'

export type SharedItemOwner =
  | { kind: 'none' }
  | { kind: 'me'; name: string; colorIndex: number }
  | { kind: 'other'; name: string; colorIndex: number }

/**
 * 홈의 공용 짐 한 줄. Figma `List/Shared check row`(가져갈 사람 없음 · 내가 가져감)와
 * `List/Shared check row · 남의 짐`(상태 글자). 체크(S8)와 담당자 시트(S6)는 그 이슈에서 붙인다.
 */
const props = defineProps<{ item: components['schemas']['ItemResponse']; owner: SharedItemOwner }>()

const weight = computed(() => {
  const { weightG, weightEstimated } = props.item
  if (weightG === null) return null
  return weightEstimated ? `예상 ${formatKg(weightG)}` : formatKg(weightG)
})

const sub = computed(() => {
  if (props.owner.kind !== 'other') return weight.value
  const state = props.item.checked ? '챙김' : '아직 안 챙김'
  return weight.value ? `${weight.value} · ${state}` : state
})
</script>

<template>
  <li class="flex min-h-16 items-center gap-3 py-2">
    <!-- 남의 짐은 상자를 숨기되 자리는 남겨 이름 줄을 맞춘다. -->
    <span
      aria-hidden="true"
      class="flex size-7 shrink-0 items-center justify-center rounded-sm"
      :class="[
        item.checked ? 'bg-brand text-on-brand' : 'border-2 border-line-control',
        owner.kind === 'other' && 'invisible',
      ]"
    >
      <AppIcon v-if="item.checked" :src="check" class="size-4" />
    </span>
    <span class="flex min-w-0 flex-1 flex-col">
      <span
        class="text-16 font-bold wrap-break-word"
        :class="item.checked ? 'text-muted' : 'text-ink'"
      >
        {{ item.name }}
      </span>
      <span v-if="sub" class="text-14 text-muted">{{ sub }}</span>
      <!-- 상자는 모양으로만 보이므로 상태를 글자로 읽힌다. S8에서 checkbox로 바꾸면 지운다. -->
      <span v-if="owner.kind !== 'other'" class="sr-only">
        {{ item.checked ? '챙김' : '아직 안 챙김' }}
      </span>
    </span>
    <span v-if="owner.kind === 'none'" class="relative size-6.5 shrink-0 text-muted">
      <svg class="size-6.5" viewBox="0 0 26 26" aria-hidden="true">
        <circle
          cx="13"
          cy="13"
          r="12.25"
          fill="none"
          stroke-width="1.5"
          stroke-dasharray="3 2"
          class="stroke-line-control"
        />
      </svg>
      <AppIcon :src="plus" class="absolute inset-1.5 size-3.5" />
      <span class="sr-only">가져갈 사람 없음</span>
    </span>
    <span v-else class="flex shrink-0 items-center gap-1.5">
      <span class="text-14 font-bold" :class="owner.kind === 'me' ? 'text-ink-2' : 'text-muted'">
        {{ owner.kind === 'me' ? '나' : owner.name }}
      </span>
      <MemberAvatar :name="owner.name" :color-index="owner.colorIndex" />
    </span>
  </li>
</template>
