<script setup lang="ts">
import { computed, nextTick, ref, useTemplateRef, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ApiError, api, call } from '@/api/client'
import type { components } from '@/api/schema'
import ConfirmSheet from '@/components/ConfirmSheet.vue'
import ItemForm, { type ItemFormValue } from '@/components/ItemForm.vue'
import PageHeader from '@/components/PageHeader.vue'
import { useTripHome } from '@/composables/useTripHome'
import { useTripErrorHandler } from '@/composables/useTripErrorHandler'
import { useToastStore } from '@/stores/useToastStore'
import { isValidItemForm } from '@/utils/itemForm'
import { gramsFromKgInput, kgInput } from '@/utils/format'
import { withCopula, withObjectParticle } from '@/utils/josa'

type Item = components['schemas']['ItemResponse']
type UpdateItemRequest = components['schemas']['UpdateItemRequest']
/** ApiError.latest는 operation마다 달라 unknown이다. updateItem의 409는 이 모양이다. */
type ItemConflictResponse = components['schemas']['ItemConflictResponse']

/**
 * 공용 짐 수정 · 지출 없음(Figma 1122:7344)과 삭제 확인(1122:7605).
 * 짐 하나를 주는 API가 없어 홈 응답에서 찾는다. 준비 방법(S21)과 가져갈 사람(S6)은 그 이슈에서 더하고,
 * 구매 지출이 있는 짐은 삭제 버튼을 숨긴다(log 12/10 '공용 짐 수정 · 구매 지출 있음').
 */
const route = useRoute()
const router = useRouter()
const toast = useToastStore()
const handleError = useTripErrorHandler()

const tripId = computed(() => Number(route.params.tripId))
const itemId = computed(() => Number(route.params.itemId))
const { home } = useTripHome(tripId)

const item = ref<Item | null>(null)
const form = ref<ItemFormValue>({
  name: '',
  quantity: 1,
  weightKg: '',
  category: 'SHARED',
  location: null,
})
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
}

function backToHome(message?: string) {
  if (message) toast.show(message)
  return router.replace({ name: 'trip-home', params: { tripId: tripId.value } })
}

// 처음 한 번만 채운다. 새로고침(S8)이 붙어도 고치던 칸을 덮지 않는다(ADR 0005).
watch(home, (response) => {
  if (!response || item.value) return
  const found = response.sharedItems.find(({ id }) => id === itemId.value)
  if (found) fill(found)
  else void backToHome('짐을 찾을 수 없어요.')
})

/** 바꾼 칸만. 수량은 보내지 않고(log 12/10 '공용 짐 수량'), 무게 칸이 비면 보내지 않는다. */
const changes = computed<Omit<UpdateItemRequest, 'version'>>(() => {
  const before = item.value
  if (!before) return {}
  const { name, weightKg, location } = form.value
  const weightG = gramsFromKgInput(weightKg)
  return {
    ...(name.trim() !== before.name && { name: name.trim() }),
    ...(weightG !== null && weightG !== before.weightG && { weightG }),
    ...(location !== before.location && location !== null && { location }),
  }
})

const valid = computed(() => isValidItemForm(form.value))

function handleItemError(error: unknown) {
  if (error instanceof ApiError && error.code === 'ITEM_VERSION_CONFLICT' && error.latest) {
    toast.show(error.message)
    fill(error.latest as NonNullable<ItemConflictResponse['latest']>)
  } else if (error instanceof ApiError && error.code === 'ITEM_NOT_FOUND') {
    void backToHome(error.message)
  } else {
    handleError(error)
  }
}

async function save() {
  if (!item.value || !valid.value) return
  if (Object.keys(changes.value).length === 0) return backToHome()
  saving.value = true
  try {
    await call(
      api.PATCH('/trips/{tripId}/items/{itemId}', {
        params: { path: { tripId: tripId.value, itemId: item.value.id } },
        body: { version: item.value.version, ...changes.value },
      }),
    )
    await backToHome()
  } catch (error) {
    handleItemError(error)
  } finally {
    saving.value = false
  }
}

async function remove() {
  if (!item.value) return
  deleting.value = true
  try {
    await call(
      api.DELETE('/trips/{tripId}/items/{itemId}', {
        params: { path: { tripId: tripId.value, itemId: item.value.id } },
      }),
    )
    await backToHome()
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
  <PageHeader
    title="공용 짐 수정"
    :back="{ name: 'trip-home', params: { tripId } }"
    :inert="confirmingDelete"
  />
  <main v-if="item" class="flex flex-col gap-6 px-5 pt-4 pb-safe-6" :inert="confirmingDelete">
    <ItemForm v-model="form" :categories="[]" shared />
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
