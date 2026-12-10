<script setup lang="ts">
/**
 * Figma 아이콘(`src/assets/icons/*.svg`)을 글자색(currentColor)으로 칠한다.
 * SVG를 마스크로 쓰므로 크기는 class(`size-…`), 색은 `text-…`로 정한다.
 */
defineProps<{ src: string }>()
</script>

<template>
  <span
    aria-hidden="true"
    class="inline-block shrink-0 bg-current mask-contain mask-center mask-no-repeat"
    :style="{ maskImage: `url(${src})` }"
  />
</template>
