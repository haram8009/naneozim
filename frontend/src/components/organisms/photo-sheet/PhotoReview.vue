<script setup lang="ts">
import { computed, onMounted, ref, useTemplateRef, watch } from 'vue'
import type { components } from '@/api/schema'
import edit from '@/assets/icons/edit.svg'
import trash from '@/assets/icons/trash.svg'
import plus from '@/assets/icons/plus.svg'
import more from '@/assets/icons/more-vertical.svg'
import arrow from '@/assets/icons/chevron-right.svg'
import AppIcon from '@/components/atoms/app-icon/AppIcon.vue'
import { Button } from '@/components/atoms/button'
import PageHeader from '@/components/molecules/page-header/PageHeader.vue'
import { Sheet, SheetHandle, SheetTitle } from '@/components/molecules/sheet'
import { Stepper } from '@/components/molecules/stepper'
import { LOCATION_LABELS } from '@/utils/format'
import { draft, match, targetKey, type reviewRows } from './photo'

type Entry = ReturnType<typeof reviewRows>[number]
type Item = components['schemas']['ItemResponse']
const props = defineProps<{
  results: Entry[]
  items: Item[]
  disabled: boolean
  /** 새 짐의 위치를 묻는 중. 고친 내용이 빠지지 않게 검토와 사진 선택을 잠근다. */
  locked?: boolean
  total: number
  checks: number
  creates: number
}>()
const emit = defineEmits<{
  close: []
  apply: []
  change: [row: Entry['row']]
  remove: [key: symbol]
  camera: []
  gallery: []
}>()
const sections = {
  '체크 예정': '체크할 짐',
  '확인 필요': '확인이 필요한 짐',
  신규: '새로 등록할 짐',
  '이미 체크': '이미 챙긴 짐',
  건너뜀: '건너뜀',
}
const groups = computed(() =>
  Object.entries(sections)
    .map(([status, label]) => ({
      status,
      label,
      entries: props.results.filter((e) => e.status === status),
    }))
    .filter((g) => g.entries.length),
)
const excluded = computed(
  () => props.results.filter((e) => e.status === '확인 필요' || e.status === '건너뜀').length,
)
const location = (item: Item) => (item.location ? LOCATION_LABELS[item.location] : '위치 미정')
function detail({ status, selected, mismatch }: Entry) {
  if (status === '확인 필요')
    return mismatch ? mismatch.name + ' · 등록 ' + mismatch.quantity + '개' : '수량과 품목 확인'
  if (status === '신규') return '위치 미정'
  if (status === '체크 예정') return selected.map(location).join(' · ')
}
const menu = useTemplateRef('menu')
function choose(source: 'camera' | 'gallery') {
  if (menu.value) menu.value.open = false
  if (source === 'camera') emit('camera')
  else emit('gallery')
}
const page = useTemplateRef('page')
const title = useTemplateRef<InstanceType<typeof SheetTitle>>('title')
const editing = ref<(Entry['row'] & { quantity: number }) | null>(null)
const adding = ref(false)
const excess = ref<Item>()
const candidates = computed(() =>
  editing.value ? match(editing.value, props.items).candidates : [],
)
// 자동 매칭은 화면에만 표시한다. 직접 고른 경우에만 중복 등록을 허용한다.
const changedSelection = ref(false)
const selected = computed(() => {
  const row = editing.value
  if (!row) return []
  if (changedSelection.value || row.targets.length) return row.targets
  const entry = props.results.find((e) => e.row.key === row.key)
  if (!entry || entry.row.name !== row.name || entry.row.quantity !== row.quantity) return []
  return entry.status === '신규' ? ['new'] : entry.selected.map(targetKey)
})
const alternatives = computed(() => props.items.filter((i) => !candidates.value.includes(i)))
let opener: HTMLElement | null
onMounted(() => page.value?.focus())
// 누른 버튼이 잠겨 포커스를 잃지 않게 화면으로 옮긴다.
watch(
  () => props.locked,
  () => page.value?.focus(),
  { flush: 'post' },
)
watch(
  editing,
  (value) => {
    if (value) title.value?.$el.focus()
    else if (opener?.isConnected) opener.focus()
    else page.value?.focus()
  },
  { flush: 'post' },
)
function open(entry?: Entry) {
  opener = document.activeElement as HTMLElement | null
  changedSelection.value = false
  adding.value = !entry
  const row = entry?.row ?? draft({ name: '', quantity: 1, uncertain: false, candidates: [] })
  editing.value = {
    ...row,
    quantity: row.quantity ?? 1,
    targets: row.targets.filter((t) => t !== 'skip'),
  }
  excess.value =
    entry?.mismatch &&
    row.quantity &&
    row.quantity > entry.mismatch.quantity &&
    ['확인 필요', '건너뜀'].includes(entry.status)
      ? entry.mismatch
      : undefined
}
function rematch() {
  changedSelection.value = false
  editing.value!.targets = []
}
function toggle(value: string) {
  const row = editing.value!
  if (value === 'new') row.targets = ['new']
  else {
    const current = selected.value.filter((t) => t !== 'new')
    row.targets = current.includes(value) ? current.filter((t) => t !== value) : [...current, value]
  }
  changedSelection.value = true
}
function save(choice?: string) {
  const row = editing.value!
  if (choice) row.targets = [choice]
  row.name = row.name.trim()
  if (adding.value) row.original = { ...row.original, name: row.name, quantity: row.quantity }
  emit('change', row)
  editing.value = null
}
</script>
<template>
  <div
    ref="page"
    role="dialog"
    aria-modal="true"
    aria-label="사진 속 짐 확인"
    :inert="!!editing"
    tabindex="-1"
    class="fixed inset-0 z-10 mx-auto flex max-w-app flex-col bg-paper outline-none"
    @keydown.esc="emit('close')"
  >
    <PageHeader title="사진 속 짐 확인" close @back="emit('close')" />
    <details ref="menu" :inert="locked" class="absolute top-1.5 right-2 z-10">
      <summary
        aria-label="사진 다시 선택"
        class="ml-auto flex size-11 cursor-pointer items-center justify-center"
      >
        <AppIcon :src="more" class="size-5" />
      </summary>
      <div class="flex flex-col rounded-md border border-line bg-paper px-3 text-14">
        <button class="min-h-11" @click="choose('camera')">다시 촬영</button>
        <button class="min-h-11" @click="choose('gallery')">갤러리에서 선택</button>
      </div>
    </details>
    <div :inert="locked" class="min-h-0 flex-1 overflow-y-auto overscroll-contain px-5 pt-4">
      <slot />
      <h2 class="mb-7 text-20 font-bold" role="status">총 {{ results.length }}종을 찾았어요</h2>
      <section v-for="group in groups" :key="group.status" class="mb-4">
        <h3 class="mb-2 text-16 font-bold">{{ group.label }}</h3>
        <div
          v-for="entry in group.entries"
          :key="entry.row.key"
          class="flex min-h-16 items-center gap-1 border-b border-line py-1.5"
        >
          <div class="min-w-0 flex-1">
            <strong class="break-all">{{ entry.row.name }}</strong>
            <span v-if="entry.row.quantity !== null" class="ml-2 inline-block text-14 text-ink-2"
              >{{ entry.row.quantity }}개</span
            >
            <p v-if="detail(entry)" class="mt-0.5 text-14 text-muted">{{ detail(entry) }}</p>
          </div>
          <button
            v-if="entry.status === '확인 필요' || entry.status === '건너뜀'"
            class="flex min-h-11 items-center gap-1 text-14 font-bold text-brand"
            @click="open(entry)"
          >
            정보 입력<AppIcon :src="arrow" class="size-4" />
          </button>
          <button
            v-else
            :aria-label="entry.row.name + ' 수정'"
            class="flex size-11 items-center justify-center text-brand"
            @click="open(entry)"
          >
            <AppIcon :src="edit" class="size-5" />
          </button>
          <button
            :aria-label="entry.row.name + ' 삭제'"
            class="flex size-11 items-center justify-center text-muted"
            @click="emit('remove', entry.row.key)"
          >
            <AppIcon :src="trash" class="size-5" />
          </button>
        </div>
      </section>
      <button
        class="flex min-h-11 w-full items-center justify-center gap-1 font-bold text-brand"
        @click="open()"
      >
        <AppIcon :src="plus" class="size-5" />빠진 물품 추가
      </button>
    </div>
    <footer class="flex shrink-0 flex-col gap-7 px-5 pt-4 pb-safe-9 text-center">
      <p class="text-14 text-muted" role="status">
        <template v-if="locked">보관 위치를 확인하고 있어요.</template>
        <template v-else-if="total > 100">한 번에 100건까지 적용할 수 있어요.</template>
        <template v-else-if="excluded">확인하지 않은 {{ excluded }}종은 제외돼요</template>
        <template v-else>{{ checks }}종 체크 · {{ creates }}종 새로 등록</template>
      </p>
      <Button
        :disabled="disabled || locked || !total || total > 100 || checks + creates === 0"
        @click="emit('apply')"
        >{{ checks + creates }}종{{ excluded ? '만' : '' }} 반영하기</Button
      >
    </footer>
  </div>
  <Sheet v-if="editing" @close="editing = null" class="pb-safe-9">
    <SheetHandle />
    <template v-if="excess">
      <SheetTitle ref="title" tabindex="-1">{{ excess.name }}를 모두 챙겼나요?</SheetTitle>
      <p class="mt-3 text-ink-2">
        사진은 {{ editing.quantity }}개, 등록한 수량은 {{ excess.quantity }}개예요.
      </p>
      <button
        class="mt-2 min-h-11 self-start text-14 font-bold text-brand"
        @click="excess = undefined"
      >
        인식한 짐 수정
      </button>
      <div class="mt-3 flex gap-2.5">
        <Button variant="secondary" class="flex-2" @click="save('skip')">건너뛰기</Button>
        <Button class="flex-3" @click="save(targetKey(excess))"
          >{{ excess.quantity }}개 모두 체크</Button
        >
      </div>
    </template>
    <template v-else>
      <SheetTitle ref="title" tabindex="-1">{{
        adding ? '빠진 물품 추가' : '인식한 짐 수정'
      }}</SheetTitle>
      <div class="-mx-5 mt-5 flex min-h-0 flex-col gap-5 overflow-y-auto overscroll-contain px-5">
        <label class="text-14 font-bold text-ink-2"
          >무엇을 챙기나요?
          <input
            v-model="editing.name"
            aria-label="인식 이름"
            class="mt-2 h-13 w-full rounded-md px-4 text-16 font-normal text-ink border-control"
            maxlength="20"
            placeholder="짐 이름"
            @input="rematch"
          />
        </label>
        <Stepper
          v-model="editing.quantity"
          @update:model-value="rematch"
          inline
          :label="adding ? '인식 수량' : '사진에서 확인한 수량'"
        />
        <fieldset v-if="!adding || candidates.length" class="min-w-0 break-words">
          <legend class="text-14 font-bold text-ink-2">어떤 짐으로 등록할까요?</legend>
          <label
            v-for="item in candidates"
            :key="targetKey(item)"
            class="flex min-h-16 items-center gap-3 border-b border-line"
          >
            <input
              type="checkbox"
              class="size-5 accent-brand"
              :checked="selected.includes(targetKey(item))"
              @change="toggle(targetKey(item))"
            />
            <span
              ><strong>{{ item.name }}</strong
              ><span class="block text-14 text-muted"
                >{{ location(item) }} · 등록 {{ item.quantity }}개</span
              ></span
            >
          </label>
          <label class="flex min-h-16 items-center gap-3 font-bold">
            <input
              type="radio"
              class="size-5 accent-brand"
              aria-label="새로운 짐으로 등록"
              :checked="selected.includes('new')"
              @change="toggle('new')"
            />새로운 짐으로 등록
          </label>
          <details v-if="alternatives.length">
            <summary class="min-h-11 cursor-pointer py-3 text-14 text-muted">
              다른 짐에서 찾기
            </summary>
            <label
              v-for="item in alternatives"
              :key="targetKey(item)"
              class="flex min-h-11 items-center gap-3 text-14"
            >
              <input
                type="checkbox"
                class="size-5 shrink-0 accent-brand"
                :checked="selected.includes(targetKey(item))"
                @change="toggle(targetKey(item))"
              />
              {{ item.name }} · {{ location(item) }} · 등록 {{ item.quantity }}개
            </label>
          </details>
        </fieldset>
      </div>
      <div class="mt-7 flex gap-2.5">
        <Button variant="secondary" class="flex-2" @click="editing = null">취소</Button>
        <Button
          class="flex-3"
          :disabled="
            !editing.name.trim() ||
            editing.quantity > 2147483647 ||
            (changedSelection && !editing.targets.length)
          "
          @click="save()"
          >{{ adding ? '결과에 추가' : '수정 완료' }}</Button
        >
      </div>
    </template>
  </Sheet>
</template>
