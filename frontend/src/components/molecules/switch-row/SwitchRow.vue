<script setup lang="ts">
import { useId } from 'vue'
import lock from '@/assets/icons/lock.svg'
import AppIcon from '@/components/atoms/app-icon/AppIcon.vue'
import Switch from '@/components/atoms/switch/Switch.vue'

/**
 * Figma `Controls/Switch row`(내 짐 수정 · 개인 1386:7143의 '동행자에게 공개').
 * `variant`가 plain이면 상자와 자물쇠가 없는 목록 줄이다(AI 전송 설정 1471:53897).
 * 줄 전체가 스위치 하나라 어디를 눌러도 바뀐다. 설명은 켜짐·꺼짐에 맞춰 화면이 넘기고, 없으면 이름만 보인다.
 */
withDefaults(defineProps<{ label: string; description?: string; variant?: 'card' | 'plain' }>(), {
  variant: 'card',
})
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
    :aria-describedby="description ? descriptionId : undefined"
    class="flex w-full items-center gap-3 py-3 text-left focus-visible:outline-2 focus-visible:outline-brand"
    :class="variant === 'card' && 'rounded-md border border-line bg-paper px-3.5'"
    @click="on = !on"
  >
    <AppIcon v-if="variant === 'card'" :src="lock" class="size-5 text-muted" />
    <span class="flex min-w-0 flex-1 flex-col">
      <span :id="labelId" class="text-16 font-bold text-ink">{{ label }}</span>
      <span v-if="description" :id="descriptionId" class="text-14 break-keep text-muted">
        {{ description }}
      </span>
    </span>
    <Switch :on="on" />
  </button>
</template>
