<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, useTemplateRef, watch } from 'vue'
import type { components } from '@/api/schema'
import { Button } from '@/components/atoms/button'
import { Sheet, SheetFooter, SheetTitle } from '@/components/molecules/sheet'
import { expenseDraft, expenseFields, type ExpenseDraft, type ExpenseFields } from '@/utils/expense'
import { withSubjectParticle } from '@/utils/josa'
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
  members: components['schemas']['ExpenseMember'][]
  expense: components['schemas']['ExpenseResponse']
  /** 폼 위의 빨간 안내. 동시 수정 충돌에 쓴다. */
  notice?: string | null
  busy?: boolean
}>()
const emit = defineEmits<{ save: [fields: Partial<ExpenseFields>]; delete: []; close: [] }>()

const draft = ref<ExpenseDraft>(expenseDraft(props.expense))
watch(
  () => props.expense,
  (expense) => (draft.value = expenseDraft(expense)),
)
// 분담자는 순서가 바뀌어도 같은 사람들을 고른 것이면 기존 기록을 유지한다.
const sharesChanged = computed(() => {
  const original = props.expense.shareMemberIds
  const ids = draft.value.shareMemberIds
  return ids.length !== original.length || ids.some((id) => !original.includes(id))
})
const active = (id: number) => props.members.some((m) => m.memberId === id && !m.left)
const invalidPayer = computed(
  () =>
    draft.value.payerMemberId !== props.expense.payerMemberId && !active(draft.value.payerMemberId),
)
// 원래 있던 나간 멤버는 남길 수 있고, 새로 넣은 사람만 나가지 않은 멤버여야 한다(S22, log 12/21).
// 원래 있던 나간 멤버도 '나감'으로 보이니 뺄 사람의 이름을 알린다.
const leftNewShares = computed(() =>
  draft.value.shareMemberIds
    .filter((id) => !props.expense.shareMemberIds.includes(id) && !active(id))
    .map((id) => personOf(props.members, id)),
)
/** '하람, 준호 님이', '하람, 탈퇴한 멤버가'. 탈퇴한 멤버에는 '님'을 붙이지 않는다. */
const leftNewSharesText = computed(() => {
  const people = leftNewShares.value
  const names = people.map((person) => person.name).join(', ')
  return withSubjectParticle(people[people.length - 1]?.withdrawn ? names : `${names} 님`)
})
const invalidShares = computed(() => leftNewShares.value.length > 0)
const fields = computed(() => {
  const values = expenseFields(draft.value)
  if (!values || invalidShares.value || invalidPayer.value) return null
  // 서버는 새로 넣거나 바꾼 멤버가 나가지 않았는지 검사한다. 그대로인 칸은 보내지 않아 기존 기록을 유지한다.
  const { payerMemberId, shareMemberIds, ...rest } = values
  return {
    ...rest,
    ...(payerMemberId !== props.expense.payerMemberId && { payerMemberId }),
    ...(sharesChanged.value && { shareMemberIds }),
  }
})
const changed = computed(
  () => JSON.stringify(draft.value) !== JSON.stringify(expenseDraft(props.expense)),
)
/**
 * 읽기 전용 안내. 탈퇴한 사람에게는 말할 수 없어 방장에게만 말하라고 하고, 여럿이어도 번호를 붙이지 않는다(1447:9202).
 * 목록에 없는 사람(등록만 하고 나갔거나 탈퇴함)도 방장만 안내한다.
 */
const readonlyNotice = computed(() => {
  const id = props.expense.registeredByMemberId
  const { name, withdrawn } = personOf(props.members, id)
  const known = props.members.some((m) => m.memberId === id)
  if (withdrawn || !known) {
    return `${withdrawn ? '탈퇴한' : '나간'} 멤버가 등록한 지출이에요. 고치거나 지우려면 방장에게 말해 주세요.`
  }
  return `${name} 님이 등록한 지출이에요. 고치거나 지우려면 ${name} 님이나 방장에게 말해 주세요.`
})

const title = useTemplateRef('title')
onMounted(() => (title.value?.$el as HTMLElement | undefined)?.focus())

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
  <Sheet as="form" :inset="false" @close="close()" @submit.prevent="save()">
    <SheetTitle ref="title" tabindex="-1" class="px-5 focus:outline-none">지출 상세</SheetTitle>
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
      <p v-if="invalidPayer" role="alert" class="mt-2 text-14 text-danger">
        결제자를 다시 선택해 주세요.
      </p>
      <p v-if="invalidShares" role="alert" class="mt-2 text-14 text-danger">
        {{ leftNewSharesText }} 나갔어요. 나눌 사람에서 빼 주세요.
      </p>
      <p
        v-if="!expense.canEdit"
        data-readonly-notice
        :data-flashing="flashing ? 'true' : undefined"
        class="mt-6 text-14 break-keep transition-colors"
        :class="flashing ? 'font-bold text-ink' : 'text-muted'"
      >
        {{ readonlyNotice }}
      </p>
    </div>
    <SheetFooter v-if="expense.canEdit" class="mt-6 px-5">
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
    </SheetFooter>
  </Sheet>
</template>
