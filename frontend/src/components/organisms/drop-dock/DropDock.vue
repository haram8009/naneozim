<script setup lang="ts">
import type { DropTarget } from '@/utils/carriage'

type Location = DropTarget['location']
/** 칸의 바탕·테두리 */
type Box = 'active' | 'warn' | 'normal' | 'current'

/**
 * 끄는 중 놓을 곳 세 칸(Figma 1127:5648 · 1127:5845 'Dock'). 칸마다 놓으면 바뀌는 것을 미리 보인다.
 * `active`는 손가락 아래 칸이다. 넣을 수 없는 칸은 손가락이 올라가도 주황 경고로 두고, 지금 칸은 놓아도
 * 옮기지 않아 표시하지 않는다. 허용량을 넘는 칸은 무게 글씨만 주황이다(log 12/14 '끄는 중 놓을 곳 문구').
 * 끄는 쪽은 `data-drop-location`으로 손가락 아래 칸을 찾는다.
 * 360px에서는 칸 안 좌우 여백을 12에서 8로 줄이고(log 12/14 '끄는 중 놓을 곳 · 360px'),
 * 무게 글씨는 화살표 뒤에서만 줄이 바뀌게 한다.
 */
const props = defineProps<{
  targets: DropTarget[]
  active: Location | null
}>()

const BOX = {
  active: 'border-brand bg-brand-soft',
  warn: 'border-warn bg-warn-bg',
  normal: 'border-line bg-surface',
  current: 'border-line bg-surface opacity-50',
} as const satisfies Record<Box, string>

const SUB = {
  active: 'text-brand',
  warn: 'text-warn-ink',
  normal: 'text-muted',
  current: 'text-muted',
} as const satisfies Record<Box, string>

function box(target: DropTarget): Box {
  if (target.tone === 'warn' || target.tone === 'current') return target.tone
  return target.location === props.active ? 'active' : 'normal'
}

/** 첫 줄이 허용량을 넘는 무게면 주황 */
function over(target: DropTarget, index: number) {
  return target.tone === 'over' && index === 0
}

/** '12.5 → 13.1 kg'가 화살표 뒤에서만 줄이 바뀌게 수와 단위를 붙인다. */
function keepTogether(line: string) {
  return line.replace(/ (→|kg)/g, ' $1')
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
        :data-state="box(target)"
        :class="[
          'flex min-w-0 flex-1 flex-col gap-0.5 rounded-md border-2 px-2 py-2.5 xs:px-3',
          BOX[box(target)],
        ]"
      >
        <span class="text-16 font-bold text-ink">{{ target.label }}</span>
        <span
          v-for="(line, index) in target.lines"
          :key="line"
          :data-tone="over(target, index) ? 'over' : undefined"
          :class="['text-14', over(target, index) ? 'text-warn' : SUB[box(target)]]"
        >
          {{ keepTogether(line) }}
        </span>
      </div>
    </div>
  </div>
</template>
