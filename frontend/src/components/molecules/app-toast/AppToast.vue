<script setup lang="ts">
/** aboveTabBar: 아래 탭(높이 약 65)이 있는 화면에서는 탭 위 24에 띄운다. 고정 버튼이 있는 내 여행도 쓴다. */
defineProps<{ message: string | null; aboveTabBar?: boolean }>()
</script>

<template>
  <!-- 알림 영역은 늘 두어야 스크린 리더가 새 문구를 읽는다.
       하단 시트(z-10)가 열린 채 실패해도 보이게 그 위에 둔다(#195). -->
  <div
    role="status"
    class="pointer-events-none fixed inset-x-safe-4 z-20 flex justify-center"
    :class="aboveTabBar ? 'bottom-safe-22' : 'bottom-safe-6'"
  >
    <!-- Figma Toast: 나타날 땐 280ms ease-out으로 8px 올라오고, 사라질 땐 180ms. -->
    <Transition
      enter-active-class="transition duration-280 ease-out motion-reduce:transition-none"
      enter-from-class="translate-y-2 opacity-0"
      leave-active-class="transition duration-180 ease-in motion-reduce:transition-none"
      leave-to-class="opacity-0"
    >
      <p
        v-if="message"
        class="flex min-h-12 w-full max-w-md items-center rounded-md bg-toast px-4 py-3.5 text-14 font-medium wrap-anywhere text-on-toast"
      >
        {{ message }}
      </p>
    </Transition>
  </div>
</template>
