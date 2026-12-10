<script setup lang="ts">
/**
 * 진행 막대(홈 공용 짐, 내 짐 맨 위 요약, 내 가방 칸). 바탕은 bg-line이라 회색 칸 안에서도 빈 부분이 보인다
 * (fe_log 12/10 '진행 막대'). label이 없으면 옆 글자가 값을 알리므로 읽히지 않게 둔다.
 */
const props = withDefaults(
  defineProps<{ value: number; label?: string; tone?: 'brand' | 'danger' }>(),
  { label: undefined, tone: 'brand' },
)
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
      :class="props.tone === 'danger' ? 'bg-danger' : 'bg-brand'"
      :style="{ width: `${props.value}%` }"
    />
  </div>
</template>
