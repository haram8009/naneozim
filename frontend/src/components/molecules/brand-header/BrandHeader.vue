<script setup lang="ts">
import brandMark from '@/assets/brand-mark.svg'
import Tag from '@/components/atoms/tag/Tag.vue'

/** 방에 들어가기 전 화면(소개·접속 오류·초대 미리보기)의 머리글. 베타 동안 BETA를 붙인다(log 12/22). */
</script>

<template>
  <header class="sticky top-0 z-10 flex h-14 shrink-0 items-center gap-2 bg-paper px-5">
    <p class="flex items-center gap-2 text-20 font-bold text-ink">
      <img :src="brandMark" alt="" width="28" height="28" />
      나너짐
    </p>
    <Tag>BETA</Tag>
  </header>
</template>
