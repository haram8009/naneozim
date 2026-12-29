<script setup lang="ts">
import { computed, nextTick, onScopeDispose, ref, useTemplateRef, watch } from 'vue'
import { useRoute } from 'vue-router'
import { api, ApiError, call } from '@/api/client'
import type { components } from '@/api/schema'
import edit from '@/assets/icons/edit.svg'
import plus from '@/assets/icons/plus.svg'
import trash from '@/assets/icons/trash.svg'
import AppIcon from '@/components/atoms/app-icon/AppIcon.vue'
import { Button } from '@/components/atoms/button'
import ConfirmSheet from '@/components/molecules/confirm-sheet/ConfirmSheet.vue'
import PageHeader from '@/components/molecules/page-header/PageHeader.vue'
import { Segment, SegmentOption } from '@/components/molecules/segment'
import { Sheet, SheetTitle } from '@/components/molecules/sheet'
import FavoriteItemForm from '@/components/organisms/favorite-item-form/FavoriteItemForm.vue'
import { usePolling } from '@/composables/usePolling'
import { useTripErrorHandler } from '@/composables/useTripErrorHandler'
import { useToastStore } from '@/stores/useToastStore'
import { formatG, gInput, gramsFromInput, LOCATION_LABELS } from '@/utils/format'
import { emptyItemForm, isValidItemForm, type ItemFormValue } from '@/utils/itemForm'
import { withObjectParticle } from '@/utils/josa'

type Favorite = components['schemas']['FavoriteItemResponse']
type Exclusion = components['schemas']['RecommendationExclusionResponse']
const route = useRoute()
const toast = useToastStore()
const handleError = useTripErrorHandler()
const tab = ref<'saved' | 'excluded'>('saved')
const items = ref<Favorite[]>()
const exclusions = ref<Exclusion[]>()
/** 지금 탭의 목록. 아직 받지 못했으면 undefined. */
const shown = computed(() => (tab.value === 'saved' ? items.value : exclusions.value))
const failed = ref(false)
const editing = ref(false)
const removing = ref<Favorite>()
const original = ref<Favorite>()
/** 여행이 없어 알맞은 위치를 모른다. 미정으로 두면 여행에 넣을 때 서버가 짐에 맞게 정한다(#804). */
const newForm = () => ({ ...emptyItemForm(), location: null })
const form = ref<ItemFormValue>(newForm())
const sending = ref(false)
const title = useTemplateRef<InstanceType<typeof SheetTitle>>('title')
const main = useTemplateRef<HTMLElement>('main')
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
  if (editing.value || removing.value || sending.value) return
  const request = ++revision
  try {
    if (tab.value === 'saved') {
      const result = await call(api.GET('/me/favorite-items'))
      if (request !== revision) return
      items.value = result.items
    } else {
      const result = await call(api.GET('/me/recommendation-exclusions'))
      if (request !== revision) return
      exclusions.value = result.items
    }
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
watch(tab, () => {
  failed.value = false
  void load()
})

function description(item: Favorite) {
  const location = item.location && LOCATION_LABELS[item.location]
  const weight =
    item.weightG !== null && (item.weightEstimated ? '예상 ' : '') + formatG(item.weightG)
  return [item.quantity + '개', weight, location].filter(Boolean).join(' · ')
}
function fill(item?: Favorite) {
  original.value = item
  const { name, quantity, location } = item ?? newForm()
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
  removing.value = undefined
  restoreFocus()
}
/** 연 버튼으로 포커스를 돌려준다. 그 버튼이 목록과 함께 사라졌으면 본문으로 보낸다. */
function restoreFocus() {
  void nextTick(() => (opener?.isConnected ? opener : main.value)?.focus())
}
function askRemove(event: MouseEvent, item: Favorite) {
  revision++
  opener = event.currentTarget as HTMLElement
  removing.value = item
}
function replace(item: Favorite) {
  const rows = items.value ?? []
  const index = rows.findIndex((row) => row.id === item.id)
  if (index < 0) items.value = [item, ...rows]
  else rows[index] = item
  failed.value = false
}
const grams = computed(() => gramsFromInput(form.value.weightText))
const valid = computed(() => isValidItemForm(form.value))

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
      tab.value = 'saved'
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
        items.value = items.value?.filter((item) => item.id !== before.id)
        close()
      }
    }
    handleError(error)
  } finally {
    sending.value = false
  }
}

/** 지우는 요청을 보내고 목록에서 뺀다. 다른 기기에서 먼저 지운 것(404)도 서버 문구를 띄우고 뺀다. */
async function drop(request: Promise<unknown>, message: string, forget: () => void) {
  sending.value = true
  const current = ++revision
  try {
    await request
    if (current !== revision) return
    toast.show(message)
  } catch (error) {
    if (current !== revision) return
    handleError(error)
    if (!(error instanceof ApiError) || error.code !== 'ITEM_NOT_FOUND') {
      if (!removing.value) restoreFocus()
      return
    }
  } finally {
    sending.value = false
  }
  forget()
  close()
}
function remove() {
  if (!removing.value || sending.value) return
  const { id } = removing.value
  const request = call(api.DELETE('/me/favorite-items/{id}', { params: { path: { id } } }))
  void drop(request, '삭제했어요.', () => {
    items.value = items.value?.filter((item) => item.id !== id)
  })
}
function release(event: MouseEvent, { id }: Exclusion) {
  if (sending.value) return
  opener = event.currentTarget as HTMLElement
  const request = call(
    api.DELETE('/me/recommendation-exclusions/{id}', { params: { path: { id } } }),
  )
  void drop(request, '추천 제외를 해제했어요.', () => {
    exclusions.value = exclusions.value?.filter((item) => item.id !== id)
  })
}
</script>

<template>
  <div :inert="editing || !!removing">
    <div class="sticky top-0 z-10">
      <PageHeader
        title="자주 챙기는 짐"
        close
        :back="{ name: 'my-info', params: { tripId: String(route.params.tripId) } }"
      />
      <button
        v-if="tab === 'excluded' || !items?.length"
        aria-label="짐 추가"
        :disabled="!shown || sending"
        class="absolute top-1.5 right-2 z-10 flex size-11 items-center justify-center text-brand"
        @click="open($event)"
      >
        <AppIcon :src="plus" class="size-6" />
      </button>
    </div>
    <main ref="main" tabindex="-1" class="px-5 pt-4 pb-safe-6 outline-none">
      <Segment v-model="tab" legend="볼 목록" hide-legend :disabled="sending">
        <SegmentOption value="saved">저장한 짐</SegmentOption>
        <SegmentOption value="excluded">추천 제외</SegmentOption>
      </Segment>
      <RouterLink
        v-if="tab === 'saved' && items?.length"
        :to="{ name: 'favorite-copy', params: { tripId: String(route.params.tripId) } }"
        class="mt-4 flex min-h-12 items-center justify-center rounded-md border border-brand font-bold text-brand"
      >
        이번 여행에 추가
      </RouterLink>
      <Button v-if="failed" variant="secondary" class="mt-6 w-full" @click="load"
        >다시 불러오기</Button
      >
      <p
        v-else-if="!shown?.length"
        role="status"
        class="py-12 text-center text-16 font-bold text-ink"
      >
        {{
          !shown
            ? '불러오는 중이에요.'
            : tab === 'saved'
              ? '저장한 짐이 없어요'
              : '제외한 짐이 없어요'
        }}
      </p>
      <div v-if="shown?.length" class="mt-4 flex min-h-11 items-center justify-between">
        <h2 class="text-16 font-bold text-ink">
          {{ tab === 'saved' ? '저장한 짐' : '제외한 짐' }}
        </h2>
        <button
          v-if="tab === 'saved'"
          aria-label="짐 추가"
          class="-mr-2.5 flex size-11 items-center justify-center text-brand"
          @click="open($event)"
        >
          <AppIcon :src="plus" class="size-6" />
        </button>
      </div>
      <ul v-if="tab === 'saved'">
        <li
          v-for="item in items"
          :key="item.id"
          class="flex items-center border-b border-line py-3"
        >
          <div class="min-w-0 flex-1">
            <p class="text-16 font-bold wrap-break-word text-ink">{{ item.name }}</p>
            <p class="mt-1 text-14 text-muted">{{ description(item) }}</p>
          </div>
          <button
            :aria-label="item.name + ' 수정'"
            class="flex size-11 shrink-0 items-center justify-center text-brand"
            @click="open($event, item)"
          >
            <AppIcon :src="edit" class="size-5" />
          </button>
          <button
            :aria-label="item.name + ' 삭제'"
            class="-mr-3 flex size-11 shrink-0 items-center justify-center text-ink-2"
            @click="askRemove($event, item)"
          >
            <AppIcon :src="trash" class="size-5" />
          </button>
        </li>
      </ul>
      <ul v-else>
        <li
          v-for="item in exclusions"
          :key="item.id"
          class="flex items-center border-b border-line"
        >
          <p class="min-w-0 flex-1 py-3 text-16 font-bold wrap-break-word text-ink">
            {{ item.name }}
          </p>
          <button
            :aria-label="item.name + ' 추천 제외 해제'"
            :disabled="sending"
            class="-mr-3 flex size-11 shrink-0 items-center justify-center text-brand"
            @click="release($event, item)"
          >
            <AppIcon :src="trash" class="size-5" />
          </button>
        </li>
      </ul>
    </main>
  </div>
  <ConfirmSheet
    v-if="removing"
    :title="`${withObjectParticle(removing.name)} 삭제할까요?`"
    :body="['기존 여행의 짐은 유지되고 자동 추천은 중지돼요.']"
    confirm-label="삭제하기"
    danger
    :busy="sending"
    @confirm="remove"
    @cancel="close"
  />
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
      <FavoriteItemForm
        v-model="form"
        :weight-estimated="original?.weightEstimated && original.weightG === grams"
      />
    </fieldset>
    <div class="flex gap-2">
      <Button variant="secondary" class="flex-1" :disabled="sending" @click="close">취소</Button>
      <Button type="submit" class="flex-1" :disabled="!valid || sending">저장하기</Button>
    </div>
  </Sheet>
</template>
