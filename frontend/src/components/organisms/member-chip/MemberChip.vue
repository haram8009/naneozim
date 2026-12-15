<script setup lang="ts">
import MemberAvatar from '@/components/organisms/member-avatar/MemberAvatar.vue'

/**
 * Figma Display/Member chip. 점선 테두리 안에 아바타와 이름.
 * 이름 입력의 '이미 참여한 사람'에 쓴다(Figma 1122:5444).
 */
defineProps<{ name: string; colorIndex: number }>()
</script>

<template>
  <span
    class="flex h-10 items-center gap-1.5 rounded-pill border border-dashed border-line-strong pr-3.5 pl-2 text-16 font-medium text-ink"
  >
    <MemberAvatar :name="name" :color-index="colorIndex" />
    {{ name }}
  </span>
</template>
