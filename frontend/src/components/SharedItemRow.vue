<script setup lang="ts">
import { computed } from 'vue'
import { RouterLink } from 'vue-router'
import type { components } from '@/api/schema'
import { formatItemWeight } from '@/utils/format'
import plus from '@/assets/icons/plus.svg'
import AppIcon from './AppIcon.vue'
import MemberAvatar from './MemberAvatar.vue'
import ItemCheckBox from './ItemCheckBox.vue'

export type SharedItemAssignee =
  | { kind: 'none' }
  | { kind: 'me'; name: string; colorIndex: number }
  | { kind: 'other'; name: string; colorIndex: number }

/**
 * 홈의 공용 짐 한 줄. Figma `List/Shared check row`(가져갈 사람 없음 · 내가 가져감)와
 * `List/Shared check row · 남의 짐`(상태 글자). 이름을 누르면 공용 짐 수정이 열린다(log 12/03 '홈의 공용 짐').
 * 점선 +와 담당자를 누르면 담당자 선택 시트를 연다(log 12/06 '담당자 선택'). 체크(S8)는 그 이슈에서 붙인다.
 */
const props = defineProps<{
  item: components['schemas']['ItemResponse']
  assignee: SharedItemAssignee
  tripId: number
}>()
/** 누른 버튼을 함께 알린다. 시트가 닫히면 그 버튼으로 포커스를 돌려준다(Safari는 누른 버튼에 포커스를 주지 않는다). */
const emit = defineEmits<{ assign: [opener: HTMLElement] }>()

/** 담당자 버튼 이름. 보이는 글자는 이름 하나라 무엇을 하는 버튼인지 붙여 읽힌다. */
const assignLabel = computed(() => {
  const { name } = props.item
  if (props.assignee.kind === 'none') return `${name} 가져갈 사람 정하기, 아직 미정`
  const who = props.assignee.kind === 'me' ? '나' : props.assignee.name
  return `${name} 가져갈 사람 바꾸기, 지금 ${who}`
})

const weight = computed(() => formatItemWeight(props.item))

const sub = computed(() => {
  if (props.assignee.kind !== 'other') return weight.value
  const state = props.item.checked ? '챙김' : '아직 안 챙김'
  return weight.value ? `${weight.value} · ${state}` : state
})
</script>

<template>
  <li class="flex min-h-16 items-center gap-3 py-2">
    <!-- 남의 짐은 상자를 숨기되 자리는 남겨 이름 줄을 맞춘다. -->
    <ItemCheckBox :checked="item.checked" :class="assignee.kind === 'other' && 'invisible'" />
    <RouterLink
      :to="{ name: 'shared-item-edit', params: { tripId, itemId: item.id } }"
      class="flex min-h-11 min-w-0 flex-1 flex-col justify-center"
    >
      <span
        class="text-16 font-bold wrap-break-word"
        :class="item.checked ? 'text-muted' : 'text-ink'"
      >
        {{ item.name }}
      </span>
      <span v-if="sub" class="text-14 text-muted">{{ sub }}</span>
      <!-- 상자는 모양으로만 보이므로 상태를 글자로 읽힌다. S8에서 checkbox로 바꾸면 지운다. -->
      <span v-if="assignee.kind !== 'other'" class="sr-only">
        {{ item.checked ? '챙김' : '아직 안 챙김' }}
      </span>
    </RouterLink>
    <button
      v-if="assignee.kind === 'none'"
      type="button"
      :aria-label="assignLabel"
      class="-mr-2 flex size-11 shrink-0 items-center justify-center text-muted"
      @click="emit('assign', $event.currentTarget as HTMLElement)"
    >
      <span class="relative size-6.5">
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
      </span>
    </button>
    <button
      v-else
      type="button"
      :aria-label="assignLabel"
      class="-mr-2 flex min-h-11 shrink-0 items-center gap-1.5 pr-2 pl-1"
      @click="emit('assign', $event.currentTarget as HTMLElement)"
    >
      <!-- 이름은 최대 10자라 360px에서 짐 이름 칸을 밀지 않게 줄인다. -->
      <span
        class="max-w-24 truncate text-14 font-bold"
        :class="assignee.kind === 'me' ? 'text-ink-2' : 'text-muted'"
      >
        {{ assignee.kind === 'me' ? '나' : assignee.name }}
      </span>
      <MemberAvatar :name="assignee.name" :color-index="assignee.colorIndex" />
    </button>
  </li>
</template>
