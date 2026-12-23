<script setup lang="ts">
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import checkCircle from '@/assets/icons/check-circle.svg'
import moreVertical from '@/assets/icons/more-vertical.svg'
import plusSquare from '@/assets/icons/plus-square.svg'
import shareIos from '@/assets/icons/share-ios.svg'
import AppIcon from '@/components/atoms/app-icon/AppIcon.vue'
import { Button } from '@/components/atoms/button'
import PageHeader from '@/components/molecules/page-header/PageHeader.vue'
import { useBackTo } from '@/composables/useBackTo'
import { installPlatform } from '@/composables/useInstallGuide'

/**
 * 홈 화면에 추가하는 방법(Figma 08 iPhone 1471:58108, 09 Android 1471:58147, #348).
 * 기기에 맞는 순서만 보이고, 컴퓨터처럼 어느 쪽도 아니면 둘 다 보인다. 서버에서 받는 것은 없다.
 */
interface Guide {
  title: string
  steps: { icon: string; text: string; hint?: string }[]
}
/** iOS 26은 버튼이 메뉴 안에 숨어 있고 탭 배치마다 다르다. 버전을 가리지 않고 안 보일 때 할 일을 `hint`로 적는다(#731). */
const SAFARI: Guide = {
  title: 'Safari에서 추가하기',
  steps: [
    {
      icon: shareIos,
      text: '공유 버튼을 눌러요',
      hint: '안 보이면 주소창 옆 점 세 개(⋯)를 눌러요.',
    },
    {
      icon: plusSquare,
      text: '홈 화면에 추가를 선택해요',
      hint: "안 보이면 아래로 내리거나 '더 보기'를 눌러요.",
    },
    { icon: checkCircle, text: '추가를 눌러요' },
  ],
}
const CHROME: Guide = {
  title: 'Chrome에서 추가하기',
  steps: [
    { icon: moreVertical, text: '오른쪽 위 메뉴를 눌러요' },
    { icon: plusSquare, text: '홈 화면에 추가를 선택해요' },
    { icon: checkCircle, text: '설치를 눌러요' },
  ],
}
const platform = installPlatform()
const guides = platform === 'ios' ? [SAFARI] : platform === 'android' ? [CHROME] : [SAFARI, CHROME]

const route = useRoute()
const router = useRouter()
const backTo = useBackTo()
const params = computed(() => ({ tripId: String(route.params.tripId) }))

function back() {
  if (!route.params.tripId) return backTo({ name: 'intro' })
  if (router.options.history.state.back) router.back()
  else void router.replace({ name: 'trip-guide', params: params.value })
}
</script>

<template>
  <div class="flex min-h-dvh flex-col">
    <PageHeader title="홈 화면에 추가" center @back="back" />
    <main class="flex flex-1 flex-col gap-10 px-5 pt-7 pb-6">
      <section v-for="guide in guides" :key="guide.title">
        <h2 class="text-20 font-bold text-ink">{{ guide.title }}</h2>
        <p class="pt-3 text-14 break-keep text-muted">설치하지 않아도 여행방을 이용할 수 있어요.</p>
        <ol class="pt-5">
          <li
            v-for="(step, index) in guide.steps"
            :key="step.text"
            class="flex items-center gap-4.5"
          >
            <AppIcon :src="step.icon" class="size-6.5 text-brand" />
            <div
              class="flex min-h-23 flex-1 flex-col justify-center gap-1 border-b border-line py-4"
            >
              <span class="text-14 text-muted">{{ index + 1 }}단계</span>
              <span class="text-16 font-bold text-ink">{{ step.text }}</span>
              <span v-if="step.hint" class="text-14 break-keep text-muted">{{ step.hint }}</span>
            </div>
          </li>
        </ol>
      </section>
    </main>
    <footer class="sticky bottom-0 bg-paper px-5 pt-3 pb-safe-7">
      <Button v-if="!route.params.tripId" class="w-full" @click="back">소개로 돌아가기</Button>
      <Button v-else class="w-full" @click="backTo({ name: 'trip-home', params })"
        >여행방으로</Button
      >
    </footer>
  </div>
</template>
