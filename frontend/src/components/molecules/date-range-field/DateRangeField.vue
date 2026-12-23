<script setup lang="ts">
import { computed, onBeforeUnmount, ref, useId, useTemplateRef, watch } from 'vue'
import chevronRight from '@/assets/icons/chevron-right.svg'
import {
  WEEKDAY_LETTERS,
  addMonths,
  dayLabel,
  isHoliday,
  isRedDay,
  monthCells,
  monthOf,
  monthTitle,
  shortDate,
  weekdayName,
} from '@/utils/calendar'
import AppIcon from '@/components/atoms/app-icon/AppIcon.vue'

/**
 * 여행방 만들기의 '언제 가나요?'(Figma Date range field, 1122:5542 · 5601 · 5824 · 5947 · 5778 · 5800).
 * 카드를 누르면 달력이 펼쳐지고, 출발 → 종료를 차례로 누르면 닫힌다. 같은 날을 두 번 누르면 당일치기,
 * 종료를 고르다 출발보다 앞선 날을 누르면 출발을 다시 고른다(log '날짜 선택' v2, 프로토타입 date-picker).
 * 오늘보다 앞선 날은 누를 수 없다. `departed`(이미 출발한 여행의 지금 출발일)만 다시 고를 수 있고, 그대로 두면 종료일은
 * 그 뒤 아무 날이나 된다(#432). `choosing`은 출발만 고른 상태다. 이미 날짜가 있으면 이때 바깥을 눌러도 닫지 않는다. 다 고르기 전에 닫으면 전에 넣은 날짜로 돌아간다.
 */
const props = defineProps<{ today: string; error?: string; departed?: string }>()
const startDate = defineModel<string | null>('startDate', { required: true })
const endDate = defineModel<string | null>('endDate', { required: true })
const choosing = defineModel<boolean>('choosing', { default: false })

const CLOSE_DELAY_MS = 600

const id = useId()
const root = useTemplateRef<HTMLElement>('root')
const toggleButton = useTemplateRef<HTMLButtonElement>('toggleButton')
const open = ref(false)
const step = ref<'start' | 'end'>('start')
const draftStart = ref<string | null>(null)
const draftEnd = ref<string | null>(null)
const month = ref(monthOf(props.today))
const announcement = ref('')
let closeTimer: ReturnType<typeof setTimeout> | undefined

const shownStart = computed(() => (open.value ? draftStart.value : startDate.value))
const shownEnd = computed(() => (open.value ? draftEnd.value : endDate.value))
const choosingEnd = computed(() => open.value && step.value === 'end' && draftEnd.value === null)
const lineFull = computed(
  () => shownStart.value !== null && (choosingEnd.value || shownEnd.value !== null),
)
/** 오류는 닫혀 있을 때만 보인다. 열어서 다시 고르는 동안에는 빨갛게 두지 않는다. */
const invalid = computed(() => !!props.error && !open.value)
/** 출발·종료 칸과 점. 고를 차례인 쪽(active)은 파랗게, 지난 출발일(failed)은 빨갛게. */
const sides = computed(() =>
  (['출발', '종료'] as const).map((label) => {
    const date = label === '출발' ? shownStart.value : shownEnd.value
    const active = open.value && (label === '출발' ? step.value === 'start' : choosingEnd.value)
    const failed = label === '출발' && invalid.value
    const dot = failed
      ? 'border-danger bg-danger'
      : active
        ? 'border-brand bg-paper'
        : date
          ? 'border-brand bg-brand'
          : 'border-line-strong bg-paper'
    return { label, date, active, failed, dot }
  }),
)

const cells = computed(() => monthCells(month.value))
const firstMonth = computed(() => monthOf(props.departed ?? props.today))
const atFirstMonth = computed(() => month.value <= firstMonth.value)

function show() {
  open.value = true
  step.value = 'start'
  draftStart.value = startDate.value
  draftEnd.value = endDate.value
  const startMonth = monthOf(startDate.value ?? props.today)
  month.value = startMonth > firstMonth.value ? startMonth : firstMonth.value
  announcement.value = '출발일을 골라 주세요'
}

/** 다 고르거나 Esc로 닫으면 포커스를 칸으로 돌려준다(프로토타입 date-picker). */
function hide(refocus = false) {
  clearTimeout(closeTimer)
  closeTimer = undefined
  open.value = false
  if (refocus) toggleButton.value?.focus()
}

function pick(date: string) {
  if (closeTimer) return
  if (step.value === 'start' || (draftStart.value !== null && date < draftStart.value)) {
    draftStart.value = date
    draftEnd.value = null
    step.value = 'end'
    announcement.value = '종료일을 골라 주세요'
    return
  }
  draftEnd.value = date
  startDate.value = draftStart.value
  endDate.value = date
  announcement.value = '날짜를 정했어요'
  closeTimer = setTimeout(() => hide(true), CLOSE_DELAY_MS)
}

const picked = (date: string) => date === draftStart.value || date === draftEnd.value
const cellLabel = (date: string) =>
  dayLabel(date) + (date === props.today ? ', 오늘' : isHoliday(date) ? ', 공휴일' : '')

/** 고른 범위의 띠. 출발·종료 칸은 동그라미 안쪽 절반까지(Figma 완료 1122:6069). */
function band(date: string) {
  const s = draftStart.value
  const e = draftEnd.value
  if (!s || !e || s === e || date < s || date > e) return null
  return date === s ? 'left-1/2 right-0' : date === e ? 'left-0 right-1/2' : 'inset-x-0'
}

watch(choosingEnd, (now) => (choosing.value = now), { flush: 'sync' })

/** 오늘부터. 이미 출발한 여행은 지금 출발일과, 그 출발일을 둔 채 고르는 종료일도 된다. */
function selectable(date: string) {
  const { today, departed } = props
  if (date >= today || date === departed) return true
  return (
    choosingEnd.value && departed !== undefined && draftStart.value === departed && date > departed
  )
}

function onOutside(event: PointerEvent) {
  // 닫으면 고르던 출발일을 버린다. 그 누름이 [저장]이면 옛 날짜가 저장되므로 고를 때까지 열어 둔다.
  if (choosingEnd.value && startDate.value !== null) return
  if (root.value && !event.composedPath().includes(root.value)) hide()
}
watch(open, (isOpen) => {
  if (isOpen) document.addEventListener('pointerdown', onOutside)
  else document.removeEventListener('pointerdown', onOutside)
})
onBeforeUnmount(() => {
  clearTimeout(closeTimer)
  document.removeEventListener('pointerdown', onOutside)
})
</script>

<template>
  <div
    ref="root"
    role="group"
    :aria-labelledby="`${id}-label`"
    class="flex flex-col gap-1.5"
    @keydown.esc="hide(true)"
  >
    <span :id="`${id}-label`" class="text-14 font-bold text-ink">언제 가나요?</span>
    <div
      class="grid rounded-md border transition-[grid-template-rows] motion-reduce:transition-none"
      :class="[
        invalid ? 'border-danger' : open ? 'border-brand' : 'border-line-control',
        open
          ? 'grid-rows-[auto_1fr] duration-280 ease-out'
          : 'grid-rows-[auto_0fr] duration-200 ease-in-out',
      ]"
    >
      <button
        type="button"
        :aria-expanded="open"
        :aria-controls="`${id}-calendar`"
        ref="toggleButton"
        :aria-describedby="error ? `${id}-error` : undefined"
        :aria-invalid="invalid"
        class="flex h-24.5 items-center px-1.5 text-left"
        @click="open ? hide() : show()"
      >
        <span
          v-for="s in sides"
          :key="s.label"
          class="flex h-21 w-26 shrink-0 flex-col justify-center px-3"
          :class="s.label === '종료' && 'order-2 items-end'"
        >
          <span class="text-12 font-medium" :class="s.active ? 'text-brand' : 'text-muted'">
            {{ s.label }}
          </span>
          <template v-if="s.date">
            <span class="text-20 font-bold" :class="s.failed ? 'text-danger' : 'text-ink'">
              {{ shortDate(s.date) }}
            </span>
            <span class="text-14 text-muted">{{ weekdayName(s.date) }}</span>
          </template>
          <span
            v-else
            class="pt-1 pb-6 text-16 font-medium"
            :class="s.active ? 'text-brand' : 'text-muted'"
          >
            날짜 선택
          </span>
        </span>

        <span aria-hidden="true" class="relative order-1 flex flex-1 items-center px-2.5">
          <span class="h-0.5 flex-1 border-t-2 border-dashed border-line-strong" />
          <span
            v-if="lineFull"
            :key="String(choosingEnd)"
            class="absolute inset-x-2.5 h-0.5 origin-left bg-brand"
            :class="choosingEnd && 'animate-line-fill motion-reduce:animate-none'"
          />
          <span
            v-for="s in sides"
            :key="s.label"
            class="absolute flex size-6.5 items-center justify-center"
            :class="s.label === '출발' ? '-left-2' : '-right-2'"
          >
            <span
              v-if="s.active"
              class="absolute inset-0 animate-dot-pulse rounded-pill bg-brand opacity-22 motion-reduce:animate-none"
            />
            <span class="relative size-2.5 rounded-pill border-2" :class="s.dot" />
          </span>
        </span>
      </button>

      <div
        :id="`${id}-calendar`"
        :inert="!open || undefined"
        class="min-h-0 overflow-hidden px-0.5"
      >
        <div class="flex h-11 items-center justify-between border-t border-line">
          <button
            type="button"
            aria-label="이전 달"
            :disabled="atFirstMonth"
            class="flex size-11 items-center justify-center text-ink disabled:opacity-30"
            @click="month = addMonths(month, -1)"
          >
            <AppIcon :src="chevronRight" class="size-5 rotate-180" />
          </button>
          <span class="text-16 font-bold text-ink">{{ monthTitle(month) }}</span>
          <button
            type="button"
            aria-label="다음 달"
            class="flex size-11 items-center justify-center text-ink"
            @click="month = addMonths(month, 1)"
          >
            <AppIcon :src="chevronRight" class="size-5" />
          </button>
        </div>
        <div class="grid grid-cols-7" aria-hidden="true">
          <span
            v-for="(letter, index) in WEEKDAY_LETTERS"
            :key="letter"
            class="flex h-7 items-start justify-center text-14"
            :class="index === 0 ? 'text-danger' : 'text-muted'"
          >
            {{ letter }}
          </span>
        </div>
        <div class="grid grid-cols-7 pb-2">
          <template v-for="(date, index) in cells" :key="date ?? `blank-${index}`">
            <span v-if="date === null" />
            <button
              v-else
              type="button"
              :aria-label="cellLabel(date)"
              :aria-pressed="picked(date)"
              :data-red="isRedDay(date) || undefined"
              :disabled="!selectable(date)"
              class="relative flex h-11 items-center justify-center text-16 font-medium disabled:opacity-40"
              :class="
                picked(date)
                  ? 'font-bold text-on-brand'
                  : isRedDay(date)
                    ? 'text-danger'
                    : 'text-ink'
              "
              @click="pick(date)"
            >
              <span
                v-if="band(date)"
                class="absolute inset-y-0.75 bg-brand-soft"
                :class="band(date)"
              />
              <span v-if="picked(date)" class="absolute size-10 rounded-pill bg-brand" />
              <span class="relative">{{ Number(date.slice(8)) }}</span>
              <span
                v-if="date === today"
                class="absolute bottom-1 size-1 rounded-pill"
                :class="picked(date) ? 'bg-on-brand' : 'bg-brand'"
              />
            </button>
          </template>
        </div>
      </div>
    </div>
    <p v-if="error" :id="`${id}-error`" class="text-14 text-danger">{{ error }}</p>
    <p class="sr-only" aria-live="polite">{{ announcement }}</p>
  </div>
</template>
