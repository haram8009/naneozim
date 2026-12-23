<script setup lang="ts">
import { onMounted, useTemplateRef } from 'vue'
import { Button } from '@/components/atoms/button'
import { Sheet, SheetDescription, SheetFooter, SheetTitle } from '@/components/molecules/sheet'

/**
 * 계정의 하루 AI 횟수를 다 썼을 때의 안내. 물품명 분석(Figma P0 · 04 1471:53931, S23 #437)과 사진 확인(S30 #569)이 함께 쓴다.
 * [직접 입력하기]는 `manual`로 알려, 물품명은 무게 칸으로 사진은 짐 추가로 화면이 옮긴다. [닫기]와 바깥, Esc는 닫기만 한다.
 * 30회와 10회는 서버 설정과 같은 고정 문구다(AI 전송 설정의 하루 이용 한도와 같다).
 */
const props = withDefaults(defineProps<{ channel?: 'TEXT' | 'PHOTO' }>(), { channel: 'TEXT' })
const emit = defineEmits<{ manual: []; close: [] }>()

const closeButton = useTemplateRef('close-button')
onMounted(() => closeButton.value?.focus())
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
      <Button ref="close-button" variant="secondary" class="flex-1" @click="emit('close')">
        닫기
      </Button>
      <Button class="flex-1" @click="emit('manual')">직접 입력하기</Button>
    </SheetFooter>
  </Sheet>
</template>
