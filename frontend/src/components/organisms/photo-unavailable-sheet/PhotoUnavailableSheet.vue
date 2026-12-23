<script setup lang="ts">
import { onMounted, useTemplateRef } from 'vue'
import { Button } from '@/components/atoms/button'
import {
  Sheet,
  SheetDescription,
  SheetFooter,
  SheetHandle,
  SheetTitle,
} from '@/components/molecules/sheet'

/**
 * 사진 확인을 지금 쓸 수 없을 때(S30, #569). `limit`은 하루 횟수를 다 씀(Figma P0 · 05 1471:54024),
 * `paused`는 월 한도에 닿았거나 기능을 꺼 둠(Figma 18 1471:58583)이다. 10장은 서버 설정과 같은 고정 문구다.
 * 두 버튼 모두 내 짐 목록으로 돌아간다. 직접 체크하는 곳이 그 목록이다.
 */
const props = defineProps<{ reason: 'limit' | 'paused' }>()
const emit = defineEmits<{ close: [] }>()

const checkButton = useTemplateRef('check-button')
onMounted(() => checkButton.value?.focus())
</script>

<template>
  <Sheet class="pb-safe-9" @close="emit('close')">
    <SheetHandle />
    <SheetTitle>{{
      props.reason === 'limit'
        ? '오늘 사진 10장을 모두 확인했어요'
        : '지금은 사진 확인을 쓸 수 없어요'
    }}</SheetTitle>
    <SheetDescription class="text-ink!" :class="props.reason === 'limit' ? 'mt-5' : 'mt-4'">{{
      props.reason === 'limit'
        ? '한국 시간 자정부터 다시 쓸 수 있어요.'
        : '직접 체크하거나 나중에 다시 시도해 주세요.'
    }}</SheetDescription>
    <SheetFooter class="mt-11 gap-2.5">
      <Button variant="secondary" class="flex-2 text-ink!" @click="emit('close')">닫기</Button>
      <Button ref="check-button" class="flex-3" @click="emit('close')">직접 체크하기</Button>
    </SheetFooter>
  </Sheet>
</template>
