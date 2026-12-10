<script setup lang="ts">
import check from '@/assets/icons/check.svg'
import AppIcon from './AppIcon.vue'

/** 짐 줄 앞의 챙김 상자. 모양만 보이므로 상태는 줄에서 글자로 읽힌다. 누르기는 S8에서 붙인다. */
defineProps<{ checked: boolean }>()
</script>

<template>
  <span
    aria-hidden="true"
    class="flex size-7 shrink-0 items-center justify-center rounded-sm"
    :class="checked ? 'bg-brand text-on-brand' : 'border-2 border-line-control'"
  >
    <AppIcon v-if="checked" :src="check" class="size-4" />
  </span>
</template>
