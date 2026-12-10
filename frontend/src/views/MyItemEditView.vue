<script setup lang="ts">
import { computed, nextTick, ref, useTemplateRef, watch } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'
import { ApiError, api, call } from '@/api/client'
import type { components } from '@/api/schema'
import chevronRight from '@/assets/icons/chevron-right.svg'
import AppIcon from '@/components/AppIcon.vue'
import ConfirmSheet from '@/components/ConfirmSheet.vue'
import ItemForm, { type ItemFormValue } from '@/components/ItemForm.vue'
import { useMyItems } from '@/composables/useMyItems'
import { useTripErrorHandler } from '@/composables/useTripErrorHandler'
import { useToastStore } from '@/stores/useToastStore'
import { gramsFromKgInput, kgInput } from '@/utils/format'
import { withObjectParticle } from '@/utils/josa'

type Item = components['schemas']['ItemResponse']
type UpdateItemRequest = components['schemas']['UpdateItemRequest']
/** ApiError.latest는 operation마다 달라 unknown이다. updateItem의 409는 이 모양이다. */
type ItemConflictResponse = components['schemas']['ItemConflictResponse']

/**
 * 내 짐 수정 · 개인/필수(Figma 1122:8205 · 1122:8282)와 삭제 확인(1122:8561 · 1122:9019).
 * 짐 하나를 주는 API가 없어 내 짐 응답에서 찾는다. 공용 짐은 공용 짐 수정에서 고친다.
 */
const route = useRoute()
const router = useRouter()
const toast = useToastStore()
const handleError = useTripErrorHandler()

const tripId = computed(() => Number(route.params.tripId))
const itemId = computed(() => Number(route.params.itemId))
const { myItems } = useMyItems(tripId)

const item = ref<Item | null>(null)
const form = ref<ItemFormValue>({
  name: '',
  quantity: 1,
  weightKg: '',
  category: 'PERSONAL',
  location: null,
})
const saving = ref(false)
const deleting = ref(false)
const confirmingDelete = ref(false)
const deleteButton = useTemplateRef('delete-button')

// 시트가 닫히면 포커스를 짐 삭제 버튼으로 돌려준다.
watch(confirmingDelete, (open) => {
  if (!open) void nextTick(() => deleteButton.value?.focus())
})

function fill(next: Item) {
  item.value = next
  form.value = {
    name: next.name,
    quantity: next.quantity,
    weightKg: kgInput(next.weightG),
    category: next.category,
    location: next.location,
  }
}

function backToList(message?: string) {
  if (message) toast.show(message)
  return router.replace({ name: 'my-items', params: { tripId: tripId.value } })
}

// 처음 한 번만 채운다. 새로고침(S8)이 붙어도 고치던 칸을 덮지 않는다(ADR 0005).
watch(myItems, (response) => {
  if (!response || item.value) return
  const found = response.items.find(
    ({ item: i }) => i.id === itemId.value && i.category !== 'SHARED',
  )
  if (found) fill(found.item)
  else void backToList('짐을 찾을 수 없어요.')
})

/** 바꾼 칸만. 무게 칸이 비면 보내지 않는다(log 12/10 '짐 수정의 빈 무게 칸'). */
const changes = computed<Omit<UpdateItemRequest, 'version'>>(() => {
  const before = item.value
  if (!before) return {}
  const { name, quantity, weightKg, category, location } = form.value
  const weightG = gramsFromKgInput(weightKg)
  return {
    ...(name.trim() !== before.name && { name: name.trim() }),
    ...(quantity !== before.quantity && quantity !== '' && { quantity }),
    ...(weightG !== null && weightG !== before.weightG && { weightG }),
    ...(category !== before.category && { category }),
    ...(location !== before.location && location !== null && { location }),
  }
})

const valid = computed(() => {
  const { name, quantity, weightKg } = form.value
  const length = name.trim().length
  return (
    length >= 1 &&
    length <= 20 &&
    Number.isInteger(quantity) &&
    Number(quantity) >= 1 &&
    !Number.isNaN(gramsFromKgInput(weightKg))
  )
})

function handleItemError(error: unknown) {
  if (error instanceof ApiError && error.code === 'ITEM_VERSION_CONFLICT' && error.latest) {
    toast.show(error.message)
    fill(error.latest as NonNullable<ItemConflictResponse['latest']>)
  } else if (error instanceof ApiError && error.code === 'ITEM_NOT_FOUND') {
    void backToList(error.message)
  } else {
    handleError(error)
  }
}

async function save() {
  if (!item.value || !valid.value) return
  if (Object.keys(changes.value).length === 0) return backToList()
  saving.value = true
  try {
    await call(
      api.PATCH('/trips/{tripId}/items/{itemId}', {
        params: { path: { tripId: tripId.value, itemId: item.value.id } },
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
  if (!item.value) return
  deleting.value = true
  try {
    await call(
      api.DELETE('/trips/{tripId}/items/{itemId}', {
        params: { path: { tripId: tripId.value, itemId: item.value.id } },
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

const required = computed(() => item.value?.category === 'REQUIRED')
const deleteBody = computed(() =>
  required.value
    ? ['모두의 필수 목록에서 사라져요.', '다른 멤버가 이미 체크했어도 함께 사라져요.']
    : ['내 짐에서 사라져요. 목록을 확정했다면 확정이 풀려요.'],
)
</script>

<template>
  <header class="flex h-14 items-center gap-1 px-2" :inert="confirmingDelete">
    <RouterLink
      :to="{ name: 'my-items', params: { tripId } }"
      aria-label="뒤로"
      class="flex size-11 items-center justify-center text-ink"
    >
      <AppIcon :src="chevronRight" class="size-6 rotate-180" />
    </RouterLink>
    <h1 class="text-20 font-bold text-ink">짐 수정</h1>
  </header>
  <main v-if="item" class="flex flex-col gap-6 px-5 pt-4 pb-safe-6" :inert="confirmingDelete">
    <ItemForm
      v-model="form"
      :categories="['PERSONAL', 'REQUIRED']"
      :name-hint="
        required
          ? ['이름을 바꾸면 모두의 목록에서 바뀌어요.', '수량과 무게는 내 것만 바뀌어요.']
          : undefined
      "
    />
    <div class="flex flex-col gap-3">
      <button
        type="button"
        class="h-13 rounded-md bg-brand text-16 font-bold text-on-brand disabled:opacity-50"
        :disabled="!valid || saving"
        @click="save"
      >
        저장
      </button>
      <button
        type="button"
        class="h-11 text-14 font-bold text-muted disabled:opacity-50"
        ref="delete-button"
        :disabled="saving"
        @click="confirmingDelete = true"
      >
        짐 삭제
      </button>
      <p v-if="required" class="text-center text-12 text-muted">
        개인으로 바꾸면 다른 멤버 목록에서 빠져요.
      </p>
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
