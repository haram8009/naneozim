<script setup lang="ts">
import { computed, onMounted, ref, useId, useTemplateRef } from 'vue'
import type { components } from '@/api/schema'
import { Button } from '@/components/atoms/button'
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

const id = useId()
const draft = ref<ExpenseDraft>({
  amountWon: null,
  title: props.itemName ?? '',
  payerMemberId: props.payerMemberId,
  shareMemberIds: props.members.map((member) => member.memberId),
})
const fields = computed(() => expenseFields(draft.value))

const sheet = useTemplateRef('sheet')
onMounted(() => sheet.value?.querySelector<HTMLInputElement>('input[inputmode="numeric"]')?.focus())

function close() {
  if (!props.busy) emit('close')
}
function submit() {
  if (fields.value && !props.busy) emit('submit', fields.value)
}
</script>

<template>
  <div
    class="fixed inset-0 z-10 flex items-end bg-scrim"
    @click.self="close()"
    @keydown.esc="close()"
  >
    <form
      ref="sheet"
      role="dialog"
      aria-modal="true"
      :aria-labelledby="`${id}-title`"
      class="flex max-h-full w-full flex-col rounded-t-sheet bg-paper pt-7 pb-safe-6"
      @submit.prevent="submit()"
    >
      <h2 :id="`${id}-title`" class="px-5 text-20 font-bold text-ink">
        {{ itemName === undefined ? '지출 추가' : '구매 금액 입력' }}
      </h2>
      <div class="mt-4 min-h-0 overflow-y-auto px-5">
        <ExpenseForm
          v-model="draft"
          :members="members"
          :fixed-title="itemName === undefined ? undefined : `${itemName} (공용 짐)`"
        />
      </div>
      <div class="mt-6 px-5">
        <Button type="submit" class="w-full" :disabled="!fields || busy">지출 등록</Button>
      </div>
    </form>
  </div>
</template>
