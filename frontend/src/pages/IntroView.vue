<script setup lang="ts">
import { computed, nextTick, ref, useTemplateRef } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'
import artwork from '@/assets/trip-artwork.svg'
import { Button, buttonVariants } from '@/components/atoms/button'
import BrandHeader from '@/components/molecules/brand-header/BrandHeader.vue'
import MenuRow from '@/components/molecules/menu-row/MenuRow.vue'
import PrivacyLink from '@/components/molecules/privacy-link/PrivacyLink.vue'
import InstallSheet from '@/components/organisms/install-sheet/InstallSheet.vue'
import { installPlatform } from '@/composables/useInstallGuide'
import { useReturnFocus } from '@/composables/useReturnFocus'
import { goToLogin } from '@/router/goToLogin'

/**
 * 첫 방문 소개(시안 docs/design/prototypes/beta-entry.html A안, log 12/22).
 * 여행방을 만들 때 카카오로 가입하므로 처음 온 사람에게는 처리방침 동의를 함께 알린다(내 정보에서 열면 링크만).
 * 로그인하지 않고 사이트 주소를 열면 보인다. 내 정보의 '서비스 안내'에서도 같은 화면을 열고 내 정보로 돌아간다.
 * 서비스 안내에는 설치 방법을 다시 보는 줄을 둔다(#348). 이미 홈 화면에서 열었으면 두지 않는다.
 * 홈 화면에서 열었는데 로그인이 없으면(iOS는 Safari의 로그인을 이어받지 못할 수 있다) '로그인'을 함께 둔다.
 * 로그인하면 입구가 마지막으로 연 여행방으로 보낸다(log 12/13 '후속 로그인 진입').
 */
const route = useRoute()
const router = useRouter()
const tripId = computed(() => route.params.tripId)

const platform = installPlatform()
const installRoute = computed(() => ({
  name: 'install-guide',
  params: { tripId: String(tripId.value) },
}))
const installRow = useTemplateRef<{ $el: HTMLElement }>('install')
if (tripId.value) useReturnFocus(installRow, installRoute.value)
const kakaoSheet = ref(false)
function closeKakaoSheet() {
  kakaoSheet.value = false
  void nextTick(() => installRow.value?.$el.focus())
}

/** 내 정보에서 왔으면 기록을 쌓지 않고 뒤로 간다. 안내 주소를 바로 열었으면 내 정보로 바꿔 연다. */
function backToMyInfo() {
  const myInfo = { name: 'my-info', params: { tripId: tripId.value } }
  if (router.options.history.state.back === router.resolve(myInfo).fullPath) router.back()
  else void router.replace(myInfo)
}
</script>

<template>
  <div class="flex min-h-dvh flex-col" :inert="kakaoSheet">
    <BrandHeader />
    <main class="flex flex-1 flex-col gap-3.5 px-5 pt-1.5 pb-6">
      <h1 class="text-26 font-bold text-ink">여행 짐, 누가 뭘 챙길까요?</h1>
      <p class="break-keep text-16 text-ink-2">
        친구를 여행방에 초대하고 함께 쓸 짐을 나눠 챙겨요.
      </p>
      <img :src="artwork" alt="" class="h-42 w-full rounded-md object-cover" />
      <MenuRow
        v-if="tripId && platform !== 'standalone'"
        ref="install"
        flush
        chevron
        :to="platform === 'kakaotalk' ? undefined : installRoute"
        :button="platform === 'kakaotalk'"
        @click="kakaoSheet = true"
        >홈 화면에 추가</MenuRow
      >
    </main>
    <footer class="sticky bottom-0 flex flex-col gap-2.5 bg-paper px-5 pt-3 pb-safe-7">
      <Button v-if="tripId" @click="backToMyInfo">내 정보로 돌아가기</Button>
      <RouterLink
        v-else
        :to="{ name: 'trip-create' }"
        :class="buttonVariants()"
        class="flex items-center justify-center"
      >
        여행방 만들기
      </RouterLink>
      <Button
        v-if="!tripId && platform === 'standalone'"
        variant="secondary"
        @click="goToLogin('/')"
      >
        로그인
      </Button>
      <p class="text-center text-14 break-keep text-muted">
        <template v-if="tripId"><PrivacyLink /></template>
        <template v-else>시작하면 <PrivacyLink />에 동의하는 것으로 봐요.</template>
      </p>
    </footer>
  </div>
  <InstallSheet v-if="kakaoSheet" :trip-id="String(tripId)" kakaotalk @close="closeKakaoSheet" />
</template>
