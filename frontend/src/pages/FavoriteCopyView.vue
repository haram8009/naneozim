<script setup lang="ts">
import { computed, nextTick, onScopeDispose, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { api, ApiError, call } from '@/api/client'
import { fetchDefaultLocations } from '@/api/defaultLocations'
import type { components } from '@/api/schema'
import { Button } from '@/components/atoms/button'
import PageHeader from '@/components/molecules/page-header/PageHeader.vue'
import { Stepper } from '@/components/molecules/stepper'
import ItemConditionSheet from '@/components/organisms/item-condition-sheet/ItemConditionSheet.vue'
import { useToastStore } from '@/stores/useToastStore'
import { usePolling } from '@/composables/usePolling'
import { useTripErrorHandler } from '@/composables/useTripErrorHandler'
import { newIdempotencyKey } from '@/utils/expense'
import { defaultLocation } from '@/utils/itemForm'
import { LOCATION_LABELS } from '@/utils/format'

type S = components['schemas']
type Row = S['FavoriteItemResponse'] & {
  confirmed?: S['ItemConditions']
  registered: boolean
  selected: boolean
  result?: S['FavoriteCopyResult']
}
const route = useRoute()
const tripId = computed(() => String(route.params.tripId))
const handleError = useTripErrorHandler()
const rows = ref<Row[]>()
const selected = computed(() => rows.value?.filter((row) => row.selected) ?? [])
const created = computed(() => selected.value.filter((row) => row.result?.result === 'CREATED'))
const pending = computed(() =>
  selected.value.filter((row) => !row.result || row.result.result === 'FAILED'),
)
const failed = ref(false)
const sending = ref(false)
const retry = ref(false)
const finished = ref(false)
const toast = useToastStore()
const sheet = ref<{ row: Row; fields: S['ConditionField'][]; opener: HTMLElement }>()
const identity = ({ name, catalogItem }: Pick<Row, 'name' | 'catalogItem'>) =>
  catalogItem?.catalogItemId ?? name.normalize().replace(/\s+/g, '').toLowerCase()
function closeSheet(conditions?: S['ItemConditions'], quantity?: number) {
  const current = sheet.value
  if (!current) return
  if (conditions) current.row.confirmed = conditions
  if (quantity) current.row.quantity = quantity
  sheet.value = undefined
  void nextTick(() => current.opener.focus())
}
async function checkConditions(row: Row, event: Event) {
  if (sending.value) return
  const opener = event.currentTarget as HTMLElement
  const current = ++generation
  sending.value = true
  try {
    const { name, quantity, catalogItem, location, confirmed } = row
    const input = {
      clientRowId: String(row.id),
      name,
      quantity,
      catalogItemId: catalogItem?.catalogItemId,
      location: location ?? undefined,
      conditions: confirmed,
    }
    const { rows } = await call(
      api.POST('/trips/{tripId}/item-validations', {
        params: { path: { tripId: tripId.value } },
        body: { rows: [input] },
      }),
    )
    if (current !== generation) return
    const fields = rows[0]?.conditionFields
    if (fields?.length) sheet.value = { row, fields, opener }
    else toast.show('입력할 추가 조건이 없어요.')
  } catch (error) {
    if (current === generation) handleError(error)
  } finally {
    if (current === generation) sending.value = false
  }
}
let key = ''
let generation = 0

async function load() {
  if (sending.value || retry.value || finished.value || sheet.value) return
  const current = ++generation
  try {
    const [saved, mine] = await Promise.all([
      call(api.GET('/me/favorite-items')),
      call(api.GET('/trips/{tripId}/me/items', { params: { path: { tripId: tripId.value } } })),
    ])
    if (current !== generation) return
    // 저장한 위치가 없으면 서버가 정한 위치로 시작한다. 이미 보이는 줄은 화면의 위치를 두므로 다시 묻지 않는다.
    const missing = saved.items.filter((f) => {
      const old = rows.value?.find((row) => row.id === f.id)
      return f.location === null && (!old || identity(old) !== identity(f))
    })
    const locations = await fetchDefaultLocations(
      tripId.value,
      missing.map(({ name, catalogItem }) => ({ name, catalogItemId: catalogItem?.catalogItemId })),
    )
    if (current !== generation) return
    const suggested = new Map(missing.map(({ id }, index) => [id, locations[index]]))
    const registeredKeys = new Set(mine.items.map(({ item }) => identity(item)))
    rows.value = saved.items.map((f) => {
      const registered = registeredKeys.has(identity(f))
      const old = rows.value?.find((row) => row.id === f.id)
      const location = f.location ?? suggested.get(f.id) ?? defaultLocation(mine.baggage)
      if (!old) return { ...f, location, registered, selected: !registered }
      if (registered && !old.registered) old.selected = false
      if (old.version !== f.version)
        toast.show('저장한 짐이 바뀌었어요. 추가할 내용을 확인해 주세요.')
      if (identity(old) !== identity(f)) return { ...f, location, registered, selected: false }
      return { ...old, ...f, registered, quantity: old.quantity, location: old.location }
    })
    failed.value = false
  } catch (error) {
    if (current !== generation) return
    failed.value = !rows.value
    handleError(error)
  }
}
function reset() {
  rows.value = undefined
  key = ''
  sheet.value = undefined
  failed.value = sending.value = retry.value = finished.value = false
  void load()
}
watch(tripId, reset, { immediate: true })
onScopeDispose(() => generation++)
usePolling(load)

function toggleAll() {
  const select = !selected.value.length
  rows.value?.forEach((row) => (row.selected = select && !row.registered))
}

async function submit() {
  if (sending.value || !pending.value.length || pending.value.length > 50) return
  sending.value = true
  const current = ++generation
  key ||= newIdempotencyKey()
  const rows = pending.value.map(({ id, quantity, location, confirmed }) => ({
    conditions: confirmed,
    clientRowId: String(id),
    favoriteId: id,
    quantity,
    location,
  }))
  try {
    const response = await call(
      api.POST('/trips/{tripId}/items/batch', {
        params: { path: { tripId: tripId.value }, header: { 'Idempotency-Key': key } },
        body: { rows },
      }),
    )
    if (current !== generation) return
    for (const row of pending.value)
      row.result = response.rows.find((r) => r.clientRowId === String(row.id))
    finished.value = true
    retry.value = false
  } catch (error) {
    if (current !== generation) return
    retry.value = !(error instanceof ApiError && (error.status === 400 || error.status === 409))
    if (!retry.value) key = ''
    handleError(error)
  } finally {
    if (current === generation) sending.value = false
  }
}

function message(r?: S['FavoriteCopyResult']) {
  if (r?.result === 'FAILED') return '추가하지 못했어요.'
  if (r?.result === 'REJECTED')
    return r.code === 'ITEM_NOT_FOUND' ? '저장 목록에 없어요.' : '반입할 수 없어요.'
  if (r?.findings?.includes('INVALID_LOCATION')) return '위치를 바꿔 주세요.'
  if (r?.findings?.length) return '반입 조건을 확인해 주세요.'
  return '추가했어요.'
}
</script>

<template>
  <div :inert="!!sheet">
    <PageHeader title="이번 여행에 추가" :back="{ name: 'favorite-items', params: { tripId } }" />
    <main class="px-5 pt-4 pb-safe-6 text-ink">
      <Button v-if="failed" variant="secondary" class="w-full" @click="load">다시 불러오기</Button>
      <p v-else-if="!rows?.length" role="status">
        {{ rows ? '저장한 짐이 없어요.' : '불러오는 중이에요.' }}
      </p>
      <template v-else-if="finished">
        <h2 role="status" class="text-20 font-bold">{{ created.length }}개를 추가했어요</h2>
        <ul>
          <li v-for="row in selected" :key="row.id" class="border-b border-line py-3">
            <strong class="break-all">{{ row.name }}</strong>
            <RouterLink
              v-if="row.result?.itemId && row.result.findings?.length"
              :to="{ name: 'my-item-edit', params: { tripId, itemId: row.result.itemId } }"
              class="flex min-h-11 items-center font-bold text-brand underline"
              >{{ message(row.result) }}</RouterLink
            >
            <p v-else class="text-14 text-ink-2">{{ message(row.result) }}</p>
          </li>
        </ul>
        <Button v-if="pending.length" :disabled="sending" class="mt-4 w-full" @click="submit"
          >실패한 짐 다시 추가</Button
        >
        <RouterLink
          :to="{ name: 'my-items', params: { tripId } }"
          class="mt-3 flex min-h-12 items-center justify-center font-bold text-brand"
          >내 짐 보기</RouterLink
        >
      </template>
      <template v-else>
        <p class="text-14 text-ink-2">
          짐마다 보관 위치를 확인해 주세요. 표시된 위치로 내 비공개 짐에 추가하고 반입 조건을 다시
          확인해요. 저장한 짐은 바뀌지 않고, 짐 확정은 풀려요.
        </p>
        <fieldset :disabled="sending || retry">
          <div class="mt-3 flex items-center justify-between">
            <h2 class="font-bold">저장한 짐 {{ rows.length }}개</h2>
            <button
              v-if="selected.length || rows.some((row) => !row.registered)"
              class="min-h-11 font-bold text-brand"
              @click="toggleAll"
            >
              {{ selected.length ? '전체 해제' : '전체 선택' }}
            </button>
          </div>
          <p v-if="rows.some((row) => row.registered)" class="text-14 text-ink-2">
            이미 등록된 짐은 직접 선택하면 따로 추가돼요.
          </p>
          <fieldset
            v-for="row in rows"
            :key="row.id"
            :aria-label="row.name"
            class="min-w-0 border-b border-line py-2"
          >
            <label class="flex min-h-11 items-center gap-3 font-bold">
              <input v-model="row.selected" type="checkbox" class="size-5 shrink-0 accent-brand" />
              <span class="break-all">{{ row.name }}</span>
              <span v-if="row.registered" class="ml-auto shrink-0 text-14 text-ink-2"
                >이미 등록됨</span
              >
            </label>
            <div v-if="row.selected" class="space-y-2 pb-2 pl-8">
              <Stepper v-model="row.quantity" inline label="수량" />
              <label class="flex items-center justify-between text-14 font-bold text-ink-2"
                >보관 위치
                <select
                  v-model="row.location"
                  class="h-11 w-33 rounded-md bg-paper px-3 text-16 text-ink border-control"
                >
                  <option :value="null">미정</option>
                  <option v-for="(label, value) in LOCATION_LABELS" :key="value" :value="value">
                    {{ label }}
                  </option>
                </select>
              </label>
              <button
                class="min-h-11 text-14 font-bold text-brand"
                @click="checkConditions(row, $event)"
              >
                {{ row.confirmed ? '추가 조건 수정' : '추가 조건 확인' }}
              </button>
            </div>
          </fieldset>
        </fieldset>
        <div class="sticky bottom-0 bg-paper py-3">
          <p v-if="selected.length > 50" role="alert">한 번에 50개까지 선택할 수 있어요.</p>
          <p v-if="retry" role="alert">결과를 확인하지 못했어요. 같은 짐으로 다시 시도해 주세요.</p>
          <Button
            class="w-full"
            :disabled="sending || !selected.length || selected.length > 50"
            @click="submit"
            >{{ retry ? '다시 시도' : selected.length + '개 추가하기' }}</Button
          >
        </div>
      </template>
    </main>
  </div>
  <ItemConditionSheet
    v-if="sheet"
    :fields="sheet.fields"
    :initial="sheet.row.confirmed ?? sheet.row.conditions"
    :quantity="sheet.row.quantity"
    @confirm="closeSheet"
    @cancel="closeSheet()"
  />
</template>
