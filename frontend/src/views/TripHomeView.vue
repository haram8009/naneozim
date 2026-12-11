<script setup lang="ts">
import { computed, nextTick, ref } from 'vue'
import { useRoute } from 'vue-router'
import { ApiError, api, call } from '@/api/client'
import type { components } from '@/api/schema'
import brandMark from '@/assets/brand-mark.svg'
import AssigneeSheet from '@/components/AssigneeSheet.vue'
import ConfirmSheet from '@/components/ConfirmSheet.vue'
import MemberCardsSection from '@/components/MemberCardsSection.vue'
import SharedItemsSection from '@/components/SharedItemsSection.vue'
import TripHero from '@/components/TripHero.vue'
import { useTripErrorHandler } from '@/composables/useTripErrorHandler'
import { useTripHome } from '@/composables/useTripHome'
import { useToastStore } from '@/stores/useToastStore'
import { assigneeOptions, clearAssigneeBody } from '@/utils/assignee'
import { LOCATION_LABELS } from '@/utils/format'

type Item = components['schemas']['ItemResponse']

/**
 * 여행방 홈(Figma 1127:6040). 불러오는 동안은 비워 둔다(log 12/10).
 * 공용 짐의 점선 +와 담당자를 누르면 담당자 선택 시트(1127:6500)가 열린다.
 * 초대(S2), 여행 금액은 아직 없다.
 */
const route = useRoute()
const toast = useToastStore()
const handleError = useTripErrorHandler()
const tripId = computed(() => Number(route.params.tripId))
const { home, reload } = useTripHome(tripId)

/** 담당자를 고르는 짐. 'pick'은 담당자 선택 시트, 'clear'는 담당 비우기 확인 시트. */
const assigning = ref<{ item: Item; step: 'pick' | 'clear' } | null>(null)
const sending = ref(false)
let opener: HTMLElement | null = null

const options = computed(() => {
  if (!home.value || !assigning.value) return []
  const { members, sharedItems, me } = home.value
  return assigneeOptions(members, sharedItems, me.memberId, assigning.value.item.assigneeMemberId)
})

const clearBody = computed(() => {
  const current = assigning.value?.item.assigneeMemberId
  const member = home.value?.members.find((m) => m.memberId === current)
  if (!member) return []
  return [clearAssigneeBody(member.name, member.memberId === home.value?.me.memberId)]
})

function openAssign(item: Item, from: HTMLElement) {
  opener = from
  assigning.value = { item, step: 'pick' }
}

function closeAssign() {
  assigning.value = null
  void nextTick(() => opener?.focus())
}

function pick(memberId: number | null) {
  const target = assigning.value
  if (!target) return
  if (memberId === target.item.assigneeMemberId) return closeAssign()
  // 비울 때만 한 번 더 묻는다(log 12/06 '담당 비우기').
  if (memberId === null) assigning.value = { ...target, step: 'clear' }
  else void assign(memberId)
}

/** 먼저 정해졌거나(409) 이미 지워졌으면(404) 서버 문구를 띄우고 최신 홈으로 바꾼다(S6). */
const RELOAD_ON: ReadonlySet<string> = new Set([
  'SHARED_ITEM_ASSIGNEE_CONFLICT',
  'ITEM_VERSION_CONFLICT',
  'ITEM_NOT_FOUND',
])

async function assign(memberId: number | null) {
  const target = assigning.value
  if (!target) return
  sending.value = true
  try {
    await call(
      api.POST('/trips/{tripId}/items/{itemId}/assignee', {
        params: { path: { tripId: tripId.value, itemId: target.item.id } },
        body: { assigneeMemberId: memberId, version: target.item.version },
      }),
    )
  } catch (error) {
    if (!(error instanceof ApiError) || !RELOAD_ON.has(error.code)) return handleError(error)
    toast.show(error.message)
  } finally {
    sending.value = false
  }
  closeAssign()
  await reload()
}
</script>

<template>
  <header class="flex h-14 items-center px-5" :inert="assigning !== null">
    <p class="flex items-center gap-2 text-20 font-bold text-ink">
      <img :src="brandMark" alt="" width="28" height="28" />
      나너짐
    </p>
  </header>
  <main class="flex flex-col gap-7 px-5 pb-6" :inert="assigning !== null">
    <h1 class="sr-only">여행방 홈</h1>
    <template v-if="home">
      <TripHero :trip="home.trip" :member-count="home.members.length" />
      <SharedItemsSection
        :items="home.sharedItems"
        :progress="home.sharedProgress"
        :members="home.members"
        :my-member-id="home.me.memberId"
        :trip-id="home.trip.id"
        @assign="openAssign"
      />
      <MemberCardsSection :members="home.members" :my-member-id="home.me.memberId" />
    </template>
  </main>
  <AssigneeSheet
    v-if="assigning?.step === 'pick'"
    :item-name="assigning.item.name"
    :sub="assigning.item.location && LOCATION_LABELS[assigning.item.location]"
    :options="options"
    :current-id="assigning.item.assigneeMemberId"
    :busy="sending"
    @confirm="pick"
    @close="closeAssign"
  />
  <ConfirmSheet
    v-if="assigning?.step === 'clear'"
    :title="`${assigning.item.name} 담당을 비울까요?`"
    :body="clearBody"
    confirm-label="담당 비우기"
    :busy="sending"
    @confirm="assign(null)"
    @cancel="closeAssign"
  />
</template>
