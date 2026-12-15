<script setup lang="ts">
import { useId } from 'vue'
import lock from '@/assets/icons/lock.svg'
import AppIcon from '@/components/atoms/app-icon/AppIcon.vue'

/**
 * Figma `Controls/Switch row`(내 짐 수정 · 개인 1122:8205의 '동행자에게 공개').
 * 줄 전체가 스위치 하나라 어디를 눌러도 바뀐다. 설명은 켜짐·꺼짐에 맞춰 화면이 넘긴다.
 */
defineProps<{ label: string; description: string }>()
const on = defineModel<boolean>({ required: true })

const labelId = useId()
const descriptionId = useId()
</script>

<template>
  <button
    type="button"
    role="switch"
    :aria-checked="on"
    :aria-labelledby="labelId"
    :aria-describedby="descriptionId"
    class="flex w-full items-center gap-3 rounded-md border border-line bg-paper px-3.5 py-3 text-left focus-visible:outline-2 focus-visible:outline-brand"
    @click="on = !on"
  >
    <AppIcon :src="lock" class="size-5 text-muted" />
    <span class="flex min-w-0 flex-1 flex-col">
      <span :id="labelId" class="text-16 font-bold text-ink">{{ label }}</span>
      <span :id="descriptionId" class="text-14 break-keep text-muted">{{ description }}</span>
    </span>
    <span
      aria-hidden="true"
      class="flex h-7 w-12 shrink-0 items-center rounded-pill p-0.75 transition-colors"
      :class="on ? 'bg-brand' : 'bg-line-control'"
    >
      <span
        class="size-5.5 rounded-pill bg-paper transition-transform motion-reduce:transition-none"
        :class="{ 'translate-x-5': on }"
      />
    </span>
  </button>
</template>
