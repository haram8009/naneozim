<script setup lang="ts">
import { useTemplateRef } from 'vue'
import { RouterLink } from 'vue-router'
import { useReturnFocus } from '@/composables/useReturnFocus'

/** 이전 처리방침으로 가는 링크. 다녀오면 포커스가 이 링크로 돌아온다. */
const props = defineProps<{ version: string }>()
const to = { name: 'privacy-old', params: { version: props.version } }
useReturnFocus(useTemplateRef<{ $el: HTMLElement }>('link'), to)
</script>

<template>
  <RouterLink ref="link" :to="to" class="inline-flex min-h-11 items-center text-brand underline"
    ><slot
  /></RouterLink>
</template>
