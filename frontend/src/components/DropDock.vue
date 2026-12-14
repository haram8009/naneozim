<script setup lang="ts">
import type { DropTarget } from '@/utils/carriage'

type Location = DropTarget['location']
type State = 'active' | DropTarget['tone']

/**
 * 끄는 중 놓을 곳 세 칸(Figma 1127:5648 · 1127:5845 'Dock'). 칸마다 놓으면 바뀌는 것을 미리 보인다.
 * `active`는 손가락 아래 칸이고, 지금 들어 있는 칸은 놓아도 옮기지 않아 표시하지 않는다.
 * 끄는 쪽은 `data-drop-location`으로 손가락 아래 칸을 찾는다.
 * 360px에서는 칸 안 좌우 여백을 12에서 8로 줄인다(log 12/14 '끄는 중 놓을 곳 · 360px').
 */
const props = defineProps<{
  targets: DropTarget[]
  active: Location | null
}>()

const ZONE = {
  active: 'border-brand bg-brand-soft',
  warn: 'border-warn bg-warn-bg',
  normal: 'border-line bg-surface',
  current: 'border-line bg-surface opacity-50',
} as const satisfies Record<State, string>

const SUB = {
  active: 'text-brand',
  warn: 'text-warn-ink',
  normal: 'text-muted',
  current: 'text-muted',
} as const satisfies Record<State, string>

function state(target: DropTarget): State {
  return target.tone !== 'current' && target.location === props.active ? 'active' : target.tone
}
</script>

<template>
  <div class="flex flex-col gap-2.5 py-1">
    <p class="text-14 text-muted">어느 가방에 넣을까요?</p>
    <div class="flex items-start gap-2">
      <div
        v-for="target in targets"
        :key="target.location"
        :data-drop-location="target.location"
        :data-state="state(target)"
        :class="[
          'flex min-w-0 flex-1 flex-col gap-0.5 rounded-md border-2 px-2 py-2.5 xs:px-3',
          ZONE[state(target)],
        ]"
      >
        <span class="text-16 font-bold text-ink">{{ target.label }}</span>
        <span v-for="line in target.lines" :key="line" :class="['text-14', SUB[state(target)]]">
          {{ line }}
        </span>
      </div>
    </div>
  </div>
</template>
