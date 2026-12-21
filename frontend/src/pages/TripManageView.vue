<script setup lang="ts">
import { computed, nextTick, ref } from 'vue'
import { useRoute } from 'vue-router'
import { ApiError, api, call } from '@/api/client'
import type { components } from '@/api/schema'
import bagIcon from '@/assets/icons/bag.svg'
import editIcon from '@/assets/icons/edit.svg'
import userIcon from '@/assets/icons/user.svg'
import userRemoveIcon from '@/assets/icons/user-remove.svg'
import Tag from '@/components/atoms/tag/Tag.vue'
import ConfirmSheet from '@/components/molecules/confirm-sheet/ConfirmSheet.vue'
import MenuRow from '@/components/molecules/menu-row/MenuRow.vue'
import PageHeader from '@/components/molecules/page-header/PageHeader.vue'
import { Sheet, SheetTitle } from '@/components/molecules/sheet'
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
 * 여행 정보 수정·내 여행·계정 설정은 아직 화면이 없어 준비 중 화면으로 간다(이슈 #253 '미룸').
 */
/** 한 여행방에 들어올 수 있는 사람 수(S2). */
const MEMBER_LIMIT = 6
/** 권한이 바뀌었거나(방장이 넘어감) 그 멤버가 이미 나갔다. 서버 문구를 띄우고 최신 홈을 다시 부른다. */
const RELOAD_ON: ReadonlySet<string> = new Set(['FORBIDDEN', 'NOT_FOUND'])

const route = useRoute()
const toast = useToastStore()
const handleError = useTripErrorHandler()
const tripId = computed(() => Number(route.params.tripId))
const { home, reload } = useTripHome(tripId, { poll: true })

const me = computed(() => home.value?.me)

function canOpen(member: Member) {
  return me.value?.isHost === true || member.memberId === me.value?.memberId
}

/** 열린 시트. 'menu'는 멤버 할 일, 'rename'은 이름 고치기, 'remove'는 내보내기 확인. */
const sheet = ref<{ step: 'menu' | 'rename' | 'remove'; member: Member } | null>(null)
const sending = ref(false)
/** 서버가 이미 쓰는 이름이라고 돌려준 이름. 다시 불러오기 전에도 같은 이름을 막는다. */
const rejected = ref<string[]>([])

const isSelf = computed(() => sheet.value?.member.memberId === me.value?.memberId)
const takenNames = computed(() => [
  ...(home.value?.members ?? [])
    .filter((m) => m.memberId !== sheet.value?.member.memberId)
    .map((m) => m.name),
  ...rejected.value,
])

const removeBody = computed(() => {
  const member = sheet.value?.member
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

/** 닫고 그 멤버 줄로 포커스를 돌려준다. 다시 불러와 줄이 새로 그려지거나 없어질 수 있어 다시 찾는다. */
async function close(reloading?: Promise<void>) {
  const id = sheet.value?.member.memberId
  sheet.value = null
  await reloading
  await nextTick()
  document.querySelector<HTMLElement>(`[data-member-row="${id}"]`)?.focus()
}

/**
 * 요청을 보내고, 끝나면 토스트와 함께 닫고 다시 불러온다. 권한·멤버가 바뀌었으면 서버 문구로 같은 일을 한다.
 * 이미 쓰는 이름(409)은 시트를 두고 그 이름을 막는다. 고칠 수 있는 입력 오류(400)도 시트를 둔다.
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
    // 그 밖에는 닫아 토스트가 시트 아래에 깔리지 않게 한다.
    if (error.code !== 'INVALID_INPUT') void close()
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
  const member = sheet.value?.member
  if (!member) return
  const params = { path: { tripId: tripId.value, memberId: member.memberId } }
  void send(
    () => call(api.DELETE('/trips/{tripId}/members/{memberId}', { params })),
    `${member.name} 님을 내보냈어요.`,
  )
}

function soon(section: 'trip' | 'trips' | 'account') {
  return { name: 'trip-coming-soon', params: { tripId: tripId.value, section } }
}
</script>

<template>
  <div :inert="sheet !== null">
    <PageHeader title="여행방 관리" :back="{ name: 'trip-home', params: { tripId } }" />
    <main v-if="home && me" class="pb-6">
      <h2 class="px-5 pt-5 pb-1.5 text-14 font-bold text-muted">여행</h2>
      <MenuRow v-if="me.isHost" :icon="editIcon" :to="soon('trip')" chevron>여행 정보 수정</MenuRow>
      <MenuRow v-else :icon="editIcon" disabled>
        여행 정보 수정
        <template #trailing><span class="text-14 text-muted">방장만</span></template>
      </MenuRow>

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

      <div class="h-2 bg-surface" />
      <MenuRow :icon="bagIcon" :to="soon('trips')" chevron>내 여행</MenuRow>
      <MenuRow :icon="userIcon" :to="soon('account')" chevron>계정 설정</MenuRow>
    </main>
  </div>

  <Sheet v-if="sheet?.step === 'menu'" @close="close()">
    <div class="flex items-center gap-2.5">
      <MemberAvatar
        :name="sheet.member.name"
        :color-index="home?.members.indexOf(sheet.member) ?? 0"
        size="lg"
      />
      <SheetTitle>{{ sheet.member.name }}{{ isSelf ? ' (나)' : '' }}</SheetTitle>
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
    </div>
  </Sheet>
  <RenameMemberSheet
    v-if="sheet?.step === 'rename'"
    :current-name="sheet.member.name"
    :self="isSelf"
    :taken-names="takenNames"
    :busy="sending"
    @save="rename"
    @close="close()"
  />
  <ConfirmSheet
    v-if="sheet?.step === 'remove'"
    :title="`${sheet.member.name} 님을 내보낼까요?`"
    :body="removeBody"
    confirm-label="내보내기"
    danger
    :busy="sending"
    @confirm="remove"
    @cancel="close()"
  />
</template>
