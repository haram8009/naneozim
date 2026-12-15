<script setup lang="ts">
import { computed } from 'vue'
import { RouterLink } from 'vue-router'
import type { components } from '@/api/schema'
import type { ItemIssue } from '@/utils/carriage'
import { formatItemWeight, LOCATION_LABELS } from '@/utils/format'
import ItemCheckBox from '@/components/organisms/item-check-box/ItemCheckBox.vue'

type Item = components['schemas']['ItemResponse']

const CATEGORY_LABELS = { SHARED: '공용', REQUIRED: '필수', PERSONAL: null } as const
/** 바로 고치는 버튼 글자. 옮길 곳은 기내나 몸에 지님뿐이다(log 12/13). */
const FIX_LABELS = { CABIN: '기내로', CHECKED: '위탁으로', ON_BODY: '몸에 지님으로' } as const

/**
 * 내 짐 목록의 한 줄. 상자 · 이름 · 보조 글씨. 상자를 누르면 check로 바꿀 값을 알린다(S8).
 * 보조 글씨는 종류별 보기에서 '위치 · 무게', 가방별 보기(`by="bag"`)에서 '분류 · 무게'(개인 짐은 무게만,
 * Figma 1127:5098)이고, 반입 문제(`issue`)가 있으면 그 자리에 문제를 보인다(log 12/13).
 * 금지 문제에 옮길 곳(`issue.fixTo`)이 있으면 문구 옆 '기내로' 버튼이 `move`를 보낸다(Figma 1127:4922).
 * 줄을 누르면 짐 수정이 열린다(log 12/03 '내 짐 짧게 누르기'). 공용 짐은 공용 짐 수정이 열리고
 * 내 짐으로 돌아온다(log 12/10 '내 짐의 공용 짐 줄'). 버튼을 링크 밖에 두려고 링크는 이름에만 걸고
 * 글자 칸 전체로 누르는 영역을 넓힌다.
 * 꾹 눌러 든 줄(`lifted`)은 제자리에서 기울고 그림자가 진다(Figma 1127:5648 · 1127:5845, log 12/07 '종류별 끄는 중 화면').
 * 꾹 누를 때 글자 선택과 길게 누르기 메뉴가 먼저 뜨지 않게 막는다.
 */
const props = withDefaults(
  defineProps<{
    item: Item
    tripId: number
    issue?: ItemIssue | null
    by?: 'category' | 'bag'
    /** 옮기는 요청 중이면 버튼을 잠근다 */
    moving?: boolean
    /** 꾹 눌러 든 줄 */
    lifted?: boolean
  }>(),
  { issue: null, by: 'category', moving: false, lifted: false },
)
const emit = defineEmits<{
  check: [checked: boolean]
  move: [location: NonNullable<Item['location']>]
}>()

function move() {
  const location = props.issue?.fixTo
  if (location) emit('move', location)
}

const to = computed(() => {
  const params = { tripId: props.tripId, itemId: props.item.id }
  return props.item.category === 'SHARED'
    ? { name: 'shared-item-edit', params, query: { from: 'my-items' } }
    : { name: 'my-item-edit', params }
})

const sub = computed(() => {
  // 위치가 null이면 위험 품목의 위치를 아직 고르지 않은 것. 막혔으면 issue로 고르라고 보인다.
  const { location, category } = props.item
  const first =
    props.by === 'bag' ? CATEGORY_LABELS[category] : location && LOCATION_LABELS[location]
  return [first, formatItemWeight(props.item)].filter(Boolean).join(' · ')
})
</script>

<template>
  <li
    :id="`my-item-${item.id}`"
    :data-lifted="lifted || undefined"
    class="flex min-h-16 touch-callout-none items-center gap-3 py-2 select-none"
    :class="lifted && 'relative z-10 rotate-2 rounded-md bg-paper shadow-lifted'"
  >
    <ItemCheckBox :checked="item.checked" :label="item.name" @change="emit('check', $event)" />
    <div class="relative flex min-h-11 min-w-0 flex-1 flex-col justify-center">
      <RouterLink
        :to="to"
        class="text-16 font-bold wrap-break-word after:absolute after:inset-0"
        :class="item.checked ? 'text-muted' : 'text-ink'"
      >
        {{ item.name }}
      </RouterLink>
      <span
        v-if="issue"
        class="flex items-center gap-1.5 text-14"
        :class="issue.tone === 'danger' ? 'text-danger' : 'text-warn'"
      >
        {{ issue.text }}
        <button
          v-if="issue.fixTo"
          type="button"
          class="relative -my-3 flex min-h-11 items-center disabled:opacity-50"
          :aria-label="`${item.name} ${FIX_LABELS[issue.fixTo]} 옮기기`"
          :disabled="moving"
          @click="move"
        >
          <span class="rounded-pill bg-surface px-2 py-0.5 text-12 font-bold text-ink-2">
            {{ FIX_LABELS[issue.fixTo] }}
          </span>
        </button>
      </span>
      <span v-else-if="sub" class="text-14 text-muted">{{ sub }}</span>
    </div>
  </li>
</template>
