<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'
import { ApiError, api, call } from '@/api/client'
import type { components } from '@/api/schema'
import brandMark from '@/assets/brand-mark.svg'
import TripHero from '@/components/TripHero.vue'
import { Button } from '@/components/ui/button'
import { useToastStore } from '@/stores/useToastStore'
import { daysUntil, todayInSeoul } from '@/utils/calendar'

/**
 * 초대 미리보기(Figma 1122:6316), 인원 마감(1122:6368), 열 수 없는 링크(1122:6420).
 * 로그인 없이 열리고 목적지·날짜만 보인다(S3). 이미 참여한 방이면 그 방 홈으로 보낸다(NT12).
 * 불러오는 동안은 비워 둔다.
 */
const route = useRoute()
const router = useRouter()
const toast = useToastStore()
const token = computed(() => String(route.params.token))

const preview = ref<components['schemas']['InvitePreviewResponse'] | null>(null)
/**
 * 없는 토큰·폐기된 토큰·닫힌 여행방. API는 셋을 구분하지 않는다(S2).
 * 문구는 Figma 1122:6420대로 제목과 본문 두 줄로 나눠 화면에 적는다(서버 message와 같은 문장).
 */
const closed = ref(false)

const trip = computed(
  () =>
    preview.value && {
      ...preview.value,
      dDay: daysUntil(preview.value.startDate, todayInSeoul()),
    },
)

/** 다른 초대 링크로 옮기면 앞 링크의 늦은 응답은 버린다. */
async function load(
  current: string,
  _old: string | undefined,
  onCleanup: (fn: () => void) => void,
) {
  let stale = false
  onCleanup(() => (stale = true))
  preview.value = null
  closed.value = false
  try {
    const found = await call(api.GET('/invites/{token}', { params: { path: { token: current } } }))
    if (stale) return
    if (found.joinedTripId !== null) {
      await router.replace({
        name: 'trip-home',
        params: { tripId: String(found.joinedTripId) },
      })
      return
    }
    preview.value = found
  } catch (error) {
    if (stale) return
    if (!(error instanceof ApiError)) throw error
    if (error.code === 'INVITE_NOT_FOUND') closed.value = true
    else toast.show(error.message)
  }
}

watch(token, load, { immediate: true })
</script>

<template>
  <div class="flex min-h-dvh flex-col">
    <header class="flex h-14 shrink-0 items-center px-5">
      <p class="flex items-center gap-2 text-20 font-bold text-ink">
        <img :src="brandMark" alt="" width="28" height="28" />
        나너짐
      </p>
    </header>
    <template v-if="closed">
      <main class="flex flex-1 flex-col gap-3.5 px-5 pt-1.5 pb-6">
        <h1 class="text-26 font-bold text-ink">열 수 없는 초대 링크예요</h1>
        <p class="pt-2 text-16 text-ink-2">방장에게 새 링크를 요청하세요.</p>
      </main>
      <footer class="sticky bottom-0 bg-paper px-5 pt-3 pb-safe-7">
        <Button class="w-full" @click="router.push({ name: 'trip-create' })">
          메인 화면으로 가기
        </Button>
      </footer>
    </template>
    <template v-else-if="preview && trip">
      <main class="flex flex-1 flex-col gap-3.5 px-5 pt-1.5 pb-6">
        <h1 class="text-26 font-bold text-ink">여행방에 초대받았어요</h1>
        <TripHero :trip="trip" shape="square" />
        <p v-if="preview.full" class="flex flex-col pt-2 text-16 text-ink-2">
          <strong class="text-20 font-bold text-ink">인원이 가득 찼어요</strong>
          한 여행방에는 6명까지 참여할 수 있어요.
        </p>
      </main>
      <footer class="sticky bottom-0 flex flex-col gap-2.5 bg-paper px-5 pt-3 pb-safe-7">
        <Button class="w-full" :disabled="preview.full">여행 참여</Button>
        <p v-if="!preview.full" class="text-14 text-muted">
          카카오 로그인 후 이름을 정해요 ·
          <!-- 글자 줄은 그대로 두고 위아래로 누르는 영역만 44px까지 넓힌다 -->
          <RouterLink :to="{ name: 'privacy' }" class="-my-3 inline-block py-3 underline">
            개인정보 처리방침
          </RouterLink>
        </p>
      </footer>
    </template>
  </div>
</template>
