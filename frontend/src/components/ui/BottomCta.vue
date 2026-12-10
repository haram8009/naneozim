<script setup lang="ts">
/**
 * Figma Layout/Bottom CTA(91:7421) {button | button+caption | two-buttons}. 화면 아래에 붙고
 * 위 12·옆 20·아래 28(+safe area)을 띄운다. 버튼이 둘이면 10 간격으로 폭을 나눈다.
 * 안내 글은 단계 A 14 muted(Figma `[확정]` 화면 1122:8205). 바닥글 랜드마크가 화면마다 생기지 않게 div로 둔다.
 */
defineProps<{ caption?: string }>()
</script>

<template>
  <div class="sticky bottom-0 flex flex-col gap-2.5 bg-paper px-5 pt-3 pb-safe-7">
    <div class="flex gap-2.5">
      <slot />
    </div>
    <p v-if="caption" class="text-center text-14 text-muted">{{ caption }}</p>
  </div>
</template>
