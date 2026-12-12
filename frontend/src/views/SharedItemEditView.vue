<script setup lang="ts">
import { computed, nextTick, ref, useTemplateRef, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ApiError, api, call, itemConflictLatest } from '@/api/client'
import type { components } from '@/api/schema'
import AssigneeField from '@/components/AssigneeField.vue'
import ConfirmSheet from '@/components/ConfirmSheet.vue'
import ItemForm, { type ItemFormValue } from '@/components/ItemForm.vue'
import PageHeader from '@/components/PageHeader.vue'
import { useItemEditTarget } from '@/composables/useItemEditTarget'
import { useTripHome } from '@/composables/useTripHome'
import { useTripErrorHandler } from '@/composables/useTripErrorHandler'
import { useToastStore } from '@/stores/useToastStore'
import { assigneeOptions } from '@/utils/assignee'
import { isValidItemForm } from '@/utils/itemForm'
import { gramsFromKgInput, kgInput } from '@/utils/format'
import { withCopula, withObjectParticle } from '@/utils/josa'

type Item = components['schemas']['ItemResponse']
type UpdateItemRequest = components['schemas']['UpdateItemRequest']

/**
 * 공용 짐 수정 · 지출 없음(Figma 1122:7344)과 삭제 확인(1122:7605).
 * 짐 하나를 주는 API가 없어 홈 응답에서 찾는다. 준비 방법(S21)은 그 이슈에서 더하고,
 * 구매 지출이 있는 짐은 삭제 버튼을 숨긴다(log 12/10 '공용 짐 수정 · 구매 지출 있음').
 * 가져갈 사람은 다른 칸과 함께 PATCH 한 번으로 저장한다. '아직 미정'도 저장하기가 확인이다
 * (log 12/11 '공용 짐 수정 · 담당 비우기', 12/12 '공용 짐 수정의 담당자').
 */
const route = useRoute()
const router = useRouter()
const toast = useToastStore()
const handleError = useTripErrorHandler()

const { target, tripId, isCurrent } = useItemEditTarget()
const { home } = useTripHome(tripId)
/** 연 목록. 내 짐에서 열었으면 내 짐으로, 아니면 홈으로 돌아간다(log 12/10 '내 짐의 공용 짐 줄'). */
const list = computed(() => ({
  name: route.query.from === 'my-items' ? 'my-items' : 'trip-home',
  params: { tripId: tripId.value },
}))

const item = ref<Item | null>(null)
const form = ref<ItemFormValue>({
  name: '',
  quantity: 1,
  weightKg: '',
  category: 'SHARED',
  location: null,
})
const assigneeId = ref<number | null>(null)
const saving = ref(false)
const deleting = ref(false)
const confirmingDelete = ref(false)
const deleteButton = useTemplateRef('delete-button')

// 시트가 닫히면 포커스를 공용 짐 삭제 버튼으로 돌려준다.
watch(confirmingDelete, (open) => {
  if (!open) void nextTick(() => deleteButton.value?.focus())
})

function fill(next: Item) {
  item.value = next
  form.value = {
    name: next.name,
    quantity: next.quantity,
    weightKg: kgInput(next.weightG),
    category: 'SHARED',
    location: next.location,
  }
  assigneeId.value = next.assigneeMemberId
}

/** 칸에는 지금 담당자를 고른 채 두고 '지금 가져가는 사람'은 붙이지 않는다(Figma 1122:7344). */
const options = computed(() => {
  if (!home.value) return []
  const { members, sharedItems, me } = home.value
  return assigneeOptions(members, sharedItems, me.memberId, null)
})

function backToList(message?: string) {
  if (!isCurrent()) return
  if (message) toast.show(message)
  return router.replace(list.value)
}

// 처음 한 번만 채운다. 새로고침(S8)이 붙어도 고치던 칸을 덮지 않는다(ADR 0005).
watch(home, (response) => {
  if (!response || item.value) return
  const found = response.sharedItems.find(({ id }) => id === target.itemId)
  if (found) fill(found)
  else void backToList('짐을 찾을 수 없어요.')
})

/**
 * 바꾼 칸만. 수량은 보내지 않고(log 12/10 '공용 짐 수량'), 무게 칸이 비면 보내지 않는다.
 * 담당자가 바뀌면 서버가 체크를 풀고 위치를 새 담당자의 기본값으로 둔다(보낸 위치보다 앞선다).
 */
const changes = computed<Omit<UpdateItemRequest, 'version'>>(() => {
  const before = item.value
  if (!before) return {}
  const { name, weightKg, location } = form.value
  const weightG = gramsFromKgInput(weightKg)
  return {
    ...(name.trim() !== before.name && { name: name.trim() }),
    ...(weightG !== null && weightG !== before.weightG && { weightG }),
    ...(location !== before.location && location !== null && { location }),
    ...(assigneeId.value !== before.assigneeMemberId && { assigneeMemberId: assigneeId.value }),
  }
})

const valid = computed(() => isValidItemForm(form.value))

function handleItemError(error: unknown) {
  if (!isCurrent()) return
  const latest = itemConflictLatest(error)
  if (error instanceof ApiError && latest) {
    toast.show(error.message)
    fill(latest)
  } else if (error instanceof ApiError && error.code === 'ITEM_NOT_FOUND') {
    void backToList(error.message)
  } else {
    handleError(error)
  }
}

async function save() {
  if (!isCurrent() || !item.value || !valid.value || saving.value) return
  if (Object.keys(changes.value).length === 0) return backToList()
  saving.value = true
  try {
    await call(
      api.PATCH('/trips/{tripId}/items/{itemId}', {
        params: { path: target },
        body: { version: item.value.version, ...changes.value },
      }),
    )
    await backToList()
  } catch (error) {
    handleItemError(error)
  } finally {
    saving.value = false
  }
}

async function remove() {
  if (!isCurrent() || !item.value || deleting.value) return
  deleting.value = true
  try {
    await call(
      api.DELETE('/trips/{tripId}/items/{itemId}', {
        params: { path: target },
      }),
    )
    await backToList()
  } catch (error) {
    confirmingDelete.value = false
    handleItemError(error)
  } finally {
    deleting.value = false
  }
}

/** 담당자가 있으면 이름을 알린다(S5). */
const deleteBody = computed(() => {
  const assignee = home.value?.members.find((m) => m.memberId === item.value?.assigneeMemberId)
  const gone = '모두의 목록에서 사라져요.'
  return [assignee ? `${gone} 담당자는 ${withCopula(assignee.name)}.` : gone]
})
</script>

<template>
  <PageHeader title="공용 짐 수정" :back="list" :inert="confirmingDelete" />
  <main v-if="item" class="flex flex-col gap-6 px-5 pt-4 pb-safe-6" :inert="confirmingDelete">
    <ItemForm v-model="form" :categories="[]" shared />
    <AssigneeField v-model="assigneeId" :options="options" />
    <div class="flex gap-3">
      <button
        v-if="!item.purchaseExpense"
        ref="delete-button"
        type="button"
        class="h-13 flex-1 rounded-md bg-surface text-16 font-bold text-ink disabled:opacity-50"
        :disabled="saving"
        @click="confirmingDelete = true"
      >
        공용 짐 삭제
      </button>
      <button
        type="button"
        class="h-13 flex-1 rounded-md bg-brand text-16 font-bold text-on-brand disabled:opacity-50"
        :disabled="!valid || saving"
        @click="save"
      >
        저장하기
      </button>
    </div>
  </main>
  <ConfirmSheet
    v-if="item && confirmingDelete"
    :title="`${withObjectParticle(item.name)} 지울까요?`"
    :body="deleteBody"
    confirm-label="지우기"
    :busy="deleting"
    @confirm="remove"
    @cancel="confirmingDelete = false"
  />
</template>
