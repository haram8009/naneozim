<script setup lang="ts">
import { trackBeta } from '@/utils/betaEvents'
import { computed, ref, watch } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'
import { ApiError, api, call } from '@/api/client'
import type { components } from '@/api/schema'
import chevronRight from '@/assets/icons/chevron-right.svg'
import AppIcon from '@/components/atoms/app-icon/AppIcon.vue'
import MemberChip from '@/components/organisms/member-chip/MemberChip.vue'
import { Button } from '@/components/atoms/button'
import { Field, FieldHint, FieldInput, FieldLabel } from '@/components/molecules/field'
import { useStayed } from '@/composables/useStayed'
import { goToLogin } from '@/router/goToLogin'
import { useToastStore } from '@/stores/useToastStore'

/**
 * 이름 입력 · 처음(Figma 1122:5444)과 중복 오류(1122:6435). 카카오 로그인 뒤 여기로 돌아온다(S3).
 * 카카오 이름은 채우지 않는다. 이미 참여한 사람의 이름을 보여 주고, 같은 이름은 보내기 전에 막는다.
 * 로그인하지 않고 왔으면(로그인 취소) 카카오로 다시 보내지 않고 미리보기로 돌려보낸다(NT10).
 * 이미 참여했거나 가득 찼거나 열 수 없는 링크면 미리보기로 보내 그 화면이 알맞게 보이게 한다.
 */
const NAME_MAX = 10
/**
 * 보내기 전 검사와 서버 409가 같은 칸 문구를 쓴다. Figma 1122:6435·S3 문구 그대로이고,
 * 서버 message('이미 쓰고 있는 이름이에요.')와는 마침표만 다르다.
 */
const DUPLICATE = '이미 쓰고 있는 이름이에요'

const route = useRoute()
const router = useRouter()
const toast = useToastStore()
const trackStay = useStayed()
const token = computed(() => String(route.params.token))

const destination = ref<string | null>(null)
const memberNames = ref<string[]>([])
/** 서버가 중복이라고 돌려준 이름. 멤버를 다시 불러오지 못해도 막는다. */
const rejected = ref(new Set<string>())
const name = ref('')
const sending = ref(false)

const trimmed = computed(() => name.value.trim())
const duplicate = computed(
  () => memberNames.value.includes(trimmed.value) || rejected.value.has(trimmed.value),
)
/** 앞뒤 공백을 지운 1~10자(S3). maxlength를 넘겨 들어오는 입력기도 있어 길이를 다시 본다. */
const canJoin = computed(
  () =>
    trimmed.value !== '' && trimmed.value.length <= NAME_MAX && !duplicate.value && !sending.value,
)

/** 이미 참여한 방. 여행방 홈을 열지 못해 이 화면에 남으면, 다시 눌렀을 때 바로 그 방으로 간다(#744). */
const joined = ref<string | null>(null)
/** 홈이 참여 직후 개인 짐 시트를 띄운다(AI·T, log 12/21). 열지 못한 것은 App이 알린다(#730). */
const goHome = (tripId: string) =>
  router
    .replace({ name: 'trip-home', params: { tripId }, state: { pickInitialItems: true } })
    .catch(() => undefined)

function backToPreview() {
  return router.replace({ name: 'invite-preview', params: { token: token.value } })
}

/** 멤버 이름 응답. 이미 참여했거나 가득 찼으면 다른 화면으로 보내고 false. */
async function applyMembers(found: components['schemas']['InviteMembersResponse']) {
  if (found.joinedTripId !== null) {
    await router.replace({ name: 'trip-home', params: { tripId: found.joinedTripId } })
    return false
  }
  if (found.full) {
    await backToPreview()
    return false
  }
  memberNames.value = found.memberNames
  return true
}

function getMembers(current: string) {
  return call(api.GET('/invites/{token}/members', { params: { path: { token: current } } }))
}

/** 열 수 없는 링크이거나 로그인하지 않았으면 미리보기로, 그 밖에는 서버 문구를 띄운다. */
function handleLoadError(error: unknown) {
  if (!(error instanceof ApiError)) throw error
  if (error.code === 'UNAUTHENTICATED' || error.code === 'INVITE_NOT_FOUND') {
    return void backToPreview()
  }
  toast.show(error.message)
}

/**
 * 미리보기(제목의 목적지)를 먼저, 그다음 멤버 이름을 부른다. 멤버 이름 응답에는 목적지가 없다.
 * 차례로 불러 한쪽이 실패한 뒤 다른 쪽이 화면을 옮기는 일이 없게 한다. 링크가 바뀌면 늦은 응답은 버린다.
 */
async function load(
  current: string,
  _old: string | undefined,
  onCleanup: (fn: () => void) => void,
) {
  let stale = false
  onCleanup(() => (stale = true))
  destination.value = null
  joined.value = null
  try {
    const preview = await call(
      api.GET('/invites/{token}', { params: { path: { token: current } } }),
    )
    if (stale) return
    const found = await getMembers(current)
    if (stale || !(await applyMembers(found))) return
    destination.value = preview.destination
  } catch (error) {
    if (!stale) handleLoadError(error)
  }
}

watch(token, load, { immediate: true })

/** 한글 조합 중 Enter는 마지막 글자가 아직 칸 값에 없으니 보내지 않는다. */
function submitOnEnter(event: KeyboardEvent) {
  if (event.isComposing) return
  void join()
}

async function join() {
  if (joined.value) return goHome(joined.value)
  if (!canJoin.value) return
  const sent = trimmed.value
  const current = token.value
  const stayed = trackStay()
  sending.value = true
  try {
    const { tripId, betaCohort } = await call(
      api.POST('/invites/{token}/join', {
        params: { path: { token: current } },
        body: { name: sent },
      }),
    )
    joined.value = tripId
    trackBeta({ name: 'join_saved', cohort: betaCohort })
    await goHome(tripId)
  } catch (error) {
    if (!(error instanceof ApiError)) throw error
    if (error.code === 'UNAUTHENTICATED') {
      goToLogin(route.fullPath)
    } else if (!stayed()) {
      // 응답 전에 떠났으면 지금 화면을 옮기지 않고 알리기만 한다. 참여에 성공했을 때만 그 방으로 옮긴다.
      toast.show(error.message)
    } else if (error.code === 'MEMBER_NAME_DUPLICATE') {
      rejected.value = new Set(rejected.value).add(sent)
      // 중복 문구는 그대로 두고 참여한 사람을 다시 부른다.
      await getMembers(current).then(
        (found) => (stayed() ? applyMembers(found) : undefined),
        (reason) => (stayed() ? handleLoadError(reason) : undefined),
      )
    } else if (error.code === 'TRIP_FULL' || error.code === 'INVITE_NOT_FOUND') {
      await backToPreview()
    } else {
      toast.show(error.message)
    }
  } finally {
    sending.value = false
  }
}
</script>

<template>
  <div class="flex min-h-dvh flex-col">
    <header class="sticky top-0 z-10 flex h-14 shrink-0 items-center bg-paper px-2">
      <RouterLink
        :to="{ name: 'invite-preview', params: { token } }"
        aria-label="뒤로"
        class="flex size-11 items-center justify-center text-ink"
      >
        <AppIcon :src="chevronRight" class="size-6 rotate-180" />
      </RouterLink>
    </header>
    <template v-if="destination">
      <main class="flex flex-1 flex-col gap-3.5 px-5 pt-1.5 pb-6">
        <h1 class="pb-2 text-26 font-bold text-ink">
          {{ destination }} 여행에서<br />뭐라고 부를까요?
        </h1>
        <Field>
          <FieldLabel>이름</FieldLabel>
          <FieldInput
            v-model="name"
            :maxlength="NAME_MAX"
            autocomplete="off"
            placeholder="예: 준호"
            :aria-invalid="duplicate"
            :unit="`${trimmed.length}/${NAME_MAX}`"
            @keydown.enter="submitOnEnter"
          />
          <FieldHint :error="duplicate" aria-live="polite">
            {{ duplicate ? DUPLICATE : '1~10자로 입력해 주세요.' }}
          </FieldHint>
        </Field>
        <section v-if="memberNames.length" class="flex flex-col gap-2 pt-4">
          <h2 class="text-14 text-muted">이미 참여한 사람</h2>
          <ul class="flex flex-wrap gap-2">
            <li v-for="(member, index) in memberNames" :key="member">
              <MemberChip :name="member" :color-index="index" />
            </li>
          </ul>
        </section>
      </main>
      <footer class="sticky bottom-0 bg-paper px-5 pt-3 pb-safe-7">
        <Button class="w-full" :disabled="!joined && !canJoin" @click="join">참여 완료</Button>
      </footer>
    </template>
  </div>
</template>
