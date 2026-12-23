<script setup lang="ts">
import { useLoginHelp } from '@/composables/useLoginHelp'
import LoginHelp from '@/components/organisms/login-help/LoginHelp.vue'
import { computed } from 'vue'
import { RouterLink, useRoute } from 'vue-router'
import artwork from '@/assets/trip-artwork.svg'
import { Button, buttonVariants } from '@/components/atoms/button'
import BrandHeader from '@/components/molecules/brand-header/BrandHeader.vue'
import PageHeader from '@/components/molecules/page-header/PageHeader.vue'
import PrivacyLink from '@/components/molecules/privacy-link/PrivacyLink.vue'
import { useBackTo } from '@/composables/useBackTo'
import { isStandalone } from '@/composables/useInstallGuide'
import { goToLogin } from '@/router/goToLogin'

/**
 * 첫 방문 소개(시안 docs/design/prototypes/beta-entry.html A안, log 12/22).
 * 여행방을 만들 때 카카오로 가입하므로 처음 온 사람에게는 처리방침 동의를 함께 알린다.
 * 로그인하지 않고 사이트 주소를 열면 보인다.
 * 홈 화면에서 열었는데 로그인이 없으면(iOS는 Safari의 로그인을 이어받지 못할 수 있다) '로그인'을 함께 둔다.
 * 로그인하면 입구가 마지막으로 연 여행방으로 보낸다(log 12/13 '후속 로그인 진입').
 * 여행방 안에서는 서비스 안내의 '나너짐 소개'로 연다. 같은 소개만 보이고 만들기와 동의 문구는 없다(#496).
 */
const route = useRoute()
const backTo = useBackTo()
const tripId = computed(() => route.params.tripId)
const guest = !tripId.value && useLoginHelp()
</script>

<template>
  <div class="flex min-h-dvh flex-col">
    <PageHeader
      v-if="tripId"
      title="나너짐 소개"
      center
      @back="backTo({ name: 'trip-guide', params: { tripId } })"
    />
    <BrandHeader v-else />
    <main class="flex flex-1 flex-col gap-3.5 px-5 pt-1.5 pb-6">
      <component :is="tripId ? 'h2' : 'h1'" class="text-26 font-bold text-ink">
        여행 짐, 누가 뭘 챙길까요?
      </component>
      <p class="break-keep text-16 text-ink-2">
        친구를 여행방에 초대하고 함께 쓸 짐을 나눠 챙겨요.
      </p>
      <img :src="artwork" alt="" class="h-42 w-full rounded-md object-cover" />
    </main>
    <footer
      v-if="!tripId"
      class="sticky bottom-0 flex flex-col gap-2.5 bg-paper px-5 pt-3 pb-safe-7"
    >
      <RouterLink
        :to="{ name: 'trip-create' }"
        :class="buttonVariants()"
        class="flex items-center justify-center"
      >
        여행방 만들기
      </RouterLink>
      <Button v-if="isStandalone()" variant="secondary" @click="goToLogin('/')">로그인</Button>
      <LoginHelp v-if="guest" />
      <p class="text-center text-14 break-keep text-muted">
        시작하면 <PrivacyLink />에 동의하는 것으로 봐요.
      </p>
    </footer>
  </div>
</template>
