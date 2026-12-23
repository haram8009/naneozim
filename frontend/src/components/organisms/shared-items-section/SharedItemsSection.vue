<script setup lang="ts">
import { computed, nextTick, ref, useTemplateRef } from 'vue'
import { RouterLink } from 'vue-router'
import type { components } from '@/api/schema'
import chevronRight from '@/assets/icons/chevron-right.svg'
import plus from '@/assets/icons/plus.svg'
import { floorPercent } from '@/utils/format'
import { buttonVariants } from '@/components/atoms/button'
import AppIcon from '@/components/atoms/app-icon/AppIcon.vue'
import MemberAvatar from '@/components/organisms/member-avatar/MemberAvatar.vue'
import ProgressBar from '@/components/atoms/progress-bar/ProgressBar.vue'
import SharedItemRow, {
  type SharedItemAssignee,
} from '@/components/organisms/shared-item-row/SharedItemRow.vue'

type Home = components['schemas']['TripHomeResponse']
type Item = components['schemas']['ItemResponse']

/** 홈의 공용 짐 칸(Figma 여행방 홈 1127:6040, 챙긴 짐 펼침 1127:6334, 공용 짐 없음 1639:9395). */
const props = defineProps<{
  items: Item[]
  progress: Home['sharedProgress']
  members: Home['members']
  myMemberId: number
  tripId: string
}>()
const emit = defineEmits<{ assign: [item: Item]; check: [item: Item, checked: boolean] }>()

const expanded = ref(false)
const section = useTemplateRef('section')
const checkedToggle = useTemplateRef('checkedToggle')

/**
 * 체크하면 줄이 다른 묶음으로 옮겨 가며 상자가 다시 만들어진다. 포커스를 잃었으면 옮겨 간 상자로,
 * 접힌 '챙긴 짐'으로 들어갔으면 그 버튼으로 옮겨 키보드·화면 낭독기 사용자가 자리를 잃지 않게 한다.
 */
function onCheck(item: Item, value: boolean) {
  emit('check', item, value)
  void nextTick(() => {
    if (section.value?.contains(document.activeElement)) return
    const moved = section.value?.querySelector<HTMLElement>(`[data-shared-item="${item.id}"] input`)
    ;(moved ?? checkedToggle.value)?.focus()
  })
}

const unchecked = computed(() => props.items.filter((item) => !item.checked))
const checked = computed(() => props.items.filter((item) => item.checked))
const percent = computed(() => floorPercent(props.progress.checkedCount, props.progress.totalCount))

function member(memberId: number) {
  const index = props.members.findIndex((m) => m.memberId === memberId)
  return index === -1 ? null : { name: props.members[index]!.name, colorIndex: index }
}

function assigneeOf(item: Item): SharedItemAssignee {
  const found = item.assigneeMemberId === null ? null : member(item.assigneeMemberId)
  if (!found) return { kind: 'none' }
  return { kind: item.assigneeMemberId === props.myMemberId ? 'me' : 'other', ...found }
}

/** 챙긴 짐을 가져간 사람들. 한 번씩만. */
const checkedAssignees = computed(() => {
  const ids = [...new Set(checked.value.map((item) => item.assigneeMemberId))]
  return ids.flatMap((id) => (id === null ? [] : (member(id) ?? [])))
})
</script>

<template>
  <section ref="section" aria-labelledby="shared-items-title">
    <div class="flex items-center justify-between gap-3 pb-3">
      <h2 id="shared-items-title" class="text-20 font-bold text-ink">공용 짐</h2>
      <span class="flex items-center gap-1">
        <span v-if="items.length > 0" class="text-14 font-medium text-ink-2">
          {{ progress.checkedCount }}/{{ progress.totalCount }} 챙김
        </span>
        <RouterLink
          :to="{ name: 'shared-item-create', params: { tripId } }"
          aria-label="공용 짐 추가"
          class="flex min-h-11 items-center gap-1 px-2 text-16 font-bold text-ink"
        >
          <AppIcon :src="plus" class="size-5" />
          추가
        </RouterLink>
      </span>
    </div>
    <div v-if="items.length === 0" class="flex flex-col gap-2 break-keep">
      <h3 class="text-16 font-bold text-ink">아직 공용 짐이 없어요</h3>
      <p class="text-16 text-muted">
        멀티탭·구급상자처럼 함께 쓸 짐을 넣으면 누가 가져갈지 정할 수 있어요.
      </p>
      <RouterLink
        :to="{ name: 'shared-item-create', params: { tripId } }"
        :class="[buttonVariants(), 'mt-2 flex items-center justify-center']"
      >
        첫 공용 짐 추가
      </RouterLink>
    </div>
    <ProgressBar v-else :value="percent" label="공용 짐 챙김" />
    <ul v-if="unchecked.length > 0" class="mt-1.5">
      <SharedItemRow
        v-for="item in unchecked"
        :key="item.id"
        :item="item"
        :assignee="assigneeOf(item)"
        :trip-id="tripId"
        @assign="emit('assign', item)"
        @check="onCheck(item, $event)"
      />
    </ul>
    <template v-if="checked.length > 0">
      <button
        ref="checkedToggle"
        type="button"
        class="mt-6.5 flex h-13 w-full items-center gap-2.5 rounded-md border border-line bg-paper px-3.5"
        :aria-expanded="expanded"
        aria-controls="shared-items-checked"
        @click="expanded = !expanded"
      >
        <span class="text-16 font-bold text-ink">챙긴 짐</span>
        <span class="text-16 font-bold text-muted">{{ checked.length }}</span>
        <span class="flex flex-1 justify-end -space-x-1.5">
          <MemberAvatar
            v-for="assignee in checkedAssignees"
            :key="assignee.colorIndex"
            :name="assignee.name"
            :color-index="assignee.colorIndex"
            class="ring-2 ring-paper"
          />
        </span>
        <AppIcon :src="chevronRight" class="size-4.5 rotate-90 text-muted" />
      </button>
      <ul v-show="expanded" id="shared-items-checked" class="mt-1.5">
        <template v-if="expanded">
          <SharedItemRow
            v-for="item in checked"
            :key="item.id"
            :item="item"
            :assignee="assigneeOf(item)"
            :trip-id="tripId"
            @assign="emit('assign', item)"
            @check="onCheck(item, $event)"
          />
        </template>
      </ul>
    </template>
  </section>
</template>
