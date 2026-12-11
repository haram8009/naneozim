<script setup lang="ts">
/**
 * 진행 막대(홈 공용 짐, 내 짐 맨 위 요약, 내 가방 칸). 바탕은 bg-line이라 회색 칸 안에서도 빈 부분이 보인다
 * (fe_log 12/10 '진행 막대'). label이 없으면 옆 글자가 값을 알리므로 읽히지 않게 둔다.
 */
const props = withDefaults(
  defineProps<{ value: number; label?: string; tone?: 'brand' | 'danger' | 'ink' }>(),
  { label: undefined, tone: 'brand' },
)

/** brand: 진행률, danger: 넘침, ink: 홈 멤버 카드의 가방 남은 정도(Figma Display/Meter tone=bag) */
const TONES = { brand: 'bg-brand', danger: 'bg-danger', ink: 'bg-ink' } as const
</script>

<template>
  <div
    class="h-1.5 overflow-hidden rounded-pill bg-line"
    :role="props.label ? 'progressbar' : undefined"
    :aria-label="props.label"
    :aria-valuemin="props.label ? 0 : undefined"
    :aria-valuemax="props.label ? 100 : undefined"
    :aria-valuenow="props.label ? props.value : undefined"
    :aria-hidden="props.label ? undefined : 'true'"
  >
    <div
      class="h-full rounded-pill"
      :class="TONES[props.tone]"
      :style="{ width: `${props.value}%` }"
    />
  </div>
</template>
