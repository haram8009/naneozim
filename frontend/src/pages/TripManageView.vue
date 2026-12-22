<script setup lang="ts">
import { computed, nextTick, ref, useTemplateRef } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ApiError, api, call } from '@/api/client'
import type { components } from '@/api/schema'
import bagIcon from '@/assets/icons/bag.svg'
import crownIcon from '@/assets/icons/crown.svg'
import editIcon from '@/assets/icons/edit.svg'
import leaveIcon from '@/assets/icons/leave.svg'
import lockIcon from '@/assets/icons/lock.svg'
import userRemoveIcon from '@/assets/icons/user-remove.svg'
import Tag from '@/components/atoms/tag/Tag.vue'
import ConfirmSheet from '@/components/molecules/confirm-sheet/ConfirmSheet.vue'
import { useReturnFocus } from '@/composables/useReturnFocus'
import MenuRow from '@/components/molecules/menu-row/MenuRow.vue'
import PageHeader from '@/components/molecules/page-header/PageHeader.vue'
import { Sheet, SheetTitle } from '@/components/molecules/sheet'
import LeaveTripSheet from '@/components/organisms/leave-trip-sheet/LeaveTripSheet.vue'
import MemberAvatar from '@/components/organisms/member-avatar/MemberAvatar.vue'
import RenameMemberSheet from '@/components/organisms/rename-member-sheet/RenameMemberSheet.vue'
import { useTripErrorHandler } from '@/composables/useTripErrorHandler'
import { useTripHome } from '@/composables/useTripHome'
import { useToastStore } from '@/stores/useToastStore'

type Member = components['schemas']['HomeMember']

/**
 * 여행방 관리(Figma 방장 1304:5538, 멤버 1304:5622, log 12/19 B안). 홈 앱 바의 ⚙로 연다.
 * 홈 응답을 5초마다 다시 불러 멤버와 방장을 보인다. 방문 기록은 남기지 않는다(홈에서만).
 * 방장은 모든 멤버 줄을, 멤버는 내 줄만 누를 수 있다. 누르면 멤버 할 일 시트(1304:5691)가 뜬다.
 * 방장은 '방장 넘기기'(HostTransferView)로 다른 멤버에게 넘긴다. 누구나 '방 나가기'로 나가고, 나가면 사이트 입구로 간다.
 * 화면이 없는 여행 정보 수정·내 여행·계정 설정은 베타에서 숨기고, 서비스 안내, 개인정보 처리방침, 의견 보내기(#342)를 둔다(log 12/22).
 */
/** 한 여행방에 들어올 수 있는 사람 수(S2). */
const MEMBER_LIMIT = 6
/** 권한이 바뀌었거나(방장이 넘어감) 그 멤버가 이미 나갔다. 서버 문구를 띄우고 최신 홈을 다시 부른다. */
const RELOAD_ON: ReadonlySet<string> = new Set(['FORBIDDEN', 'NOT_FOUND'])

const route = useRoute()
const router = useRouter()
const toast = useToastStore()
const handleError = useTripErrorHandler()
const tripId = computed(() => String(route.params.tripId))
const guideRow = useTemplateRef<{ $el: HTMLElement }>('guide')
const privacyRow = useTemplateRef<{ $el: HTMLElement }>('privacy')
const feedbackRow = useTemplateRef<{ $el: HTMLElement }>('feedback')
useReturnFocus(guideRow, { name: 'trip-guide', params: { tripId: tripId.value } })
useReturnFocus(privacyRow, { name: 'privacy' })
useReturnFocus(feedbackRow, { name: 'feedback' })
/** 나가기를 보낸 뒤로는 다시 불러오지 않는다. 나간 방의 조회는 404라 나간 토스트를 덮는다. */
const departing = ref(false)
const { home, reload } = useTripHome(tripId, { poll: true, paused: () => departing.value })

const me = computed(() => home.value?.me)

/** 멤버 목록 순서의 색. 다시 불러온 목록은 객체가 새로 만들어져 memberId로 찾는다. */
function colorOf(member: Member) {
  return Math.max(0, home.value?.members.findIndex((m) => m.memberId === member.memberId) ?? 0)
}

function canOpen(member: Member) {
  return me.value?.isHost === true || member.memberId === me.value?.memberId
}

/** 열린 시트. 'menu'는 멤버 할 일, 'rename'은 이름 고치기, 'remove'는 내보내기 확인. */
const sheet = ref<{ step: 'menu' | 'rename' | 'remove'; member: Member } | null>(null)
const sending = ref(false)
/** 서버가 이미 쓰는 이름이라고 돌려준 이름. 다시 불러오기 전에도 같은 이름을 막는다. */
const rejected = ref<string[]>([])

/**
 * 시트의 멤버. 다시 불러온 목록에서 같은 memberId를 찾아 바뀐 이름을 보인다.
 * 목록에서 빠졌으면(다른 기기에서 내보냄) 시트를 열 때의 값을 쓴다.
 */
const target = computed(() => {
  const opened = sheet.value?.member
  if (!opened) return undefined
  return home.value?.members.find((m) => m.memberId === opened.memberId) ?? opened
})
const isSelf = computed(() => target.value?.memberId === me.value?.memberId)
const takenNames = computed(() => [
  ...(home.value?.members ?? [])
    .filter((m) => m.memberId !== sheet.value?.member.memberId)
    .map((m) => m.name),
  ...rejected.value,
])

const removeBody = computed(() => {
  const member = target.value
  if (!member) return []
  const count = (home.value?.sharedItems ?? []).filter(
    (item) => item.assigneeMemberId === member.memberId,
  ).length
  const items =
    count > 0 ? `${member.name} 님이 가져가기로 한 공용 짐 ${count}개는 미정이 돼요. ` : ''
  return [
    `${items}지출과 정산 기록은 '나감'으로 남아요. 초대 링크는 새로 바뀌어서 지금 링크로는 다시 들어올 수 없어요.`,
  ]
})

/** 멤버 할 일 시트를 열고 첫 줄에 포커스를 둔다. */
async function openMember(member: Member) {
  rejected.value = []
  sheet.value = { step: 'menu', member }
  await nextTick()
  document.querySelector<HTMLElement>('[role="dialog"] button')?.focus()
}

function go(step: 'rename' | 'remove') {
  if (sheet.value) sheet.value = { ...sheet.value, step }
}

/**
 * 닫고 그 멤버 줄로 포커스를 돌려준다. 다시 불러와 줄이 새로 그려질 수 있어 다시 찾는다.
 * 내보내 줄이 없어졌으면 누를 수 있는 첫 멤버 줄로 옮긴다.
 */
async function close(reloading?: Promise<void>) {
  const id = sheet.value?.member.memberId
  sheet.value = null
  await reloading
  await nextTick()
  const row =
    document.querySelector<HTMLElement>(`[data-member-row="${id}"]`) ??
    document.querySelector<HTMLElement>('button[data-member-row]')
  row?.focus()
}

/**
 * 요청을 보내고, 끝나면 토스트와 함께 닫고 다시 불러온다. 권한·멤버가 바뀌었으면 서버 문구로 같은 일을 한다.
 * 이미 쓰는 이름(409)은 시트를 두고 그 이름을 막는다. 이름의 입력 오류(400)도 고칠 수 있어 시트를 둔다.
 */
async function send(request: () => Promise<unknown>, done: string, sentName?: string) {
  sending.value = true
  try {
    await request()
  } catch (error) {
    if (!(error instanceof ApiError)) throw error
    if (error.code === 'MEMBER_NAME_DUPLICATE' && sentName !== undefined) {
      rejected.value = [...rejected.value, sentName]
      return
    }
    if (RELOAD_ON.has(error.code)) {
      toast.show(error.message)
      return void close(reload())
    }
    // 그 밖에는 고칠 것이 없으니 시트를 닫고 문구를 띄운다.
    if (error.code !== 'INVALID_INPUT' || sentName === undefined) void close()
    return handleError(error)
  } finally {
    sending.value = false
  }
  toast.show(done)
  await close(reload())
}

function rename(name: string) {
  const memberId = sheet.value?.member.memberId
  if (memberId === undefined) return
  const params = { path: { tripId: tripId.value, memberId } }
  void send(
    () => call(api.PATCH('/trips/{tripId}/members/{memberId}', { params, body: { name } })),
    '이름을 바꿨어요.',
    name,
  )
}

function remove() {
  const member = target.value
  if (!member) return
  const params = { path: { tripId: tripId.value, memberId: member.memberId } }
  void send(
    () => call(api.DELETE('/trips/{tripId}/members/{memberId}', { params })),
    `${member.name} 님을 내보냈어요.`,
  )
}

/** 방 나가기 확인 시트(LeaveTripSheet). 멤버 할 일 시트와 따로 연다. */
const leaving = ref(false)
const myItemCount = computed(
  () =>
    (home.value?.sharedItems ?? []).filter((item) => item.assigneeMemberId === me.value?.memberId)
      .length,
)
/** 방장이면 다음 방장 후보(나 아닌 멤버). 방장이 아니면 고르지 않는다. */
const nextHostCandidates = computed(() => {
  if (!home.value?.me.isHost) return undefined
  return home.value.members
    .map((m, index) => ({ memberId: m.memberId, name: m.name, colorIndex: index }))
    .filter((m) => m.memberId !== home.value?.me.memberId)
})

/** 나가기 시트를 연 곳(내 멤버 줄이나 '방 나가기' 줄). 닫으면 그리로 포커스를 돌려준다. */
let leaveOpener = '[data-leave-row]'

function openLeave() {
  leaveOpener = sheet.value
    ? `[data-member-row="${sheet.value.member.memberId}"]`
    : '[data-leave-row]'
  sheet.value = null
  leaving.value = true
}

async function closeLeave() {
  leaving.value = false
  await nextTick()
  document.querySelector<HTMLElement>(leaveOpener)?.focus()
}

/**
 * 방을 나가고 토스트를 띄운 뒤 사이트 입구로 간다(이슈 #253). 입구는 나가지 않은 방 중 마지막 방이나 만들기로 보낸다.
 * 고른 다음 방장이 먼저 나갔으면(400) 서버 문구를 띄우고 다시 불러와 새로 고르게 한다.
 */
async function leave(nextHostMemberId: number | null) {
  const current = home.value
  if (!current) return
  const last = current.members.length === 1
  sending.value = true
  departing.value = true
  try {
    await call(
      api.POST('/trips/{tripId}/me/leave', {
        params: { path: { tripId: tripId.value } },
        body: { nextHostMemberId },
      }),
    )
  } catch (error) {
    sending.value = false
    departing.value = false
    void closeLeave()
    if (error instanceof ApiError && error.code === 'INVALID_INPUT') {
      toast.show(error.message)
      return void reload()
    }
    return handleError(error)
  }
  // 성공하면 입구로 옮길 때까지 버튼을 꺼 둔다. 두 번째 나가기는 404라 엉뚱한 토스트가 뜬다.
  const { destination } = current.trip
  toast.show(last ? `${destination} 여행방을 닫았어요.` : `${destination} 여행방에서 나왔어요.`)
  await router.replace({ name: 'entry' })
}
</script>

<template>
  <div :inert="sheet !== null || leaving">
    <PageHeader title="여행방 관리" :back="{ name: 'trip-home', params: { tripId } }" />
    <main v-if="home && me" class="pb-6">
      <h2 class="px-5 pt-5 pb-1.5 text-14 font-bold text-muted">
        멤버 {{ home.members.length }}/{{ MEMBER_LIMIT }}
      </h2>
      <ul>
        <li v-for="(member, index) in home.members" :key="member.memberId">
          <MenuRow
            :button="canOpen(member)"
            :chevron="canOpen(member)"
            :data-member-row="member.memberId"
            tall
            @click="void openMember(member)"
          >
            <template #leading>
              <MemberAvatar :name="member.name" :color-index="index" size="lg" />
            </template>
            <span class="truncate">{{ member.name }}</span>
            <template v-if="member.memberId === me.memberId"
              >{{ ' ' }}<span class="font-normal">(나)</span></template
            >
            <Tag v-if="member.isHost">방장</Tag>
          </MenuRow>
        </li>
      </ul>

      <template v-if="me.isHost && home.members.length > 1">
        <div class="h-2 bg-surface" />
        <MenuRow :icon="crownIcon" :to="{ name: 'host-transfer', params: { tripId } }" chevron>
          방장 넘기기
        </MenuRow>
      </template>
      <div class="h-2 bg-surface" />
      <MenuRow ref="guide" :icon="bagIcon" :to="{ name: 'trip-guide', params: { tripId } }" chevron>
        서비스 안내<Tag>BETA</Tag>
      </MenuRow>
      <MenuRow ref="privacy" :icon="lockIcon" :to="{ name: 'privacy' }" chevron
        >개인정보 처리방침</MenuRow
      >
      <MenuRow ref="feedback" :icon="editIcon" :to="{ name: 'feedback' }" chevron
        >의견 보내기</MenuRow
      >
      <div class="h-2 bg-surface" />
      <MenuRow :icon="leaveIcon" button danger data-leave-row @click="openLeave">
        방 나가기
      </MenuRow>
    </main>
  </div>

  <Sheet v-if="sheet?.step === 'menu' && target" @close="close()">
    <div class="flex items-center gap-2.5">
      <MemberAvatar :name="target.name" :color-index="colorOf(target)" size="lg" />
      <SheetTitle>{{ target.name }}{{ isSelf ? ' (나)' : '' }}</SheetTitle>
    </div>
    <div class="mt-2">
      <MenuRow :icon="editIcon" button flush @click="go('rename')">이름 고치기</MenuRow>
      <MenuRow
        v-if="me?.isHost && !isSelf"
        :icon="userRemoveIcon"
        button
        danger
        flush
        @click="go('remove')"
      >
        내보내기
      </MenuRow>
      <MenuRow v-if="isSelf" :icon="leaveIcon" button danger flush @click="openLeave">
        방 나가기
      </MenuRow>
    </div>
  </Sheet>
  <RenameMemberSheet
    v-if="sheet?.step === 'rename' && target"
    :current-name="target.name"
    :self="isSelf"
    :taken-names="takenNames"
    :busy="sending"
    @save="rename"
    @close="close()"
  />
  <ConfirmSheet
    v-if="sheet?.step === 'remove' && target"
    :title="`${target.name} 님을 내보낼까요?`"
    :body="removeBody"
    confirm-label="내보내기"
    danger
    :busy="sending"
    @confirm="remove"
    @cancel="close()"
  />
  <LeaveTripSheet
    v-if="leaving && home"
    :destination="home.trip.destination"
    :item-count="myItemCount"
    :last="home.members.length === 1"
    :candidates="nextHostCandidates"
    :busy="sending"
    @confirm="leave"
    @cancel="closeLeave"
  />
</template>
