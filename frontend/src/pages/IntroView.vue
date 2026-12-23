<script setup lang="ts">
import { computed } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'
import artwork from '@/assets/trip-artwork.svg'
import { Button, buttonVariants } from '@/components/atoms/button'
import BrandHeader from '@/components/molecules/brand-header/BrandHeader.vue'
import PrivacyLink from '@/components/molecules/privacy-link/PrivacyLink.vue'

/**
 * 첫 방문 소개(시안 docs/design/prototypes/beta-entry.html A안, log 12/22).
 * 여행방을 만들 때 카카오로 가입하므로 처음 온 사람에게는 처리방침 동의를 함께 알린다(내 정보에서 열면 링크만).
 * 로그인하지 않고 사이트 주소를 열면 보인다. 내 정보의 '서비스 안내'에서도 같은 화면을 열고 내 정보로 돌아간다.
 */
const route = useRoute()
const router = useRouter()
const tripId = computed(() => route.params.tripId)

/** 내 정보에서 왔으면 기록을 쌓지 않고 뒤로 간다. 안내 주소를 바로 열었으면 내 정보로 바꿔 연다. */
function backToMyInfo() {
  const myInfo = { name: 'my-info', params: { tripId: tripId.value } }
  if (router.options.history.state.back === router.resolve(myInfo).fullPath) router.back()
  else void router.replace(myInfo)
}
</script>

<template>
  <div class="flex min-h-dvh flex-col">
    <BrandHeader />
    <main class="flex flex-1 flex-col gap-3.5 px-5 pt-1.5 pb-6">
      <h1 class="text-26 font-bold text-ink">여행 짐, 누가 뭘 챙길까요?</h1>
      <p class="break-keep text-16 text-ink-2">
        친구를 여행방에 초대하고 함께 쓸 짐을 나눠 챙겨요.
      </p>
      <img :src="artwork" alt="" class="h-42 w-full rounded-md object-cover" />
    </main>
    <footer class="sticky bottom-0 flex flex-col gap-2.5 bg-paper px-5 pt-3 pb-safe-7">
      <Button v-if="tripId" @click="backToMyInfo">메뉴로 돌아가기</Button>
      <RouterLink
        v-else
        :to="{ name: 'trip-create' }"
        :class="buttonVariants()"
        class="flex items-center justify-center"
      >
        여행방 만들기
      </RouterLink>
      <p class="text-center text-14 break-keep text-muted">
        <template v-if="tripId"><PrivacyLink /></template>
        <template v-else>시작하면 <PrivacyLink />에 동의하는 것으로 봐요.</template>
      </p>
    </footer>
  </div>
</template>
