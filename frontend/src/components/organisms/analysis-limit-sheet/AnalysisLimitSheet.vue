<script setup lang="ts">
import { onMounted, useTemplateRef } from 'vue'
import { Button } from '@/components/atoms/button'
import { Sheet, SheetDescription, SheetFooter, SheetTitle } from '@/components/molecules/sheet'

/**
 * 계정의 하루 분석 횟수를 다 썼을 때(Figma P0 · 04 물품 분석 한도 1471:53931). 사진 확인도 함께 쓴다(`PHOTO`, S30 #569).
 * 30회와 10회는 서버 설정과 같은 고정 문구다.
 * [직접 입력하기]는 `direct`로 알려, 물품명은 무게 칸으로 사진은 짐 추가로 화면이 보낸다.
 */
const props = withDefaults(defineProps<{ channel?: 'TEXT' | 'PHOTO' }>(), { channel: 'TEXT' })
const emit = defineEmits<{ direct: []; close: [] }>()

const directButton = useTemplateRef('direct-button')
onMounted(() => directButton.value?.focus())
</script>

<template>
  <Sheet @close="emit('close')">
    <SheetTitle>{{
      props.channel === 'PHOTO'
        ? '오늘 사진 확인 10회를 모두 사용했어요'
        : '오늘 분석 30회를 모두 사용했어요'
    }}</SheetTitle>
    <SheetDescription class="mt-2">한국 시간 자정부터 다시 쓸 수 있어요.</SheetDescription>
    <SheetFooter class="mt-7">
      <Button variant="secondary" class="flex-1" @click="emit('close')">닫기</Button>
      <Button ref="direct-button" class="flex-1" @click="emit('direct')">직접 입력하기</Button>
    </SheetFooter>
  </Sheet>
</template>
