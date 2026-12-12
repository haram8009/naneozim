<script setup lang="ts">
import { computed, useId } from 'vue'
import type { components } from '@/api/schema'
import { Field, FieldInput, FieldLabel } from '@/components/ui/field'
import {
  amountError,
  amountFromInput,
  MAX_TITLE_LENGTH,
  shareSummary,
  type ExpenseDraft,
} from '@/utils/expense'
import { formatWon } from '@/utils/settlement'
import MemberChips from './MemberChips.vue'

/**
 * 지출 추가·상세의 금액·항목·결제자·나눌 사람 칸(Figma 지출 추가 1122:9707 · 1114:15739 · 1122:9632,
 * 지출 상세 1122:9802). 버튼은 시트마다 달라 연 쪽이 둔다.
 * 읽기 전용(1122:9954)은 같은 모양으로 그리고 칸을 누르면 `blocked`를 알린다(figma-map '구현할 때').
 */
const props = defineProps<{
  members: Pick<components['schemas']['HomeMember'], 'memberId' | 'name'>[]
  readonly?: boolean
}>()
const draft = defineModel<ExpenseDraft>({ required: true })
const emit = defineEmits<{ blocked: [] }>()

const id = useId()
const error = computed(() => amountError(draft.value.amountWon))
const amountText = computed(() =>
  draft.value.amountWon === null ? '' : formatWon(draft.value.amountWon),
)
const payerName = computed(
  () => props.members.find((m) => m.memberId === draft.value.payerMemberId)?.name ?? '',
)
const summary = computed(() =>
  shareSummary(
    draft.value.amountWon,
    draft.value.shareMemberIds.length,
    payerName.value,
    props.members.length,
  ),
)

// 받은 draft를 고치지 않고 바꾼 칸만 담은 새 값으로 알린다.
function field<K extends keyof ExpenseDraft>(key: K) {
  return computed({
    get: () => draft.value[key],
    set: (value: ExpenseDraft[K]) => {
      draft.value = { ...draft.value, [key]: value }
    },
  })
}
const title = field('title')
const payerMemberId = field('payerMemberId')
const shareMemberIds = field('shareMemberIds')

function onAmountInput(event: Event) {
  const input = event.target as HTMLInputElement
  const parsed = amountFromInput(input.value)
  // 숫자가 아닌 글자(음수, 소수)는 받지 않고 이전 금액을 둔다.
  const amountWon = parsed === undefined ? draft.value.amountWon : parsed
  if (amountWon !== draft.value.amountWon) draft.value = { ...draft.value, amountWon }
  // 같은 값이면 다시 그리지 않으므로 칸의 글자를 직접 맞춘다.
  input.value = amountWon === null ? '' : formatWon(amountWon)
}

function blocked() {
  if (props.readonly) emit('blocked')
}
</script>

<template>
  <div class="flex flex-col gap-5">
    <div class="flex flex-col">
      <label :for="`${id}-amount`" class="text-14 font-bold text-ink-2">금액</label>
      <div
        class="flex items-baseline gap-1 border-b-2 pt-2 pb-1"
        :class="error ? 'border-danger' : draft.amountWon === null ? 'border-line' : 'border-brand'"
      >
        <input
          :id="`${id}-amount`"
          :value="amountText"
          inputmode="numeric"
          autocomplete="off"
          placeholder="0"
          maxlength="13"
          :readonly="readonly"
          :aria-invalid="error ? 'true' : undefined"
          :aria-describedby="error ? `${id}-amount-error` : undefined"
          class="w-0 min-w-0 flex-1 bg-transparent text-40 font-bold text-ink placeholder:text-muted focus:outline-none"
          @input="onAmountInput"
          @click="blocked()"
        />
        <span class="text-20 font-bold text-ink" aria-hidden="true">원</span>
      </div>
      <p v-if="error" :id="`${id}-amount-error`" class="mt-2 text-14 text-danger">{{ error }}</p>
    </div>
    <Field>
      <FieldLabel>어디에 썼나요?</FieldLabel>
      <FieldInput
        v-model="title"
        :maxlength="MAX_TITLE_LENGTH"
        autocomplete="off"
        placeholder="예: 저녁 식사"
        :readonly="readonly"
        @click="blocked()"
      />
    </Field>
    <MemberChips
      v-model="payerMemberId"
      legend="누가 냈나요?"
      :members="members"
      :readonly="readonly"
      @blocked="emit('blocked')"
    />
    <MemberChips
      v-model="shareMemberIds"
      legend="나눌 사람"
      :summary="summary"
      :members="members"
      :readonly="readonly"
      @blocked="emit('blocked')"
    />
  </div>
</template>
