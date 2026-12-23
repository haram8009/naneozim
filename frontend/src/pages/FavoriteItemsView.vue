<script setup lang="ts">
import { computed, nextTick, onScopeDispose, ref, useTemplateRef } from 'vue'
import { useRoute } from 'vue-router'
import { api, ApiError, call } from '@/api/client'
import type { components } from '@/api/schema'
import edit from '@/assets/icons/edit.svg'
import plus from '@/assets/icons/plus.svg'
import AppIcon from '@/components/atoms/app-icon/AppIcon.vue'
import { Button } from '@/components/atoms/button'
import PageHeader from '@/components/molecules/page-header/PageHeader.vue'
import { Sheet, SheetTitle } from '@/components/molecules/sheet'
import ItemForm from '@/components/organisms/item-form/ItemForm.vue'
import { usePolling } from '@/composables/usePolling'
import { useTripErrorHandler } from '@/composables/useTripErrorHandler'
import { useToastStore } from '@/stores/useToastStore'
import { formatG, gInput, gramsFromInput, LOCATION_LABELS } from '@/utils/format'
import { emptyItemForm, isValidItemForm } from '@/utils/itemForm'

type Favorite = components['schemas']['FavoriteItemResponse']
const route = useRoute()
const toast = useToastStore()
const handleError = useTripErrorHandler()
const items = ref<Favorite[]>()
const failed = ref(false)
const editing = ref(false)
const original = ref<Favorite>()
const form = ref(emptyItemForm())
const sending = ref(false)
const title = useTemplateRef<InstanceType<typeof SheetTitle>>('title')
let opener: HTMLElement | null
let revision = 0
const viewport = window.visualViewport
const panelStyle = ref({})
function fitPanel() {
  if (!viewport) return
  const { height, offsetTop } = viewport
  const bottom = Math.max(0, window.innerHeight - height - offsetTop)
  panelStyle.value = { maxHeight: height + 'px', marginBottom: bottom + 'px' }
}
viewport?.addEventListener('resize', fitPanel)
viewport?.addEventListener('scroll', fitPanel)
onScopeDispose(() => {
  viewport?.removeEventListener('resize', fitPanel)
  viewport?.removeEventListener('scroll', fitPanel)
  revision++
})

async function load() {
  if (editing.value) return
  const request = ++revision
  try {
    const result = await call(api.GET('/me/favorite-items'))
    if (request !== revision) return
    items.value = result.items
    failed.value = false
  } catch (error) {
    if (request !== revision) return
    if (!failed.value || (error instanceof ApiError && error.code === 'UNAUTHENTICATED')) {
      handleError(error)
    }
    failed.value = true
  }
}
void load()
usePolling(load)

function description(item: Favorite) {
  const location = item.location && LOCATION_LABELS[item.location]
  const weight =
    item.weightG !== null && (item.weightEstimated ? '예상 ' : '') + formatG(item.weightG)
  return [item.quantity + '개', weight, location].filter(Boolean).join(' · ')
}
function fill(item?: Favorite) {
  original.value = item
  const { name, quantity, location } = item ?? emptyItemForm()
  const weightText = gInput(item?.weightG ?? null)
  form.value = { ...emptyItemForm(), name, quantity, location, weightText }
}
function open(event: MouseEvent, item?: Favorite) {
  fitPanel()
  revision++
  opener = event.currentTarget as HTMLElement
  fill(item)
  editing.value = true
  void nextTick(() => title.value?.$el.focus())
}
function close() {
  editing.value = false
  void nextTick(() => opener?.focus())
}
function replace(item: Favorite) {
  const rows = items.value ?? []
  const index = rows.findIndex((row) => row.id === item.id)
  if (index < 0) items.value = [item, ...rows]
  else rows[index] = item
  failed.value = false
}
const grams = computed(() => gramsFromInput(form.value.weightText))
const valid = computed(
  () => isValidItemForm(form.value) && (original.value?.weightG == null || grams.value !== null),
)

async function save() {
  if (!valid.value || sending.value) return
  sending.value = true
  const request = ++revision
  const before = original.value
  const { quantity, location } = form.value
  const name = form.value.name.trim()
  const weightG = grams.value
  // 예상 무게를 그대로 보내면 직접 입력한 무게로 바뀐다.
  const changes = {
    ...(before?.name !== name && { name }),
    ...(before?.quantity !== quantity && { quantity }),
    ...(weightG !== null && weightG !== before?.weightG && { weightG }),
  }
  try {
    if (before) {
      const body = {
        version: before.version,
        ...changes,
        ...(location !== before.location && { location }),
      }
      const updated = await call(
        api.PATCH('/me/favorite-items/{id}', { params: { path: { id: before.id } }, body }),
      )
      if (request !== revision) return
      replace(updated)
      toast.show('수정했어요.')
    } else {
      const row = { ...changes, clientRowId: '1', name, quantity, ...(location && { location }) }
      const { rows } = await call(api.POST('/me/favorite-items', { body: { rows: [row] } }))
      if (request !== revision) return
      const saved = rows[0]!
      replace(saved.item)
      toast.show(
        saved.result === 'ALREADY_SAVED'
          ? '이미 자주 챙기는 짐에 있어요.'
          : '자주 챙기는 짐에 저장했어요.',
      )
    }
    close()
  } catch (error) {
    if (request !== revision) return
    if (before && error instanceof ApiError) {
      if (error.code === 'ITEM_VERSION_CONFLICT' && error.latest) {
        const latest = error.latest as Favorite
        replace(latest)
        fill(latest)
      } else if (error.code === 'ITEM_NOT_FOUND') {
        close()
        void load()
      }
    }
    handleError(error)
  } finally {
    sending.value = false
  }
}
</script>

<template>
  <div :inert="editing">
    <div class="sticky top-0 z-10">
      <PageHeader
        title="자주 챙기는 짐"
        center
        :back="{ name: 'my-info', params: { tripId: String(route.params.tripId) } }"
      />
      <button
        aria-label="짐 추가"
        :disabled="!items"
        class="absolute top-1.5 right-2 z-10 flex size-11 items-center justify-center"
        @click="open($event)"
      >
        <AppIcon :src="plus" class="size-6" />
      </button>
    </div>
    <main class="px-5 pb-safe-6">
      <Button v-if="failed" variant="secondary" class="w-full" @click="load">다시 불러오기</Button>
      <p v-else-if="!items?.length" role="status" class="py-12 text-center text-16 text-muted">
        {{ items ? '저장한 짐이 없어요' : '불러오는 중이에요.' }}
      </p>
      <ul>
        <li
          v-for="item in items"
          :key="item.id"
          class="flex items-center gap-3 border-b border-line py-4"
        >
          <div class="min-w-0 flex-1">
            <p class="text-16 font-bold wrap-break-word text-ink">{{ item.name }}</p>
            <p class="mt-1 text-14 text-muted">{{ description(item) }}</p>
          </div>
          <button
            :aria-label="item.name + ' 수정'"
            class="flex size-11 shrink-0 items-center justify-center"
            @click="open($event, item)"
          >
            <AppIcon :src="edit" class="size-5" />
          </button>
        </li>
      </ul>
    </main>
  </div>
  <Sheet
    v-if="editing"
    as="form"
    :style="panelStyle"
    @submit.prevent="save"
    @close="!sending && close()"
  >
    <SheetTitle ref="title" tabindex="-1">{{
      original ? '기본 정보 수정' : '자주 챙기는 짐 추가'
    }}</SheetTitle>
    <fieldset class="min-h-0 min-w-0 overflow-y-auto py-5" :disabled="sending">
      <ItemForm
        v-model="form"
        :categories="[]"
        :weight-estimated="original?.weightEstimated && original.weightG === grams"
      >
        <template #location>
          <Button v-if="form.location" variant="ghost" size="md" @click="form.location = null"
            >위치 선택 해제</Button
          >
        </template>
      </ItemForm>
    </fieldset>
    <div class="flex gap-2">
      <Button variant="secondary" class="flex-1" :disabled="sending" @click="close">취소</Button>
      <Button type="submit" class="flex-1" :disabled="!valid || sending">저장하기</Button>
    </div>
  </Sheet>
</template>
