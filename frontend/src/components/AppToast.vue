<script setup lang="ts">
defineProps<{ message: string | null }>()
</script>

<template>
  <!-- 알림 영역은 늘 두어야 스크린 리더가 새 문구를 읽는다. -->
  <div role="status" class="pointer-events-none fixed inset-x-0 bottom-6 flex justify-center px-4">
    <p v-if="message" class="max-w-md rounded-md bg-toast px-4 py-3 text-14 text-on-toast">
      {{ message }}
    </p>
  </div>
</template>
