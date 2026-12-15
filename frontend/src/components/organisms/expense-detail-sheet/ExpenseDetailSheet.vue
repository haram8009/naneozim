<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, useId, useTemplateRef, watch } from 'vue'
import type { components } from '@/api/schema'
import { Button } from '@/components/atoms/button'
import { expenseDraft, expenseFields, type ExpenseDraft, type ExpenseFields } from '@/utils/expense'
import { personOf } from '@/utils/settlement'
import ExpenseForm from '@/components/organisms/expense-form/ExpenseForm.vue'

/**
 * 지출 상세 시트(Figma 지출 상세 1122:9880, 고치는 중 1122:9802, 읽기 전용 1122:9954, 동시 수정 충돌 1122:10012).
 * 고치기 전에는 '지출 삭제'만, 고치면 '저장'을 옆에 둔다. 고칠 수 없는 멤버(`canEdit` false)에게는
 * 같은 모양을 읽기 전용으로 그리고 버튼 대신 등록한 사람을 알린다. 칸을 누르면 그 안내를 잠깐 강조한다.
 * 다른 값으로 바뀐 `expense`(충돌의 `latest`)를 받으면 폼을 그 값으로 다시 채운다.
 * 보내기, 삭제 확인, 닫힌 뒤 포커스를 돌려주는 것, 뒤 화면을 inert로 막는 것은 연 쪽이 한다.
 */
const props = defineProps<{
  members: Pick<components['schemas']['HomeMember'], 'memberId' | 'name'>[]
  expense: components['schemas']['ExpenseResponse']
  /** 폼 위의 빨간 안내. 동시 수정 충돌에 쓴다. */
  notice?: string | null
  busy?: boolean
}>()
const emit = defineEmits<{ save: [fields: ExpenseFields]; delete: []; close: [] }>()

const id = useId()
const draft = ref<ExpenseDraft>(expenseDraft(props.expense))
watch(
  () => props.expense,
  (expense) => (draft.value = expenseDraft(expense)),
)
const fields = computed(() => expenseFields(draft.value))
const changed = computed(
  () => JSON.stringify(draft.value) !== JSON.stringify(expenseDraft(props.expense)),
)
const registrar = computed(() => personOf(props.members, props.expense.registeredByMemberId).name)

const title = useTemplateRef('title')
onMounted(() => title.value?.focus())

/** 읽기 전용 칸을 누르면 안내를 잠깐 진하게 한다(figma-map '구현할 때'). */
const flashing = ref(false)
let flashTimer: ReturnType<typeof setTimeout> | undefined
function flash() {
  flashing.value = true
  clearTimeout(flashTimer)
  flashTimer = setTimeout(() => (flashing.value = false), 1500)
}
onBeforeUnmount(() => clearTimeout(flashTimer))

function close() {
  if (!props.busy) emit('close')
}
function save() {
  if (props.expense.canEdit && fields.value && !props.busy) emit('save', fields.value)
}
</script>

<template>
  <div
    class="fixed inset-0 z-10 flex items-end bg-scrim"
    @click.self="close()"
    @keydown.esc="close()"
  >
    <form
      role="dialog"
      aria-modal="true"
      :aria-labelledby="`${id}-title`"
      class="flex max-h-full w-full flex-col rounded-t-sheet bg-paper pt-7 pb-safe-6"
      @submit.prevent="save()"
    >
      <h2
        :id="`${id}-title`"
        ref="title"
        tabindex="-1"
        class="px-5 text-20 font-bold text-ink focus:outline-none"
      >
        지출 상세
      </h2>
      <div aria-live="polite" class="px-5">
        <p v-if="notice" class="mt-2 text-14 break-keep text-danger">{{ notice }}</p>
      </div>
      <div class="mt-4 min-h-0 overflow-y-auto px-5">
        <ExpenseForm
          v-model="draft"
          :members="members"
          :readonly="!expense.canEdit"
          @blocked="flash()"
        />
        <p
          v-if="!expense.canEdit"
          data-readonly-notice
          :data-flashing="flashing ? 'true' : undefined"
          class="mt-6 text-14 break-keep transition-colors"
          :class="flashing ? 'font-bold text-ink' : 'text-muted'"
        >
          {{ registrar }} 님이 등록한 지출이에요. 고치거나 지우려면 {{ registrar }} 님이나 방장에게
          말해 주세요.
        </p>
      </div>
      <div v-if="expense.canEdit" class="mt-6 flex gap-2 px-5">
        <Button
          variant="secondary"
          class="flex-1"
          data-delete-expense
          :disabled="busy"
          @click="emit('delete')"
        >
          지출 삭제
        </Button>
        <Button v-if="changed || notice" type="submit" class="flex-1" :disabled="!fields || busy">
          저장
        </Button>
      </div>
    </form>
  </div>
</template>
