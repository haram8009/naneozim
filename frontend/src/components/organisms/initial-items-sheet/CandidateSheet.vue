<script setup lang="ts">
import { computed, ref, watch, useTemplateRef, nextTick, onScopeDispose } from 'vue'
import { api, call } from '@/api/client'
import { useTripErrorHandler } from '@/composables/useTripErrorHandler'
import { useToastStore } from '@/stores/useToastStore'
import ItemConditionSheet from '@/components/organisms/item-condition-sheet/ItemConditionSheet.vue'
import type { components } from '@/api/schema'
import type { Picker } from '@/composables/useInitialItems'
import { Button } from '@/components/atoms/button'
import Checkbox from '@/components/atoms/checkbox/Checkbox.vue'
import { Sheet, SheetFooter, SheetTitle } from '@/components/molecules/sheet'
import { Stepper } from '@/components/molecules/stepper'
import { LOCATION_LABELS } from '@/utils/format'

type S = components['schemas']
type Row = S['InitialCandidate'] & { manual?: boolean; conditions?: S['ItemConditions'] | null }
const props = defineProps<{ picker: Picker; destination: string; busy?: boolean }>()
const emit = defineEmits<{
  choose: [ids: number[], manual: number[], favorites: S['FavoriteCopyRow'][]]
  close: []
}>()
const rows = ref<Row[]>([])
const all = ref(false)
const editing = ref<Row>()
const checking = ref(false)
const conditionSheet = ref<{ row: Row; fields: S['ConditionField'][]; opener: HTMLElement }>()
const handleError = useTripErrorHandler()
const toast = useToastStore()
let request = 0
onScopeDispose(() => request++)

async function checkConditions(row: Row, event: Event) {
  if (checking.value || props.busy) return
  const opener = event.currentTarget as HTMLElement
  const current = ++request
  checking.value = true
  const { quantity, location, name, conditions, catalogItemId } = row
  const input = {
    clientRowId: String(row.favoriteId),
    name,
    quantity,
    conditions: conditions ?? undefined,
    catalogItemId: catalogItemId ?? undefined,
    location: location ?? undefined,
  }
  try {
    const result = await call(
      api.POST('/trips/{tripId}/item-validations', {
        params: { path: { tripId: props.picker.tripId } },
        body: { rows: [input] },
      }),
    )
    if (request !== current) return
    const fields = result.rows[0]?.conditionFields
    if (fields?.length) conditionSheet.value = { row, fields, opener }
    else toast.show('입력할 추가 조건이 없어요.')
  } catch (error) {
    if (request === current) handleError(error)
  } finally {
    if (request === current) {
      checking.value = false
      if (!conditionSheet.value) void nextTick(() => opener.focus())
    }
  }
}
function closeConditions(conditions?: S['ItemConditions'], quantity?: number) {
  const sheet = conditionSheet.value
  if (!sheet) return
  if (conditions) sheet.row.conditions = conditions
  if (quantity) sheet.row.quantity = quantity
  conditionSheet.value = undefined
  void nextTick(() => sheet.opener.focus())
}
const title = useTemplateRef<InstanceType<typeof SheetTitle>>('title')
watch(
  () => props.picker,
  async (picker) => {
    request++
    checking.value = false
    conditionSheet.value = undefined
    rows.value = picker.candidates.map((c, index) => ({
      ...c,
      selected: c.selected && !c.alreadyAdded && (c.source !== 'FAVORITE' || index < 6),
    }))
    all.value = !!picker.notices
    editing.value = undefined
    await nextTick()
    title.value?.$el.focus()
  },
  { immediate: true },
)
const sections = computed(() => {
  const group = (source: Row['source'], label: string) => {
    const list = rows.value.filter((r) => r.source === source)
    const shown = source === 'FAVORITE' && !all.value ? list.slice(0, 6) : list
    return {
      source,
      label,
      shown,
      list,
      count: list.filter((r) => r.selected).length,
      total: list.length,
      clear: list.some((r) => r.selected),
    }
  }
  return [
    group('FAVORITE', '자주 챙기는 짐'),
    group('SUGGESTED', props.destination + ' 추천 짐'),
    group('DEFAULT', '기본 짐'),
  ].filter((g) => g.total)
})
function toggle(row: Row, checked: boolean) {
  row.selected = checked
  row.manual = checked
  if (!checked && editing.value === row) editing.value = undefined
}
const chosen = computed(() => rows.value.filter((r) => r.selected))
const favorites = computed(() =>
  chosen.value.flatMap(({ favoriteId, quantity, location, conditions }) =>
    favoriteId === null
      ? []
      : [{ favoriteId, clientRowId: String(favoriteId), quantity, location, conditions }],
  ),
)
function submit() {
  const items = chosen.value.filter((r) => r.source !== 'FAVORITE')
  emit(
    'choose',
    items.map((r) => r.catalogItemId!),
    items.filter((r) => r.source === 'DEFAULT' && r.manual).map((r) => r.catalogItemId!),
    favorites.value,
  )
}
</script>

<template>
  <Sheet peek :inert="!!conditionSheet" @close="emit('close')">
    <SheetTitle ref="title" tabindex="-1" class="pb-3 outline-none">{{
      picker.notices ? '추가 결과' : '내 짐은 무엇을 챙길까요?'
    }}</SheetTitle>
    <div class="min-h-0 overflow-y-auto" :inert="busy || checking || picker.locked">
      <RouterLink
        v-for="warning in picker.warnings"
        :key="warning.text"
        class="flex min-h-11 items-center text-14 font-bold text-brand underline"
        :to="
          warning.itemId
            ? { name: 'my-item-edit', params: { tripId: picker.tripId, itemId: warning.itemId } }
            : { name: 'my-items', params: { tripId: picker.tripId } }
        "
        >{{ warning.text }}</RouterLink
      >
      <p v-for="note in picker.notices" :key="note" class="py-2 text-14 text-ink-2">{{ note }}</p>
      <details
        v-for="g in sections"
        :key="g.source"
        :open="g.source === 'FAVORITE' || sections[0]?.source === g.source"
        class="border-b border-line py-1"
      >
        <summary class="min-h-12 cursor-pointer py-3 font-bold text-ink">
          {{ g.label }} · {{ g.count }}/{{ g.total }} 선택
        </summary>
        <div class="flex flex-wrap items-center gap-3 text-14 font-bold text-brand">
          <button
            class="min-h-11"
            :aria-label="g.label + (g.clear ? ' 전체 해제' : ' 전체 선택')"
            @click="g.list.forEach((r) => toggle(r, !g.clear && !r.alreadyAdded))"
          >
            {{ g.clear ? '전체 해제' : '전체 선택' }}
          </button>
          <template v-if="g.source === 'FAVORITE' && !picker.notices">
            <button class="min-h-11 min-w-11" @click="all = !all">
              {{ all ? '접기' : '전체보기' }}
            </button>
            <RouterLink
              v-if="all"
              class="flex min-h-11 items-center"
              :to="{ name: 'favorite-items', params: { tripId: picker.tripId } }"
              >목록 관리</RouterLink
            >
          </template>
        </div>
        <ul>
          <li v-for="r in g.shown" :key="r.favoriteId ?? r.catalogItemId!" class="py-1">
            <div class="flex min-h-12 items-center gap-2">
              <Checkbox :label="r.name" :checked="r.selected" @change="toggle(r, $event)" />
              <div class="min-w-0 flex-1 break-all text-ink">
                {{ r.name }} · {{ r.quantity }}개
                <span v-if="r.location" class="text-14 text-muted">{{
                  LOCATION_LABELS[r.location]
                }}</span>
                <p v-if="r.alreadyAdded" class="text-14 text-muted">
                  이미 등록됨 · 선택하면 따로 추가돼요
                </p>
                <p v-if="r.carriageCaution" class="text-14 text-warn-ink">반입 주의</p>
              </div>
              <button
                v-if="r.favoriteId && r.selected"
                class="size-11 text-14 font-bold text-brand"
                :aria-label="r.name + (editing === r ? ' 완료' : ' 수정')"
                @click="editing = editing === r ? undefined : r"
              >
                {{ editing === r ? '완료' : '수정' }}
              </button>
            </div>
            <div v-if="editing === r" class="space-y-2 py-2 pl-8">
              <Stepper v-model="r.quantity" inline label="이번 여행 수량" />
              <label class="flex items-center justify-between text-14 font-bold text-ink-2"
                >보관 위치
                <select
                  v-model="r.location"
                  class="h-11 w-33 rounded-md bg-paper px-3 border-control"
                >
                  <option :value="null">미정</option>
                  <option v-for="(label, value) in LOCATION_LABELS" :key="value" :value="value">
                    {{ label }}
                  </option>
                </select></label
              >
              <button
                class="min-h-11 text-14 font-bold text-brand"
                @click="checkConditions(r, $event)"
              >
                {{ r.conditions ? '추가 조건 수정' : '추가 조건 확인' }}
              </button>
            </div>
          </li>
        </ul>
      </details>
    </div>
    <p v-if="favorites.length > 50" role="alert">자주 챙기는 짐은 50개까지 선택할 수 있어요.</p>
    <p v-if="!rows.length && !picker.notices" class="py-3 text-ink-2">
      지금 고를 수 있는 짐이 없어요.
    </p>
    <p v-else-if="!picker.notices" class="pt-2 text-14 text-ink-2">
      총 {{ chosen.length }}종을 담아요.
    </p>
    <SheetFooter class="gap-2 pt-3">
      <Button
        v-if="picker.notices || !rows.length"
        class="flex-1"
        :disabled="busy"
        @click="emit('close')"
        >닫기</Button
      >
      <Button v-if="picker.refresh" class="flex-1" :disabled="busy" @click="picker.refresh()"
        >다시 불러오기</Button
      >
      <Button
        v-else-if="rows.length"
        class="flex-1"
        :disabled="busy || checking || favorites.length > 50 || !chosen.length"
        @click="submit"
        >{{
          picker.locked ? '다시 시도' : picker.notices ? '선택한 짐 추가' : '선택한 짐으로 설정'
        }}</Button
      >
    </SheetFooter>
  </Sheet>
  <ItemConditionSheet
    v-if="conditionSheet"
    :fields="conditionSheet.fields"
    :quantity="conditionSheet.row.quantity"
    :initial="conditionSheet.row.conditions"
    @confirm="closeConditions"
    @cancel="closeConditions()"
  />
</template>
