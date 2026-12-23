<script setup lang="ts">
import { stopBetaEverywhere } from '@/utils/betaEvents'
import { computed, nextTick, onBeforeUnmount, onMounted, ref, useTemplateRef, watch } from 'vue'
import { onBeforeRouteLeave, useRoute, useRouter } from 'vue-router'
import { ApiError, api, call } from '@/api/client'
import { Button } from '@/components/atoms/button'
import Checkbox from '@/components/atoms/checkbox/Checkbox.vue'
import PageHeader from '@/components/molecules/page-header/PageHeader.vue'
import { useMyTrips } from '@/composables/useMyTrips'
import { goToLogin } from '@/router/goToLogin'

/**
 * 회원 탈퇴 확인(Figma 1441:8233, #472). 내 계정의 '회원 탈퇴'로 연다. 해당하는 영향만 줄로 보이고,
 * 되돌릴 수 없다고 체크해야 보낼 수 있다. 실패하면 완료로 보이지 않고 다시 시도하게 한다.
 * 보낸 뒤에는 앱이 실패했다고 답할 때까지 여행방을 다시 부르지 않는다. 탈퇴된 뒤의 401이 이 화면을 로그인으로 보내지 않게 하려는 것이다.
 */
const route = useRoute()
const router = useRouter()

const confirmed = ref(false)
const sending = ref(false)
/** 실패 안내. 앱이 답했으면 그 문구, 답을 받지 못했으면 Figma 1441:8534의 문구. */
const failure = ref<string | null>(null)
const sent = ref(false)
/** 앞 요청의 답을 서버에서 받지 못했다. 이미 탈퇴됐을 수 있어, 이때의 401만 완료로 본다(NT120). */
let lostAnswer = false

const { trips } = useMyTrips({ paused: () => sent.value })

const rows = computed(() => {
  if (!trips.value) return []
  const names = (list: typeof trips.value) =>
    list.map(({ trip }) => trip.tripName ?? trip.destination).join(', ')
  const handedOver = trips.value.filter((t) => t.isHost && t.memberCount > 1)
  const closed = trips.value.filter((t) => t.memberCount === 1)
  const inTrips = trips.value.length > 0
  return [
    inTrips
      ? {
          title: `여행방 ${trips.value.length}곳에서 나가요`,
          lines: ['내 짐 기록과 보낸 의견을 모두 지워요.'],
        }
      : {
          title: '계정과 보낸 의견을 지워요',
          lines: ['로그인한 모든 기기에서 바로 로그아웃돼요.'],
        },
    handedOver.length > 0 && {
      title: `${names(handedOver)} 여행방의 방장이 바뀌어요`,
      lines: ['남은 멤버 중 한 명이 방장이 돼요.', '직접 고르려면 먼저 방장을 넘겨 주세요.'],
    },
    closed.length > 0 && {
      title: `${names(closed)} 여행방이 닫혀요`,
      lines: ['나만 남아 있어서 더는 열 수 없어요.'],
    },
    {
      title: '함께 쓴 지출은 남아요',
      lines: inTrips
        ? [
            "금액은 그대로이고 이름은 '탈퇴한 멤버'로 보여요.",
            '탈퇴하면 정산을 볼 수 없으니 먼저 확인해 주세요.',
          ]
        : ['나간 여행방에서도 금액은 그대로이고', "이름은 '탈퇴한 멤버'로 보여요."],
    },
    {
      title: '직접 쓴 이름은 남을 수 있어요',
      lines: ['공용 짐이나 지출 제목에 적은 이름은 지워지지 않아요.'],
    },
    {
      title: '다시 가입해도 이어지지 않아요',
      lines: ['같은 카카오 계정으로 가입해도 새로 시작해요.'],
    },
  ].filter((row) => row !== false)
})

/** 작은 화면에서 아래에 줄이 더 있으면 고정 영역 위를 흐리게 해 알린다(figma-map '작은 화면'). */
const hasMore = ref(false)
function measure() {
  const { scrollHeight, clientHeight, scrollTop } = document.documentElement
  hasMore.value = scrollHeight - clientHeight - scrollTop > 1
}
onMounted(() => {
  window.addEventListener('scroll', measure, { passive: true })
  window.addEventListener('resize', measure)
})
onBeforeUnmount(() => {
  window.removeEventListener('scroll', measure)
  window.removeEventListener('resize', measure)
})
watch([rows, failure], measure, { flush: 'post' })

/** 온 내 계정으로 돌아간다. 주소로 바로 열었으면 방에 묶이지 않은 내 계정으로 간다. */
function back() {
  if (router.options.history.state.back) router.back()
  else void router.replace({ name: 'account' })
}

// 보낸 뒤 결과를 보지 못한 채 떠나지 않게 한다.
onBeforeRouteLeave(() => !sending.value)

const actions = useTemplateRef<HTMLElement>('actions')

async function withdraw() {
  if (sending.value || !confirmed.value || !trips.value) return
  sending.value = true
  sent.value = true
  failure.value = null
  try {
    await call(api.DELETE('/me'))
  } catch (error) {
    const loggedOut = error instanceof ApiError && error.code === 'UNAUTHENTICATED'
    if (!loggedOut || !lostAnswer) {
      sending.value = false
      if (!(error instanceof ApiError)) throw error
      if (loggedOut) return goToLogin(route.fullPath)
      // 0은 연결이 끊긴 것, 502 이상은 앱이 아니라 중간 서버의 답이다.
      const lost = error.status === 0 || error.status >= 502
      if (lost) lostAnswer = true
      else if (!lostAnswer) sent.value = false
      failure.value = lost ? '탈퇴하지 못했어요. 잠시 뒤 다시 시도해 주세요.' : error.message
      await nextTick()
      actions.value?.querySelector<HTMLElement>('[data-withdraw]')?.focus()
      return
    }
  }
  stopBetaEverywhere()
  // 만들기 초안과 방별 방장 정보처럼 이 브라우저에 남은 것도 지운다.
  try {
    window.sessionStorage.clear()
    window.localStorage.clear()
  } catch {
    // 저장소를 막은 브라우저에는 지울 것도 없다.
  }
  sending.value = false
  await router.replace({ name: 'withdrawn' })
}
</script>

<template>
  <div class="flex min-h-dvh flex-col">
    <PageHeader title="회원 탈퇴" center @back="back" />
    <main class="flex-1 px-5 pt-1.5 pb-6 break-keep">
      <h2 class="text-26 font-bold text-ink">정말 탈퇴할까요?</h2>
      <ul class="mt-2">
        <li v-for="row in rows" :key="row.title" class="border-b border-line py-3 last:border-b-0">
          <h3 class="text-16 font-bold wrap-anywhere text-ink">{{ row.title }}</h3>
          <p v-for="line in row.lines" :key="line" class="text-14 text-muted first-of-type:mt-0.5">
            {{ line }}
          </p>
        </li>
      </ul>
    </main>
    <footer class="sticky bottom-0 bg-paper px-5 pt-3 pb-safe-7">
      <div
        v-if="hasMore"
        aria-hidden="true"
        class="pointer-events-none absolute inset-x-0 bottom-full h-10 border-b border-line bg-linear-to-t from-paper to-transparent"
      />
      <label
        class="flex min-h-14 items-center gap-3 text-16 text-ink"
        :class="trips ? 'cursor-pointer' : 'opacity-50'"
      >
        <input
          v-model="confirmed"
          type="checkbox"
          class="peer sr-only"
          :disabled="!trips || sending"
        />
        <Checkbox
          :checked="confirmed"
          class="peer-focus-visible:outline-2 peer-focus-visible:outline-offset-2 peer-focus-visible:outline-brand"
        />
        되돌릴 수 없다는 것을 확인했어요
      </label>
      <p v-if="failure" role="alert" class="mt-1.5 text-14 text-danger">
        {{ failure }}
      </p>
      <div ref="actions" class="mt-1.5 flex gap-2.5">
        <Button variant="secondary" class="flex-1" :disabled="sending" @click="back">취소</Button>
        <Button
          variant="danger"
          class="flex-1"
          data-withdraw
          :disabled="!confirmed || !trips || sending"
          @click="withdraw"
        >
          {{ sending ? '탈퇴하는 중…' : failure ? '다시 시도' : '탈퇴하기' }}
        </Button>
      </div>
    </footer>
  </div>
</template>
