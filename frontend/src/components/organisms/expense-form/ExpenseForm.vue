<script setup lang="ts">
import { computed, ref, useId, useTemplateRef, watch } from 'vue'
import type { components } from '@/api/schema'
import { Field, FieldInput, FieldLabel } from '@/components/molecules/field'
import {
  amountError,
  amountFromInput,
  MAX_TITLE_LENGTH,
  shareSummary,
  type ExpenseDraft,
} from '@/utils/expense'
import { formatWon } from '@/utils/settlement'
import MemberChips from '@/components/organisms/member-chips/MemberChips.vue'

/**
 * 지출 추가·상세의 금액·항목·결제자·나눌 사람 칸(Figma 지출 추가 1122:9707 · 1114:15739 · 1122:9632,
 * 지출 상세 1122:9802). 버튼은 시트마다 달라 연 쪽이 둔다.
 * 읽기 전용(1122:9954)은 같은 모양으로 그리고 칸을 누르면 `blocked`를 알린다(figma-map '구현할 때').
 * `fixedTitle`을 주면 항목 칸을 '무엇을 샀나요?'로 바꿔 그 글자로 고정하고 비활성으로 둔다
 * (구매 금액 입력 1122:9483, fe_log 12/13). 보낼 항목은 연 쪽이 정한다.
 */
const props = defineProps<{
  members: (Pick<components['schemas']['ExpenseMember'], 'memberId' | 'name'> & {
    left?: boolean
  })[]
  readonly?: boolean
  fixedTitle?: string
  /** 고치는 지출의 원래 결제자·나눌 사람. 나갔어도 칩을 남겨 다시 고를 수 있다(S22, log 12/21). */
  original?: Pick<ExpenseDraft, 'payerMemberId' | 'shareMemberIds'>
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

// 폴링으로 후보에서 사라진 사람은 칩에서 직접 뺄 수 없다. 기존 지출의 나간 멤버는 목록에 남는다.
const removed = ref(false)
watch(
  () => props.members,
  (members, previous) => {
    const ids = shareMemberIds.value.filter(
      (id) => members.some((m) => m.memberId === id) || !previous.some((m) => m.memberId === id),
    )
    if (ids.length !== shareMemberIds.value.length) {
      shareMemberIds.value = ids
      removed.value = true
    }
  },
)

const digits = (text: string) => text.replace(/\D/g, '')

function onAmountInput(event: Event) {
  const input = event.target as HTMLInputElement
  let text = input.value
  let caret = input.selectionStart ?? text.length
  // 쉼표 바로 뒤에서 지우면 쉼표만 빠져 금액이 그대로다. 브라우저 계산기처럼 쉼표 앞 숫자를 지운다.
  if (
    (event as InputEvent).inputType === 'deleteContentBackward' &&
    caret > 0 &&
    digits(text) === digits(amountText.value)
  ) {
    text = text.slice(0, caret - 1) + text.slice(caret)
    caret -= 1
  }
  const digitsBeforeCaret = digits(text.slice(0, caret)).length
  const parsed = amountFromInput(text)
  // 숫자가 아닌 글자(음수, 소수)는 받지 않고 이전 금액을 둔다.
  const amountWon = parsed === undefined ? draft.value.amountWon : parsed
  if (amountWon !== draft.value.amountWon) draft.value = { ...draft.value, amountWon }
  // 같은 값이면 다시 그리지 않으므로 칸의 글자를 직접 맞추고, 커서는 같은 숫자 뒤에 둔다.
  const formatted = amountWon === null ? '' : formatWon(amountWon)
  input.value = formatted
  if (document.activeElement === input) {
    const position = caretAfterDigits(formatted, digitsBeforeCaret)
    input.setSelectionRange(position, position)
  }
}

/** formatted에서 숫자 count개 바로 뒤의 위치. */
function caretAfterDigits(formatted: string, count: number) {
  if (count <= 0) return 0
  let seen = 0
  for (let i = 0; i < formatted.length; i += 1) {
    if (/\d/.test(formatted[i]!)) seen += 1
    if (seen === count) return i + 1
  }
  return formatted.length
}

const amountInput = useTemplateRef<HTMLInputElement>('amountInput')

function focusAmount() {
  amountInput.value?.focus()
  blocked()
}

function blocked() {
  if (props.readonly) emit('blocked')
}

// 읽기 전용 칸에 키보드로 글자를 치거나 지우려 해도 안내를 강조한다.
// Tab 같은 이동 키와 복사(Ctrl·Cmd 조합)는 두지 않는다.
function blockedKey(event: KeyboardEvent) {
  if (event.ctrlKey || event.metaKey || event.altKey) return
  if (event.key.length === 1 || event.key === 'Backspace' || event.key === 'Delete') blocked()
}
</script>

<template>
  <div class="flex flex-col gap-5">
    <div class="flex flex-col">
      <label :for="`${id}-amount`" class="text-14 font-bold text-ink-2">금액</label>
      <!-- 숫자 칸은 글자 폭만큼만 차지해 '원'이 숫자 바로 뒤에 온다(1122:9707). 남은 밑줄을 눌러도 칸으로 간다. -->
      <div
        class="flex cursor-text items-baseline gap-1 border-b-2 pt-2 pb-1"
        :class="
          error
            ? 'border-danger'
            : draft.amountWon === null
              ? 'border-line focus-within:border-brand'
              : 'border-brand'
        "
        @click.self="focusAmount"
      >
        <span class="relative min-w-0 text-40 font-bold">
          <span class="invisible pr-0.5 whitespace-pre" aria-hidden="true">{{
            amountText || '0'
          }}</span>
          <input
            :id="`${id}-amount`"
            ref="amountInput"
            :value="amountText"
            inputmode="numeric"
            autocomplete="off"
            placeholder="0"
            maxlength="13"
            :readonly="readonly"
            :aria-invalid="error ? 'true' : undefined"
            :aria-describedby="error ? `${id}-amount-unit ${id}-amount-error` : `${id}-amount-unit`"
            class="absolute inset-0 w-full min-w-0 bg-transparent text-ink placeholder:text-muted focus:outline-none"
            @input="onAmountInput"
            @click="blocked()"
            @keydown="blockedKey"
          />
        </span>
        <span :id="`${id}-amount-unit`" class="text-20 font-bold text-ink">원</span>
      </div>
      <!-- 글자를 치는 동안 생긴 오류도 낭독기가 읽도록 늘 있는 알림 영역 안에 둔다. -->
      <div aria-live="polite">
        <p v-if="error" :id="`${id}-amount-error`" class="mt-2 text-14 text-danger">{{ error }}</p>
      </div>
    </div>
    <Field v-if="fixedTitle !== undefined">
      <FieldLabel>무엇을 샀나요?</FieldLabel>
      <FieldInput
        :model-value="fixedTitle"
        disabled
        class="disabled:bg-surface disabled:text-muted"
      />
    </Field>
    <Field v-else>
      <FieldLabel>어디에 썼나요?</FieldLabel>
      <FieldInput
        v-model="title"
        :maxlength="MAX_TITLE_LENGTH"
        autocomplete="off"
        placeholder="예: 저녁 식사"
        :readonly="readonly"
        @click="blocked()"
        @keydown="blockedKey"
      />
    </Field>
    <MemberChips
      v-model="payerMemberId"
      legend="누가 냈나요?"
      :members="members"
      :readonly="readonly"
      :kept="original ? [original.payerMemberId] : undefined"
      @blocked="emit('blocked')"
    />
    <MemberChips
      v-model="shareMemberIds"
      legend="나눌 사람"
      :summary="summary"
      :members="members"
      :readonly="readonly"
      :kept="original?.shareMemberIds"
      @blocked="emit('blocked')"
    />
    <p v-if="removed" role="status" class="text-14 text-muted">
      나간 멤버를 제외했어요. 나눌 사람을 확인해 주세요.
    </p>
  </div>
</template>
