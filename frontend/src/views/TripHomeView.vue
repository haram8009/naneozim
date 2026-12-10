<script setup lang="ts">
import brandMark from '@/assets/brand-mark.svg'
</script>

<!-- 여행방 홈(Figma 1127:6040). 앱 바만 있다. 여행 카드와 공용 짐 칸은 S5 다음 PR에서 만든다. -->
<template>
  <header class="flex h-14 items-center px-5">
    <p class="flex items-center gap-2 text-20 font-bold text-ink">
      <img :src="brandMark" alt="" width="34" height="22" />
      나너짐
    </p>
  </header>
  <main class="px-5">
    <h1 class="sr-only">여행방 홈</h1>
  </main>
</template>
