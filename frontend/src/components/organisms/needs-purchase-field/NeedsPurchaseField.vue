<script setup lang="ts">
import { computed, useId, useTemplateRef } from 'vue'
import { RouterLink, type RouteLocationRaw } from 'vue-router'
import type { components } from '@/api/schema'
import { Tag } from '@/components/atoms/tag'
import { Segment, SegmentOption } from '@/components/molecules/segment'
import { withSubjectParticle } from '@/utils/josa'
import { formatWon } from '@/utils/settlement'

/**
 * 공용 짐 추가·수정의 '준비 방법'(Figma 공용 짐 수정 · 지출 없음 1122:7344, 지출 있음 1122:7430 · 1122:7517,
 * 공용 짐 추가 1114:14377). '새로 사야 해요'를 고르면 세 줄 안내를 둔다.
 * 구매 지출이 있으면 칸을 잠그고 산 사람과 금액을 알린다. 산 사람이 나갔으면 이름 옆에 '나감'(S22),
 * 탈퇴했으면 '님' 없이 '탈퇴한 멤버가'로 쓴다(1447:9289). 지울 수 있는 사람(`canDelete`)에게는
 * 지우면 바꿀 수 있다는 줄과, `expenseTo`가 있으면 '경비에서 지출 보기 ›'를 더한다(log 12/13).
 * 링크는 글자 높이로 그리고 누르는 영역만 44px로 넓힌다(figma-map '구현할 때').
 */
const props = defineProps<{
  purchaseExpense?: components['schemas']['PurchaseExpenseSummary'] | null
  expenseTo?: RouteLocationRaw
  /** 구매 지출이 없을 때 '샀어요, 금액 입력하기 ›'를 둔다(공용 짐 수정만, log 12/13 '샀어요 링크'). */
  purchasable?: boolean
}>()
const needsPurchase = defineModel<boolean>({ required: true })
const emit = defineEmits<{ purchase: [] }>()

const purchaseButton = useTemplateRef('purchase-button')
const fact = useTemplateRef('fact')
/** 구매 금액 입력을 닫은 뒤 연 쪽이 포커스를 돌려준다. 등록돼 링크가 사라졌으면 산 사람 안내로 옮긴다. */
defineExpose({
  focusPurchase: () => purchaseButton.value?.focus(),
  focusFact: () => fact.value?.focus(),
})
const id = useId()
/** 탈퇴한 산 사람. 아니면 null. */
const withdrawnPayer = computed(() =>
  props.purchaseExpense?.payerWithdrawn
    ? withSubjectParticle(props.purchaseExpense.payerName)
    : null,
)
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
      <p ref="fact" tabindex="-1" class="text-14 font-bold text-ink">
        <template v-if="withdrawnPayer">{{ withdrawnPayer }}</template>
        <template v-else
          >{{ props.purchaseExpense.payerName
          }}<template v-if="props.purchaseExpense.payerLeft"
            >{{ ' ' }}<Tag class="align-text-bottom">나감</Tag></template
          >
          님이</template
        >
        {{ formatWon(props.purchaseExpense.amountWon) }}원에 샀어요.
      </p>
      <p :id="`${id}-locked`" class="text-14 break-keep text-muted">
        구매 지출이 있어서 준비 방법은 바꿀 수 없어요.<template
          v-if="props.purchaseExpense.canDelete"
          ><br />지출을 지우면 바꿀 수 있어요.</template
        >
      </p>
      <RouterLink
        v-if="props.purchaseExpense.canDelete && props.expenseTo"
        :to="props.expenseTo"
        class="-my-3 inline-flex min-h-11 items-center self-start text-14 font-bold text-brand"
      >
        경비에서 지출 보기 ›
      </RouterLink>
    </div>
    <p v-else-if="needsPurchase" class="text-14 break-keep text-muted">
      새로 사야 하는 짐으로 표시돼요.<br />산 사람이 실제 금액을 넣으면 구매 지출로 등록돼요.<br />표시는
      나중에 바꿀 수 있어요.
    </p>
    <button
      v-if="!props.purchaseExpense && props.purchasable"
      ref="purchase-button"
      type="button"
      class="-my-3 inline-flex min-h-11 items-center self-start text-14 font-bold text-brand"
      @click="emit('purchase')"
    >
      샀어요, 금액 입력하기 ›
    </button>
  </div>
</template>
