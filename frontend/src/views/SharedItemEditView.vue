<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ApiError, api, call } from '@/api/client'
import type { components } from '@/api/schema'
import ItemForm, { type ItemFormValue } from '@/components/ItemForm.vue'
import PageHeader from '@/components/PageHeader.vue'
import { useTripHome } from '@/composables/useTripHome'
import { useTripErrorHandler } from '@/composables/useTripErrorHandler'
import { useToastStore } from '@/stores/useToastStore'
import { isValidItemForm } from '@/utils/itemForm'
import { gramsFromKgInput, kgInput } from '@/utils/format'

type Item = components['schemas']['ItemResponse']
type UpdateItemRequest = components['schemas']['UpdateItemRequest']
/** ApiError.latest는 operation마다 달라 unknown이다. updateItem의 409는 이 모양이다. */
type ItemConflictResponse = components['schemas']['ItemConflictResponse']

/**
 * 공용 짐 수정 · 지출 없음(Figma 1122:7344). 삭제는 다음 PR에서 붙인다.
 * 짐 하나를 주는 API가 없어 홈 응답에서 찾는다. 준비 방법(S21)과 가져갈 사람(S6)은 그 이슈에서 더한다.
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
</script>

<template>
  <PageHeader title="공용 짐 수정" :back="{ name: 'trip-home', params: { tripId } }" />
  <main v-if="item" class="flex flex-col gap-6 px-5 pt-4 pb-safe-6">
    <ItemForm v-model="form" :categories="[]" shared />
    <div class="flex gap-3">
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
</template>
