<script setup lang="ts">
import { computed } from 'vue'
import { RouterLink, useRoute } from 'vue-router'
import brandMark from '@/assets/brand-mark.svg'
import artwork from '@/assets/trip-artwork.svg'
import { buttonVariants } from '@/components/atoms/button'
import Tag from '@/components/atoms/tag/Tag.vue'
import PrivacyLink from '@/components/molecules/privacy-link/PrivacyLink.vue'

/**
 * 첫 방문 소개(시안 docs/design/prototypes/beta-entry.html A안, log 12/22).
 * 로그인하지 않고 사이트 주소를 열면 보인다. 여행방 관리의 '서비스 안내'에서도 같은 화면을 열고 관리로 돌아간다.
 */
const route = useRoute()
const tripId = computed(() => route.params.tripId)
</script>

<template>
  <div class="flex min-h-dvh flex-col">
    <header class="sticky top-0 z-10 flex h-14 shrink-0 items-center gap-2 bg-paper px-5">
      <p class="flex items-center gap-2 text-20 font-bold text-ink">
        <img :src="brandMark" alt="" width="28" height="28" />
        나너짐
      </p>
      <Tag>BETA</Tag>
    </header>
    <main class="flex flex-1 flex-col gap-3.5 px-5 pt-1.5 pb-6">
      <h1 class="text-26 font-bold text-ink">여행 짐, 누가 뭘 챙길까요?</h1>
      <p class="text-16 text-ink-2">친구를 여행방에 초대하고 함께 쓸 짐을 나눠 챙겨요.</p>
      <img :src="artwork" alt="" class="h-42 w-full rounded-md object-cover" />
    </main>
    <footer class="sticky bottom-0 flex flex-col gap-2.5 bg-paper px-5 pt-3 pb-safe-7">
      <RouterLink
        v-if="tripId"
        :to="{ name: 'trip-manage', params: { tripId } }"
        :class="buttonVariants()"
        class="flex items-center justify-center"
      >
        관리로 돌아가기
      </RouterLink>
      <template v-else>
        <RouterLink
          :to="{ name: 'trip-create' }"
          :class="buttonVariants()"
          class="flex items-center justify-center"
        >
          여행방 만들기
        </RouterLink>
        <p class="text-center"><PrivacyLink /></p>
      </template>
    </footer>
  </div>
</template>
