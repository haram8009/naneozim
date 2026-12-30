<script setup lang="ts">
import { trackBeta, onReassignment } from '@/utils/betaEvents'
import { computed, nextTick, onMounted, onUnmounted, ref, useTemplateRef, watch } from 'vue'
import { isDarkTripCover } from '@/utils/tripCovers'
import { RouterLink, useRoute, useRouter } from 'vue-router'
import { ApiError, api, call } from '@/api/client'
import type { components } from '@/api/schema'
import brandMark from '@/assets/brand-mark.svg'
import brandMarkOnDark from '@/assets/brand-mark-on-dark.svg'
import chevronRight from '@/assets/icons/chevron-right.svg'
import shareIcon from '@/assets/icons/share.svg'
import AppIcon from '@/components/atoms/app-icon/AppIcon.vue'
import AssigneeSheet from '@/components/organisms/assignee-sheet/AssigneeSheet.vue'
import ConfirmSheet from '@/components/molecules/confirm-sheet/ConfirmSheet.vue'
import RecommendationSheet from '@/components/organisms/recommendation-sheet/RecommendationSheet.vue'
import InitialItemsSheet from '@/components/organisms/initial-items-sheet/InitialItemsSheet.vue'
import InstallSheet from '@/components/organisms/install-sheet/InstallSheet.vue'
import MemberCardsSection from '@/components/organisms/member-cards-section/MemberCardsSection.vue'
import SharedItemsSection from '@/components/organisms/shared-items-section/SharedItemsSection.vue'
import TripHero from '@/components/organisms/trip-hero/TripHero.vue'
import { Button } from '@/components/atoms/button'
import Checkbox from '@/components/atoms/checkbox/Checkbox.vue'
import DistributionStatusSheet from '@/components/organisms/distribution-status-sheet/DistributionStatusSheet.vue'
import { useDistribution } from '@/composables/useDistribution'
import { Sheet, SheetTitle, SheetFooter } from '@/components/molecules/sheet'
import { useFavoriteReview } from '@/composables/useFavoriteReview'
import { useInitialItems } from '@/composables/useInitialItems'
import { useInstallGuide } from '@/composables/useInstallGuide'
import { useInviteShare } from '@/composables/useInviteShare'
import { useItemCheck } from '@/composables/useItemCheck'
import { useNewHost } from '@/composables/useNewHost'
import { useReturnFocus } from '@/composables/useReturnFocus'
import { useStayed } from '@/composables/useStayed'
import { useTripErrorHandler } from '@/composables/useTripErrorHandler'
import { useTabBarInert } from '@/composables/useTabBarInert'
import { useTripHome } from '@/composables/useTripHome'
import { useToastStore } from '@/stores/useToastStore'
import { assigneeOptions, clearAssigneeBody } from '@/utils/assignee'
import { LOCATION_LABELS, formatKg } from '@/utils/format'
import { formatWon } from '@/utils/settlement'

type Item = components['schemas']['ItemResponse']

/**
 * 여행방 홈(Figma 1127:6040). 불러오는 동안은 비워 둔다(log 12/10).
 * 공용 짐의 점선 +와 담당자를 누르면 담당자 선택 시트(1127:6500)가 열린다.
 * 인원에 관계없이 앱 바의 '초대'로 초대 링크를 보낸다(S2).
 * 맨 위 방 카드를 누르면 방 정보로 간다(#626). 멤버 관리와 방 나가기도 거기에 있다.
 * 맨 아래 '여행 금액'(등록된 지출 합계, S3·S11)을 누르면 경비 화면으로 간다.
 */
const route = useRoute()
const toast = useToastStore()
const handleError = useTripErrorHandler()
const trackStay = useStayed()
const tripId = computed(() => String(route.params.tripId))
const { home, reload } = useTripHome(tripId, { recordVisit: true, poll: true })
const scrolled = ref(false)
const overCover = computed(() => !!home.value && !scrolled.value)
const whiteHeader = computed(() => overCover.value && isDarkTripCover(home.value?.trip.coverId))

function updateHeader() {
  scrolled.value = window.scrollY > 0
}
onMounted(() => {
  updateHeader()
  window.addEventListener('scroll', updateHeader, { passive: true })
})
onUnmounted(() => window.removeEventListener('scroll', updateHeader))
const { shown, toggle } = useItemCheck(tripId, reload)
const newHostId = useNewHost(home)
const { share } = useInviteShare(tripId)

/** 참여하거나 방을 만든 직후에만 개인 짐을 묻는다(log 12/21). 그 뒤로는 내 짐에 들어올 때 묻는다. */
const initial = useInitialItems(tripId, () => home.value?.trip.destination)
const router = useRouter()
/** 개인 짐까지 고른 뒤 한 번 띄우는 설치 안내(#348). `arrived`는 막 만들거나 참여했고 물을 짐을 확인한 방이다. */
const install = useInstallGuide()
const arrived = ref<string | null>(null)
if (router.options.history.state.pickInitialItems) {
  const id = tripId.value
  void initial.check().then(() => (arrived.value = id))
  // 한 번만 묻는다. 같은 기록으로 돌아오거나 새로 고쳐도 다시 묻지 않게 표시를 끈다. 연결이 끊겨 홈을 못 열었으면
  // 다시 연 홈이 이어서 묻도록 홈이 보인 뒤에 끈다.
  // 브라우저 기록은 state를 덮어쓰기만 하므로 키를 지우지 않고 false로 바꾼다.
  watch(
    home,
    () =>
      void router.replace({
        path: route.fullPath,
        state: { pickInitialItems: false },
        force: true,
      }),
    { once: true },
  )
}
const { suggestions, busy, decide, pending } = initial.recommendations
const packingOpen = computed(() => initial.open.value || suggestions.value.length > 0)
const pageTitle = useTemplateRef('page-title')
/** 다른 시트가 이어서 뜨면 그 시트가 포커스를 갖는다. */
function focusTitle() {
  void nextTick(() => {
    if (!install.open.value) pageTitle.value?.focus()
  })
}
/** 저절로 뜬 시트라 돌아갈 버튼이 없다. 닫히면(다른 방으로 옮겨 닫혀도) 화면 제목으로 포커스를 돌려준다. */
watch(packingOpen, (now) => {
  if (!now) focusTitle()
})
function closeInitial() {
  initial.close()
}
async function chooseInitial(...args: Parameters<typeof initial.choose>) {
  if (await initial.choose(...args)) void reload()
}

function invite() {
  if (home.value) void share(home.value.trip)
}

/**
 * 누른 값을 반영한 공용 짐과 머리글 챙김 수. 다시 불러올 때까지 누른 만큼 서버 값을 옮긴다.
 * 미정인 짐을 체크하면 내가 가져가는 사람이 되므로(log 12/03 '담당 없는 공용 짐의 체크') 그것도 미리 보인다.
 */
const sharedItems = computed(() => {
  const me = home.value?.me.memberId
  return (home.value?.sharedItems ?? []).map((item) => {
    const pressed = shown(item)
    const takes = pressed.checked && !item.checked && item.assigneeMemberId == null
    return takes && me !== undefined ? { ...pressed, assigneeMemberId: me } : pressed
  })
})
const sharedProgress = computed(() => {
  const server = home.value?.sharedProgress ?? { checkedCount: 0, totalCount: 0 }
  const count = (items: Item[]) => items.filter((item) => item.checked).length
  const moved = count(sharedItems.value) - count(home.value?.sharedItems ?? [])
  return { ...server, checkedCount: server.checkedCount + moved }
})

/** 담당자를 고르는 짐. 'pick'은 담당자 선택 시트, 'clear'는 담당 비우기 확인 시트. */
const assigning = ref<{ item: Item; step: 'pick' | 'clear' } | null>(null)
const sending = ref(false)
/** 다른 방으로 바로 옮기면 화면이 다시 쓰인다. 앞 방의 짐으로 연 시트와 보내는 중 표시를 남기지 않는다(#811). */
watch(tripId, () => {
  sending.value = false
  if (!assigning.value) return
  assigning.value = null
  focusTitle()
})

const info = computed(() => ({ name: 'trip-info', params: { tripId: tripId.value } }))
useReturnFocus(useTemplateRef<{ $el: HTMLElement }>('trip-card'), info.value)

/** 시트가 열려 뒤의 홈과 아래 탭을 막는다. */
const {
  open: reviewOpen,
  manual,
  manualAvailable,
  busy: reviewBusy,
  items: candidates,
  selected,
  failure,
  skipFailed,
  retryLoad,
  load,
  submit,
} = useFavoriteReview(() => home.value?.trip.id)
const reviewTitle = useTemplateRef<InstanceType<typeof SheetTitle>>('review-title')
const directButton = useTemplateRef<InstanceType<typeof Button>>('direct-button')
const flow = useDistribution(home, reload)
const {
  title,
  status,
  applying,
  preview,
  reasons,
  member,
  item,
  canRetry,
  calculate,
  apply,
  retry,
} = flow
// 같은 멤버의 같은 가방에 여러 짐이 들어가도 가방 무게 차이는 한 번만 보인다.
const assignmentRows = computed(() => {
  const groups = new Map<
    string,
    { name: string; location: string; items: string[]; delta?: number }
  >()
  const plan = preview.value
  if (!plan) return []
  for (const { memberId, location, itemId } of plan.assignments) {
    const key = memberId + '-' + location
    const group = groups.get(key)
    if (group) {
      group.items.push(item(itemId))
      continue
    }
    const total = plan.totals.find((t) => t.memberId === memberId)
    const field = location === 'CABIN' ? 'cabinTotalG' : 'checkedTotalG'
    let delta
    if (!location && total) delta = total.afterG - total.beforeG
    else if (total?.bagBefore && total.bagAfter)
      delta = total.bagAfter[field] - total.bagBefore[field]
    groups.set(key, {
      name: member(memberId),
      location: location ? LOCATION_LABELS[location] : '',
      items: [item(itemId)],
      delta,
    })
  }
  return [...groups]
})
// 50g 미만의 증가나 초과도 0 kg으로 반올림하지 않는다.
const weight = (g: number) => (g % 100 === 0 ? formatKg(g) : g / 1000 + ' kg')
const change = (a: number, b: number) => (a === b ? weight(b) : weight(a) + ' → ' + weight(b))
const distributionTitle = useTemplateRef<InstanceType<typeof SheetTitle>>('distributionTitle')
const distribute = useTemplateRef<InstanceType<typeof Button>>('distribute')
watch(title, () => distributionTitle.value?.$el.focus(), { flush: 'post' })
function closeDistribution() {
  if (applying.value) return
  flow.reset()
  // 보는 사이 공용 짐이 모두 지워지면 버튼이 없다. 그때는 화면 제목으로 돌려준다.
  void nextTick(() => (distribute.value ? distribute.value.focus() : focusTitle()))
}
function distributionAction(action: string) {
  if (action === 'recalculate') return calculate()
  closeDistribution()
  if (action !== 'returnToTrip')
    void router.push({ name: 'my-items', state: { reviewResult: true } })
}
const otherSheet = computed(
  () =>
    !!title.value ||
    !!status.value ||
    assigning.value !== null ||
    packingOpen.value ||
    install.open.value,
)
const showReview = computed(
  () => reviewOpen.value && !otherSheet.value && !busy.value && !pending.value,
)
const covered = computed(() => otherSheet.value || showReview.value)
watch(
  showReview,
  (visible) => {
    if (visible) reviewTitle.value?.$el.focus()
    else if (!otherSheet.value) {
      if (manual.value && directButton.value) directButton.value.$el.focus()
      else focusTitle()
    }
  },
  { flush: 'post' },
)
useTabBarInert(() => covered.value)

/** 홈이 보이고 다른 시트가 없을 때 띄운다. 로그인으로 가거나 연결이 끊겨 홈이 없으면 띄우지 않는다. */
const canOffer = computed(() => !covered.value && !busy.value && !pending.value)
watch(
  () => arrived.value === tripId.value && home.value !== null && canOffer.value,
  (ready) => {
    if (!ready) return
    arrived.value = null
    install.offer()
  },
)
function closeInstall() {
  install.open.value = false
  focusTitle()
}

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

function openAssign(item: Item) {
  assigning.value = { item, step: 'pick' }
}

/** 닫고 그 짐의 담당자 버튼으로 포커스를 돌려준다. 담당자가 바뀌면 버튼이 새로 그려지므로 다시 찾는다. */
async function closeAssign(reloading?: Promise<void>, stayed = () => true) {
  const id = assigning.value?.item.id
  assigning.value = null
  await reloading
  await nextTick()
  if (!stayed()) return
  document.querySelector<HTMLElement>(`[data-assign-item="${id}"]`)?.focus()
}

function pick(memberId: number | null) {
  const target = assigning.value
  if (!target) return
  if (memberId === target.item.assigneeMemberId) return void closeAssign()
  // 비울 때만 한 번 더 묻는다(log 12/06 '담당 비우기').
  if (memberId === null) assigning.value = { ...target, step: 'clear' }
  else void assign(memberId)
}

/** 먼저 정해졌거나(409) 이미 지워졌으면(404) 서버 문구를 띄우고 최신 홈으로 바꾼다(S6). */
const RELOAD_ON: ReadonlySet<string> = new Set([
  'SHARED_ITEM_ASSIGNEE_CONFLICT',
  'ITEM_VERSION_CONFLICT', // openapi ItemConflict: 담당자 정하기의 409는 둘 다 올 수 있다
  'ITEM_NOT_FOUND',
])

async function assign(memberId: number | null) {
  const target = assigning.value
  if (!target) return
  const reassigned = onReassignment(home.value?.trip, target.item, memberId)
  const id = tripId.value
  const stayed = trackStay()
  sending.value = true
  try {
    await call(
      api.POST('/trips/{tripId}/items/{itemId}/assignee', {
        params: { path: { tripId: id, itemId: target.item.id } },
        body: { assigneeMemberId: memberId, version: target.item.version },
      }),
    )
    reassigned?.()
    if (memberId === home.value?.me.memberId) trackBeta({ name: 'self_assigned', tripId: id })
  } catch (error) {
    // 그 밖의 오류도 시트를 닫는다. 토스트가 시트 아래에 깔리지 않게 한다.
    if (!(error instanceof ApiError) || !RELOAD_ON.has(error.code)) {
      if (stayed()) void closeAssign(undefined, stayed)
      return handleError(error, stayed())
    }
    toast.show(error.message)
  } finally {
    // 떠난 뒤에 온 응답은 새 방에서 보내는 중인 표시와 열어 둔 시트를 건드리지 않는다.
    if (stayed()) sending.value = false
  }
  if (stayed()) await closeAssign(reload(), stayed)
}
</script>

<template>
  <header
    class="sticky top-0 z-10 flex h-14 shrink-0 items-center justify-between px-5"
    :class="[!overCover && 'bg-paper', whiteHeader ? 'text-paper' : 'text-ink']"
    :inert="covered"
  >
    <p class="flex items-center gap-2 text-20 font-bold">
      <img :src="whiteHeader ? brandMarkOnDark : brandMark" alt="" width="28" height="28" />
      나너짐
    </p>
    <button
      v-if="home"
      type="button"
      class="-mr-2 flex h-11 items-center gap-1 px-2 text-16 font-medium"
      @click="invite"
    >
      <AppIcon :src="shareIcon" class="size-5" />
      초대
    </button>
  </header>
  <main class="-mt-14 flex flex-col gap-7 px-5 pb-6" :inert="covered">
    <h1 ref="page-title" tabindex="-1" class="sr-only">여행방 홈</h1>
    <template v-if="home">
      <RouterLink
        ref="trip-card"
        :to="info"
        class="relative -mx-5 -mb-6 block after:absolute after:inset-x-0 after:bottom-0 after:h-6 after:rounded-t-sheet after:bg-paper focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-brand"
      >
        <TripHero :trip="home.trip" :member-count="home.members.length" shape="banner" chevron />
      </RouterLink>
      <Button v-if="retryLoad" variant="secondary" :disabled="reviewBusy" @click="load(manual)"
        >저장할 짐 다시 불러오기</Button
      >
      <Button
        v-else-if="manualAvailable"
        ref="direct-button"
        variant="secondary"
        :disabled="reviewBusy"
        @click="load(true)"
        >지난 여행에서 직접 저장</Button
      >
      <div class="flex flex-col gap-3.5">
        <SharedItemsSection
          :items="sharedItems"
          :progress="sharedProgress"
          :members="home.members"
          :my-member-id="home.me.memberId"
          :trip-id="home.trip.id"
          @assign="openAssign"
          @check="toggle"
        />
        <Button
          v-if="sharedItems.length > 0"
          ref="distribute"
          variant="secondary"
          @click="calculate"
          >자동 분배하기</Button
        >
      </div>
      <MemberCardsSection
        :members="home.members"
        :my-member-id="home.me.memberId"
        :trip-id="home.trip.id"
        :new-host-id="newHostId"
      />
      <RouterLink
        :to="{ name: 'expenses', params: { tripId: home.trip.id } }"
        class="flex items-center gap-3 rounded-md bg-surface px-4 py-4"
      >
        <span class="flex flex-col">
          <span class="text-14 text-muted">여행 금액</span>
          <span class="text-20 font-bold text-ink">{{ formatWon(home.tripAmountWon) }}원</span>
        </span>
        <AppIcon :src="chevronRight" class="ml-auto size-5 text-muted" />
      </RouterLink>
    </template>
  </main>
  <DistributionStatusSheet
    v-if="status"
    :state="status"
    @close="closeDistribution"
    @action="distributionAction"
  />
  <Sheet v-else-if="title" :aria-busy="applying" @close="closeDistribution">
    <div class="min-h-0 space-y-3 overflow-y-auto break-words">
      <SheetTitle ref="distributionTitle" tabindex="-1" class="outline-none">{{
        title
      }}</SheetTitle>
      <p class="text-14 break-keep text-muted">담당자가 없는 짐만 나눠요.</p>
      <p v-for="reason in reasons" :key="reason">{{ reason }}</p>
      <template v-if="preview">
        <ul v-if="assignmentRows.length" class="divide-y divide-line">
          <li
            v-for="[key, row] in assignmentRows"
            :key="key"
            class="flex items-center justify-between gap-3 py-3"
          >
            <div class="min-w-0">
              <p class="font-bold">
                {{ row.name
                }}<span v-if="row.location" class="ml-2 text-14 font-medium text-muted">{{
                  row.location
                }}</span>
              </p>
              <p class="mt-1 text-14 text-ink-2">{{ row.items.join(', ') }}</p>
            </div>
            <span v-if="row.delta" class="shrink-0 font-bold text-brand tabular-nums"
              >{{ row.delta > 0 ? '+' : '' }}{{ weight(row.delta) }}</span
            >
          </li>
        </ul>
        <template v-for="t in preview.totals" :key="t.memberId">
          <template v-if="t.bagAfter">
            <p v-if="t.bagAfter.cabinOverG" class="font-bold text-danger">
              {{ member(t.memberId) }} · 기내 {{ weight(t.bagAfter.cabinOverG) }} 초과
            </p>
            <p v-if="t.bagAfter.checkedOverG" class="font-bold text-danger">
              {{ member(t.memberId) }} · 위탁 {{ weight(t.bagAfter.checkedOverG) }} 초과
            </p>
          </template>
        </template>
        <p v-if="preview.overG?.after" class="text-14 break-keep text-danger">
          추가 요금이 생길 수 있어요. 항공사에 확인해 주세요.
        </p>
        <p v-for="x in preview.excluded" :key="x.itemId">{{ item(x.itemId) }} · 직접 정해 주세요</p>
        <p v-for="warning in preview.myWarnings" :key="warning" class="text-warn">{{ warning }}</p>
        <details v-if="preview.totals.length" class="border-t border-line">
          <summary class="cursor-pointer py-3 text-14 font-bold">멤버별 전체 무게</summary>
          <div
            v-for="t in preview.totals"
            :key="t.memberId"
            class="flex justify-between gap-3 py-2 text-14"
          >
            <strong>{{ member(t.memberId) }}</strong>
            <div class="text-right tabular-nums">
              <template v-if="t.bagBefore && t.bagAfter">
                <p>기내 {{ change(t.bagBefore.cabinTotalG, t.bagAfter.cabinTotalG) }}</p>
                <p v-if="t.bagBefore.cabinOverG || t.bagAfter.cabinOverG" class="text-danger">
                  기내 초과 {{ change(t.bagBefore.cabinOverG, t.bagAfter.cabinOverG) }}
                </p>
                <p>위탁 {{ change(t.bagBefore.checkedTotalG, t.bagAfter.checkedTotalG) }}</p>
                <p v-if="t.bagBefore.checkedOverG || t.bagAfter.checkedOverG" class="text-danger">
                  위탁 초과 {{ change(t.bagBefore.checkedOverG, t.bagAfter.checkedOverG) }}
                </p>
              </template>
              <p v-else>전체 {{ change(t.beforeG, t.afterG) }}</p>
            </div>
          </div>
        </details>
      </template>
    </div>
    <SheetFooter class="mt-5">
      <Button variant="secondary" class="flex-1" :disabled="applying" @click="closeDistribution">{{
        reasons.length ? '닫기' : canRetry ? '직접 정하기' : '취소'
      }}</Button>
      <Button
        v-if="preview?.status === 'OPTIMAL' && preview.previewId"
        class="flex-1"
        :disabled="applying"
        @click="apply"
        >{{ retry ? '다시 적용' : '이대로 나누기' }}</Button
      >
      <Button v-else-if="canRetry" class="flex-1" @click="calculate">다시 계산</Button>
    </SheetFooter>
  </Sheet>
  <AssigneeSheet
    v-if="assigning?.step === 'pick'"
    :item-name="assigning.item.name"
    :sub="assigning.item.location && LOCATION_LABELS[assigning.item.location]"
    :options="options"
    :current-id="assigning.item.assigneeMemberId"
    :busy="sending"
    @confirm="pick"
    @close="closeAssign()"
  />
  <ConfirmSheet
    v-if="assigning?.step === 'clear'"
    :title="`${assigning.item.name} 담당을 비울까요?`"
    :body="clearBody"
    confirm-label="담당 비우기"
    :busy="sending"
    @confirm="assign(null)"
    @cancel="closeAssign()"
  />
  <RecommendationSheet
    v-if="suggestions.length && !assigning && !install.open.value && !initial.open.value"
    @vue:mounted="initial.recommendations.shown"
    :items="suggestions"
    :busy="busy"
    @decide="decide"
  />
  <Sheet v-if="showReview" peek @close="submit(true)">
    <SheetTitle ref="review-title" tabindex="-1" class="outline-none">
      {{ manual ? '지난 여행에서 직접 저장' : '다음 여행에도 챙길 짐을 저장할까요?' }}
    </SheetTitle>
    <p class="mt-2 text-14 text-muted">선택한 짐을 자주 챙기는 짐에 저장해요.</p>
    <fieldset :disabled="reviewBusy" class="min-h-0 overflow-y-auto py-3">
      <div
        v-for="item in candidates"
        :key="item.itemId"
        class="flex min-h-14 items-center gap-3 py-2"
      >
        <Checkbox
          :label="item.name"
          :checked="selected.has(item.itemId)"
          @change="$event ? selected.add(item.itemId) : selected.delete(item.itemId)"
        />
        <div class="min-w-0 text-16 wrap-break-word text-ink">
          {{ item.name }} · 여행 {{ item.tripCount }}회
          <p class="text-14 text-muted">
            {{
              [
                item.quantity + '개',
                item.weightG === null ? null : formatKg(item.weightG),
                item.location && LOCATION_LABELS[item.location],
                item.checked ? '체크 완료' : null,
              ]
                .filter(Boolean)
                .join(' · ')
            }}
          </p>
        </div>
      </div>
    </fieldset>
    <p v-if="failure" role="alert" class="text-14 text-danger">{{ failure }}</p>
    <div class="mt-3 flex gap-2">
      <Button variant="secondary" class="flex-1" :disabled="reviewBusy" @click="submit(true)">{{
        manual ? '닫기' : failure && skipFailed ? '다시 건너뛰기' : '건너뛰기'
      }}</Button>
      <Button class="flex-1" :disabled="reviewBusy || !selected.size" @click="submit()">{{
        failure && !skipFailed ? '다시 시도' : '선택한 짐 저장'
      }}</Button>
    </div>
  </Sheet>
  <InitialItemsSheet
    v-if="initial.open.value && initial.destination.value"
    :items="initial.items.value"
    :picker="initial.picker.value"
    :destination="initial.destination.value"
    :busy="initial.sending.value"
    @choose="chooseInitial"
    @close="closeInitial"
  />
  <InstallSheet
    v-if="install.open.value"
    :trip-id="tripId"
    :kakaotalk="install.kakaotalk"
    @close="closeInstall"
  />
</template>
