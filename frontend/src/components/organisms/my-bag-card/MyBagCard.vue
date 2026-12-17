<script setup lang="ts">
import { computed } from 'vue'
import { RouterLink } from 'vue-router'
import type { components } from '@/api/schema'
import { barPercent, formatKg, formatKgOf } from '@/utils/format'
import ProgressBar from '@/components/atoms/progress-bar/ProgressBar.vue'
import { buttonVariants } from '@/components/atoms/button'

type Schemas = components['schemas']

/**
 * 내 짐 맨 위 '내 가방' 칸(Figma 1127:4922, 허용량 없음 1122:8361).
 * '허용량 수정 ›'·'허용량 넣기'는 수하물 허용량 화면을 연다(log '수하물 허용량 진입').
 */
const props = defineProps<{
  tripId: number
  baggage: Schemas['BaggageResponse'] | null
  bag: Schemas['BagSummary']
}>()

const rows = computed(() => {
  const { baggage, bag } = props
  if (!baggage || baggage.noFlight) return []
  const lines = [
    {
      label: '기내',
      totalG: bag.cabinTotalG,
      limitG: baggage.cabinAllowanceG,
      overG: bag.cabinOverG,
    },
    {
      label: '위탁',
      totalG: bag.checkedTotalG,
      limitG: baggage.checkedAllowanceG,
      overG: bag.checkedOverG,
    },
  ]
  // 항공편이 있으면 허용량은 둘 다 온다(api.md). 비어 온 줄과 0kg인 줄(그 가방 없음)은 그리지 않는다.
  return lines.flatMap(({ limitG, ...line }) => {
    if (limitG === null || limitG === 0) return []
    return [{ ...line, limitG, percent: barPercent(line.totalG, limitG) }]
  })
})

const baggageRoute = computed(() => ({ name: 'baggage', params: { tripId: props.tripId } }))
</script>

<template>
  <section
    v-if="baggage"
    aria-labelledby="my-bag-title"
    class="flex flex-col gap-2.5 rounded-md bg-surface px-4 py-3.5"
  >
    <div class="flex items-center justify-between gap-3">
      <h2 id="my-bag-title" class="text-14 font-bold text-ink">내 가방</h2>
      <RouterLink
        :to="baggageRoute"
        class="-my-3 flex min-h-11 items-center text-14 font-bold text-brand"
      >
        허용량 수정&nbsp;<span aria-hidden="true">›</span>
      </RouterLink>
    </div>
    <p v-if="baggage.noFlight" class="text-14 text-muted">항공편 없음 · 무게 제한 없이 챙겨요</p>
    <div v-for="row in rows" :key="row.label" class="flex items-center gap-3 text-14">
      <span class="w-8 shrink-0 text-muted">{{ row.label }}</span>
      <ProgressBar
        class="flex-1"
        :value="row.overG > 0 ? 100 : row.percent"
        :tone="row.overG > 0 ? 'danger' : 'brand'"
      />
      <span
        class="shrink-0 tabular-nums"
        :class="row.overG > 0 ? 'font-bold text-danger' : 'text-ink-2'"
      >
        {{ formatKgOf(row.totalG, row.limitG) }}
        <template v-if="row.overG > 0"> · {{ formatKg(row.overG) }} 넘음</template>
      </span>
    </div>
  </section>
  <section
    v-else
    aria-labelledby="my-bag-title"
    class="flex flex-col gap-3 rounded-md border border-line bg-paper px-4 py-4 break-keep"
  >
    <div class="flex flex-col gap-1">
      <h2 id="my-bag-title" class="text-14 font-bold text-ink">내 가방</h2>
      <p class="text-14 text-muted">
        비행기를 타면 수하물 허용량을 넣어 주세요.<br />
        가방이 얼마나 찼는지 보이고, 넣어야 확정할 수 있어요.
      </p>
    </div>
    <RouterLink
      :to="baggageRoute"
      :class="[buttonVariants({ variant: 'secondary' }), 'flex items-center justify-center']"
    >
      허용량 넣기
    </RouterLink>
    <p class="text-14 text-muted">비행기를 안 타면 '허용량 넣기'에서 '항공편 없음'을 골라요.</p>
  </section>
</template>
