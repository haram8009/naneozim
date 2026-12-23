<script setup lang="ts">
import { onMounted, useTemplateRef } from 'vue'
import { Button } from '@/components/atoms/button'
import { Sheet, SheetDescription, SheetFooter, SheetTitle } from '@/components/molecules/sheet'

/**
 * 짐 이름을 AI에 처음 보내기 전의 안내(Figma P0 · 01 1471:53678, S23 #437).
 * [허용하기]는 허용, [허용 안 함]은 거절이다. 바깥이나 Esc로 닫으면(`close`) 고르지 않은 것이다.
 * Figma의 '자동으로 분석할까요?' 문구는 자동 조회가 생기는 S24(#440)에서 쓴다. 지금은 눌러야 찾는다(log 12/23).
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
      짐 이름으로 비슷한 품목을 찾아요. 저장된 정보가 없을 때만 AI에 요청해요.
    </SheetDescription>
    <dl class="mt-4 divide-y divide-line text-14">
      <div class="flex justify-between gap-4 py-3">
        <dt class="font-bold text-ink">보내는 정보</dt>
        <dd class="text-muted">입력한 물품명</dd>
      </div>
      <div class="flex justify-between gap-4 py-3">
        <dt class="font-bold text-ink">받는 곳</dt>
        <dd class="text-muted">OpenAI</dd>
      </div>
    </dl>
    <p class="mt-3 text-14 break-keep text-muted">허용하지 않아도 직접 등록할 수 있어요.</p>
    <SheetFooter class="mt-7">
      <Button
        ref="decline-button"
        variant="secondary"
        class="flex-1"
        :disabled="busy"
        @click="emit('decline')"
      >
        허용 안 함
      </Button>
      <Button class="flex-1" :disabled="busy" @click="emit('allow')">허용하기</Button>
    </SheetFooter>
  </Sheet>
</template>
