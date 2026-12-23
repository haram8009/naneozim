<script setup lang="ts">
import { onMounted, useTemplateRef } from 'vue'
import { useRouter } from 'vue-router'
import { Button } from '@/components/atoms/button'
import BrandHeader from '@/components/molecules/brand-header/BrandHeader.vue'
import PrivacyLink from '@/components/molecules/privacy-link/PrivacyLink.vue'

/** 탈퇴 완료(Figma 1441:8662, #472). 결과 통지를 겸해 처리한 때, 지운 것, 남은 것을 알린다(#502). 탈퇴를 마친 직후에만 열린다(라우터). [처음으로]는 첫 방문 소개로 간다. */
const router = useRouter()

const doneAt = new Intl.DateTimeFormat('ko-KR', {
  timeZone: 'Asia/Seoul',
  dateStyle: 'long',
  timeStyle: 'short',
}).format(new Date())

// 누른 버튼이 사라졌으니 결과를 읽도록 제목으로 포커스를 옮긴다.
const title = useTemplateRef('title')
onMounted(() => title.value?.focus())
</script>

<template>
  <div class="flex min-h-dvh flex-col">
    <BrandHeader />
    <main class="flex flex-1 flex-col gap-3.5 px-5 pt-1.5 pb-6 break-keep">
      <h1 ref="title" tabindex="-1" class="text-26 font-bold text-ink outline-none">탈퇴했어요</h1>
      <p class="text-16 text-ink-2">{{ doneAt }}에 처리했어요. 카카오 연결도 끊었어요.</p>
      <section class="flex flex-col gap-1.5 text-14 text-ink-2">
        <h2 class="text-16 font-bold text-ink">지운 것</h2>
        <p>
          계정과 카카오 사용자 번호, 여행방에서 쓴 이름, 개인 짐, 필수 짐 체크, 수하물, 보낸 의견
        </p>
      </section>
      <section class="flex flex-col gap-1.5 text-14 text-ink-2">
        <h2 class="text-16 font-bold text-ink">남은 것</h2>
        <ul class="flex list-disc flex-col gap-1.5 pl-5">
          <li>함께 쓴 지출과 공용 짐은 '탈퇴한 멤버'의 기록으로 남아요.</li>
          <li>백업과 접속 기록은 처리방침에 적은 기간이 지나면 지워져요.</li>
          <li>다른 기기에서 쓰던 내용은 그 기기에 남아 있을 수 있어요.</li>
        </ul>
      </section>
      <p class="text-14 text-muted">
        이 화면은 다시 열 수 없으니 필요하면 캡처해 두세요. 결과가 다르거나 궁금한 점은
        <a href="mailto:haram8009@gmail.com" class="py-3 underline">haram8009@gmail.com</a>으로 알려
        주세요.
      </p>
    </main>
    <footer class="sticky bottom-0 flex flex-col gap-2.5 bg-paper px-5 pt-3 pb-safe-7">
      <Button @click="router.replace({ name: 'entry' })">처음으로</Button>
      <p class="text-center text-14 text-muted"><PrivacyLink /></p>
    </footer>
  </div>
</template>
