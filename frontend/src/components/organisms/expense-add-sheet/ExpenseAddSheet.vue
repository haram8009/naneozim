<script setup lang="ts">
import { computed, onMounted, ref, useTemplateRef } from 'vue'
import type { components } from '@/api/schema'
import { Button } from '@/components/atoms/button'
import { Sheet, SheetTitle } from '@/components/molecules/sheet'
import { expenseFields, type ExpenseDraft, type ExpenseFields } from '@/utils/expense'
import ExpenseForm from '@/components/organisms/expense-form/ExpenseForm.vue'

/**
 * 지출 추가 시트(Figma 지출 추가 · 입력 전 1122:9707, 남는 원 있음 1114:15739, 금액 오류 1122:9632).
 * 결제자는 보는 멤버, 나눌 사람은 그때 참여한 전원으로 열고(S11) 금액 칸에 포커스를 둔다.
 * 보내기와 멱등키, 닫힌 뒤 포커스를 돌려주는 것, 뒤 화면을 inert로 막는 것은 연 쪽이 한다(ConfirmSheet와 같다).
 * `itemName`을 주면 구매 금액 입력(1122:9483)이다. 제목을 '구매 금액 입력'으로, 항목을 'OO (공용 짐)'으로
 * 고정해 그린다(log 12/14 '구매 금액 입력 문구').
 */
const props = defineProps<{
  members: Pick<components['schemas']['HomeMember'], 'memberId' | 'name'>[]
  payerMemberId: number
  busy?: boolean
  itemName?: string
}>()
const emit = defineEmits<{ submit: [fields: ExpenseFields]; close: [] }>()

const draft = ref<ExpenseDraft>({
  amountWon: null,
  title: props.itemName ?? '',
  payerMemberId: props.payerMemberId,
  shareMemberIds: props.members.map((member) => member.memberId),
})
const invalidPayer = computed(
  () => !props.members.some((m) => m.memberId === draft.value.payerMemberId),
)
const fields = computed(() => (invalidPayer.value ? null : expenseFields(draft.value)))

const sheet = useTemplateRef('sheet')
onMounted(() =>
  sheet.value?.panel?.querySelector<HTMLInputElement>('input[inputmode="numeric"]')?.focus(),
)

function close() {
  if (!props.busy) emit('close')
}
function submit() {
  if (fields.value && !props.busy) emit('submit', fields.value)
}
</script>

<template>
  <Sheet ref="sheet" as="form" :inset="false" @close="close()" @submit.prevent="submit()">
    <SheetTitle class="px-5">
      {{ itemName === undefined ? '지출 추가' : '구매 금액 입력' }}
    </SheetTitle>
    <div class="mt-4 min-h-0 overflow-y-auto px-5">
      <ExpenseForm
        v-model="draft"
        :members="members"
        :fixed-title="itemName === undefined ? undefined : `${itemName} (공용 짐)`"
      />
      <p v-if="invalidPayer" role="alert" class="mt-2 text-14 text-danger">
        결제자를 다시 선택해 주세요.
      </p>
    </div>
    <div class="mt-6 px-5">
      <Button type="submit" class="w-full" :disabled="!fields || busy">지출 등록</Button>
    </div>
  </Sheet>
</template>
