<script setup lang="ts">
/**
 * 사이트에 처음 들어와 첫 화면을 고르는 동안(`GET /me`, 화면 코드 받기) 흰 화면 대신 보인다(#213).
 * JS를 받기 전에는 index.html의 `#app` 안 사본이 같은 모양으로 보인다. 둘을 함께 고친다.
 */
</script>

<template>
  <div
    data-testid="entry-splash"
    class="flex min-h-dvh flex-col items-center justify-center gap-3 bg-paper"
  >
    <svg width="56" height="56" viewBox="0 0 32 32" fill="none" aria-hidden="true">
      <rect width="32" height="32" rx="7" class="fill-brand" />
      <path
        d="M9.16 9.16V22.84H18.52"
        stroke-width="3.24"
        stroke-linecap="round"
        stroke-linejoin="round"
        class="stroke-paper"
      />
      <path
        d="M22.84 22.84V9.16H13.48"
        stroke-width="3.24"
        stroke-linecap="round"
        stroke-linejoin="round"
        class="stroke-sky"
      />
    </svg>
    <p class="text-20 font-bold text-ink">나너짐</p>
  </div>
</template>
