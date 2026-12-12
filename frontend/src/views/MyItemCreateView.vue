<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { api, call } from '@/api/client'
import type { components } from '@/api/schema'
import ItemForm, { type ItemFormValue } from '@/components/ItemForm.vue'
import PageHeader from '@/components/PageHeader.vue'
import { Button } from '@/components/ui/button'
import VisibilitySwitch from '@/components/VisibilitySwitch.vue'
import { useMyItems } from '@/composables/useMyItems'
import { useTripErrorHandler } from '@/composables/useTripErrorHandler'
import { emptyItemForm, isValidItemForm } from '@/utils/itemForm'
import { gramsFromKgInput } from '@/utils/format'

type CreateItemRequest = components['schemas']['CreateItemRequest']

/**
 * 내 짐 추가 · 개인/필수(Figma 1122:9111 · 1122:9181).
 * 무게와 위치를 비우면 보내지 않는다. 서버가 품목의 예상 무게와 멤버의 기본 위치를 채운다(api.md 짐).
 * 개인 짐은 '동행자에게 공개'를 고르고 처음은 비공개다. 켰을 때만 `visible`을 보낸다(S17).
 * 반입 경고(S10·S19)는 그 이슈에서 더한다(log 12/10 '짐 화면 나눠 만들기').
 */
const route = useRoute()
const router = useRouter()
const handleError = useTripErrorHandler()

const tripId = computed(() => Number(route.params.tripId))
// 넣기 전에 멤버인지 확인한다. 아니면 토스트와 사이트 입구로(log 12/10 '없는 여행방').
useMyItems(tripId)
const form = ref<ItemFormValue>(emptyItemForm())
const visible = ref(false)
const personal = computed(() => form.value.category === 'PERSONAL')
const sending = ref(false)

const body = computed<CreateItemRequest>(() => {
  const { name, quantity, weightKg, category, location } = form.value
  const weightG = gramsFromKgInput(weightKg)
  return {
    category,
    name: name.trim(),
    quantity: Number(quantity),
    ...(weightG !== null && { weightG }),
    ...(location !== null && { location }),
    ...(personal.value && visible.value && { visible: true }),
  }
})

const valid = computed(() => isValidItemForm(form.value))

// 멱등키가 없는 만들기라 보내는 동안 버튼을 잠근다(frontend/CLAUDE.md).
async function create() {
  if (!valid.value || sending.value) return
  sending.value = true
  try {
    await call(
      api.POST('/trips/{tripId}/items', {
        params: { path: { tripId: tripId.value } },
        body: body.value,
      }),
    )
    await router.replace({ name: 'my-items', params: { tripId: tripId.value } })
  } catch (error) {
    handleError(error)
  } finally {
    sending.value = false
  }
}
</script>

<template>
  <PageHeader title="짐 추가" :back="{ name: 'my-items', params: { tripId } }" />
  <main class="flex flex-col gap-6 px-5 pt-4 pb-safe-6">
    <ItemForm v-model="form" :categories="['PERSONAL', 'REQUIRED']" />
    <VisibilitySwitch v-if="personal" v-model="visible" />
    <div class="flex flex-col gap-3">
      <Button :disabled="!valid || sending" @click="create">추가</Button>
      <p v-if="form.category === 'REQUIRED'" class="text-center text-12 text-muted">
        필수 짐은 모두의 목록에 생기고, 모두의 확정이 풀려요
      </p>
    </div>
  </main>
</template>
