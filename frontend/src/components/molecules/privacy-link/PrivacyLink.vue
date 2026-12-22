<script setup lang="ts">
import { useTemplateRef } from 'vue'
import { RouterLink } from 'vue-router'
import { useReturnFocus } from '@/composables/useReturnFocus'

/** 로그인 전 화면 아래의 개인정보 처리방침 링크. 다녀오면 포커스가 이 링크로 돌아온다. */
useReturnFocus(useTemplateRef<{ $el: HTMLElement }>('link'), { name: 'privacy' })
</script>

<template>
  <!-- 글자 줄은 그대로 두고 위아래로 누르는 영역만 44px까지 넓힌다. 문장 속에서 조사와 떨어져 줄이 바뀌지 않게 inline으로 두고 앞뒤 공백을 넣지 않는다 -->
  <RouterLink ref="link" :to="{ name: 'privacy' }" class="py-3 text-14 text-muted underline"
    >개인정보 처리방침</RouterLink
  >
</template>
