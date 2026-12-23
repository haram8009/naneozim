<script setup lang="ts">
import { trackBeta } from '@/utils/betaEvents'
import { computed, nextTick, ref, useTemplateRef, watch } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'
import { ApiError, api, call } from '@/api/client'
import type { components } from '@/api/schema'
import brandMark from '@/assets/brand-mark.svg'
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
import TripMenuSheet from '@/components/organisms/trip-menu-sheet/TripMenuSheet.vue'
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
 * 앱 바의 '초대'와, 나 혼자인 방의 '동행자 초대하기'(1122:6615)로 초대 링크를 보낸다(S2).
 * 앱 바의 '메뉴'(1304:6336)로 메뉴 시트를 연다(#496). 시트는 주소(`/menu`)로 열고 닫는다.
 * 맨 아래 '여행 금액'(등록된 지출 합계, S3·S11)을 누르면 경비 화면으로 간다.
 */
const route = useRoute()
const toast = useToastStore()
const handleError = useTripErrorHandler()
const tripId = computed(() => String(route.params.tripId))
const { home, reload } = useTripHome(tripId, { recordVisit: true, poll: true })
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
async function chooseInitial(catalogItemIds: number[], manual?: number[]) {
  if (await initial.choose(catalogItemIds, manual)) void reload()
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

const homeRoute = computed(() => ({ name: 'trip-home', params: { tripId: tripId.value } }))
const menuLink = useTemplateRef<{ $el: HTMLElement }>('menu-link')
/** 시트는 한 번에 하나만 띄운다. */
const menuOpen = computed(
  () =>
    route.name === 'trip-menu' &&
    assigning.value === null &&
    !packingOpen.value &&
    !install.open.value,
)
// 방 정보는 메뉴 자리를 바꿔 열어서, 거기서 뒤로 와도 기록에 남은 앞 주소는 메뉴다.
useReturnFocus(menuLink, { name: 'trip-menu', params: { tripId: tripId.value } })
/** 뒤로 가는 동안 다시 눌러도 홈보다 앞 화면으로 넘어가지 않게 한 번만 닫는다. */
let closing = false
watch(
  () => route.name,
  (now, before) => {
    closing = false
    if (before === 'trip-menu' && now === 'trip-home') {
      // 홈을 불러오기 전이면 '메뉴'가 없어 화면 제목으로 옮긴다.
      void nextTick(() => (menuLink.value?.$el ?? pageTitle.value)?.focus())
    }
  },
)
/** 홈에서 열었으면 기록을 쌓지 않고 뒤로 간다. 메뉴 주소를 바로 열었으면 홈으로 바꿔 연다. */
function closeMenu() {
  if (closing) return
  closing = true
  if (router.options.history.state.back === router.resolve(homeRoute.value).fullPath) router.back()
  else void router.replace(homeRoute.value)
}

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
const { title, status, preview, reasons, member, item, canRetry, calculate, apply, retry } = flow
const change = (a: number, b: number) => formatKg(a) + ' → ' + formatKg(b)
const distributionTitle = useTemplateRef<InstanceType<typeof SheetTitle>>('distributionTitle')
const distribute = useTemplateRef<InstanceType<typeof Button>>('distribute')
watch(title, () => distributionTitle.value?.$el.focus(), { flush: 'post' })
function closeDistribution() {
  flow.reset()
  void nextTick(() => distribute.value?.focus())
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
    menuOpen.value ||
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
async function closeAssign(reloading?: Promise<void>) {
  const id = assigning.value?.item.id
  assigning.value = null
  await reloading
  await nextTick()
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
  sending.value = true
  try {
    await call(
      api.POST('/trips/{tripId}/items/{itemId}/assignee', {
        params: { path: { tripId: tripId.value, itemId: target.item.id } },
        body: { assigneeMemberId: memberId, version: target.item.version },
      }),
    )
    if (memberId === home.value?.me.memberId) trackBeta({ name: 'self_assigned' })
  } catch (error) {
    // 그 밖의 오류도 시트를 닫는다. 토스트가 시트 아래에 깔리지 않게 한다.
    if (!(error instanceof ApiError) || !RELOAD_ON.has(error.code)) {
      void closeAssign()
      return handleError(error)
    }
    toast.show(error.message)
  } finally {
    sending.value = false
  }
  await closeAssign(reload())
}
</script>

<template>
  <header
    class="sticky top-0 z-10 flex h-14 shrink-0 items-center bg-paper justify-between px-5"
    :inert="covered"
  >
    <p class="flex items-center gap-2 text-20 font-bold text-ink">
      <img :src="brandMark" alt="" width="28" height="28" />
      나너짐
    </p>
    <div v-if="home" class="-mr-2 flex items-center">
      <button
        type="button"
        class="flex h-11 items-center gap-1 px-2 text-16 font-medium text-ink"
        @click="invite"
      >
        <AppIcon :src="shareIcon" class="size-5" />
        초대
      </button>
      <RouterLink
        ref="menu-link"
        :to="{ name: 'trip-menu', params: { tripId: home.trip.id } }"
        class="flex h-11 min-w-11 items-center justify-center px-2 text-16 font-medium text-ink"
      >
        메뉴
      </RouterLink>
    </div>
  </header>
  <main class="flex flex-col gap-7 px-5 pb-6" :inert="covered">
    <h1 ref="page-title" tabindex="-1" class="sr-only">여행방 홈</h1>
    <template v-if="home">
      <TripHero :trip="home.trip" :member-count="home.members.length" />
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
        <Button ref="distribute" variant="secondary" @click="calculate">자동 분배하기</Button>
        <Button v-if="home.members.length === 1" class="w-full" @click="invite">
          동행자 초대하기
        </Button>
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
  <Sheet v-else-if="title" @close="closeDistribution">
    <div class="min-h-0 space-y-3 overflow-y-auto break-words">
      <SheetTitle ref="distributionTitle" tabindex="-1" class="outline-none">{{
        title
      }}</SheetTitle>
      <p>이미 정한 담당자는 그대로 두고 미정인 짐만 나눠요.</p>
      <p v-for="reason in reasons" :key="reason">{{ reason }}</p>
      <template v-if="preview">
        <p v-for="a in preview.assignments" :key="a.itemId">
          {{ item(a.itemId) }} → {{ member(a.memberId) }}
          {{ a.location ? LOCATION_LABELS[a.location] : '' }}
        </p>
        <section v-for="t in preview.totals" :key="t.memberId" class="rounded-lg bg-brand-soft p-3">
          <strong>{{ member(t.memberId) }}</strong>
          <template v-if="t.bagBefore && t.bagAfter">
            <p v-for="kind in ['cabin', 'checked'] as const" :key="kind">
              {{ kind === 'cabin' ? '기내' : '위탁' }}
              {{ change(t.bagBefore[`${kind}TotalG`], t.bagAfter[`${kind}TotalG`]) }}
              <span v-if="t.bagAfter[`${kind}OverG`]" class="block text-danger"
                >초과 {{ change(t.bagBefore[`${kind}OverG`], t.bagAfter[`${kind}OverG`]) }}</span
              >
            </p>
          </template>
          <p v-else>전체 {{ change(t.beforeG, t.afterG) }}</p>
        </section>
        <p v-if="preview.overG?.after" class="text-danger">
          추가 요금이 생길 수 있어요. 항공사에 확인해 주세요.
        </p>
        <p v-for="x in preview.excluded" :key="x.itemId">{{ item(x.itemId) }} · 직접 정해 주세요</p>
        <p v-for="warning in preview.myWarnings" :key="warning">{{ warning }}</p>
      </template>
    </div>
    <SheetFooter class="mt-5">
      <Button variant="secondary" class="flex-1" @click="closeDistribution">{{
        reasons.length ? '닫기' : canRetry ? '직접 정하기' : '취소'
      }}</Button>
      <Button
        v-if="preview?.status === 'OPTIMAL' && preview.previewId"
        class="flex-1"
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
  <TripMenuSheet v-if="menuOpen" :trip-id="tripId" @close="closeMenu" />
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
