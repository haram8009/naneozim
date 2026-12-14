<script setup lang="ts">
import { useId } from 'vue'
import type { components } from '@/api/schema'
import { Segment, SegmentOption } from '@/components/ui/segment'
import { formatWon } from '@/utils/settlement'

/**
 * 공용 짐 추가·수정의 '준비 방법'(Figma 공용 짐 수정 · 지출 없음 1122:7344, 지출 있음 1122:7430 · 1122:7517,
 * 공용 짐 추가 1114:14377). '새로 사야 해요'를 고르면 세 줄 안내를 둔다.
 * 구매 지출이 있으면 칸을 잠그고 산 사람과 금액을 알린다. 지울 수 있는 사람(`canDelete`)에게는
 * 지우면 바꿀 수 있다는 줄을 더한다.
 */
const props = defineProps<{
  purchaseExpense?: components['schemas']['PurchaseExpenseSummary'] | null
}>()
const needsPurchase = defineModel<boolean>({ required: true })
const id = useId()
</script>

<template>
  <div class="flex flex-col gap-3">
    <Segment
      v-model="needsPurchase"
      legend="준비 방법"
      :disabled="!!props.purchaseExpense"
      :aria-describedby="props.purchaseExpense ? `${id}-locked` : undefined"
    >
      <SegmentOption :value="false">이미 있어요</SegmentOption>
      <SegmentOption :value="true">새로 사야 해요</SegmentOption>
    </Segment>
    <div v-if="props.purchaseExpense" class="flex flex-col gap-1">
      <p class="text-14 font-bold text-ink">
        {{ props.purchaseExpense.payerName }} 님이
        {{ formatWon(props.purchaseExpense.amountWon) }}원에 샀어요.
      </p>
      <p :id="`${id}-locked`" class="text-14 break-keep text-muted">
        구매 지출이 있어서 준비 방법은 바꿀 수 없어요.<template
          v-if="props.purchaseExpense.canDelete"
          ><br />지출을 지우면 바꿀 수 있어요.</template
        >
      </p>
    </div>
    <p v-else-if="needsPurchase" class="text-14 break-keep text-muted">
      새로 사야 하는 짐으로 표시돼요.<br />산 사람이 실제 금액을 넣으면 구매 지출로 등록돼요.<br />표시는
      나중에 바꿀 수 있어요.
    </p>
  </div>
</template>
