<script setup lang="ts">
import { onMounted, useTemplateRef } from 'vue'
import { Button } from '@/components/atoms/button'
import { Sheet, SheetDescription, SheetFooter, SheetTitle } from '@/components/molecules/sheet'

/**
 * 짐 이름을 AI에 처음 보내기 전의 안내(Figma P0 · 01 1471:53678, S23 #437).
 * [찾아보기]는 허용, [안 할래요]는 거절이다. 바깥이나 Esc로 닫으면(`close`) 고르지 않은 것이다.
 * 버튼 이름은 앞 시안(1314:7791)에서 가져왔고 문구와 배치는 Figma와 아직 대조하지 못했다(open.md '화면').
 */
const props = defineProps<{ busy?: boolean }>()
const emit = defineEmits<{ allow: []; decline: []; close: [] }>()

const declineButton = useTemplateRef('decline-button')
onMounted(() => declineButton.value?.focus())
</script>

<template>
  <Sheet @close="props.busy || emit('close')">
    <SheetTitle>짐 이름을 AI에 보낼까요?</SheetTitle>
    <SheetDescription class="mt-2">
      비슷한 품목을 찾을 때 적은 짐 이름을 AI에 보내요. 보내지 않아도 짐은 그대로 추가할 수
      있어요.<br />내 계정의 AI 전송 설정에서 언제든 바꿀 수 있어요.
    </SheetDescription>
    <SheetFooter class="mt-7">
      <Button
        ref="decline-button"
        variant="secondary"
        class="flex-1"
        :disabled="busy"
        @click="emit('decline')"
      >
        안 할래요
      </Button>
      <Button class="flex-1" :disabled="busy" @click="emit('allow')">찾아보기</Button>
    </SheetFooter>
  </Sheet>
</template>
