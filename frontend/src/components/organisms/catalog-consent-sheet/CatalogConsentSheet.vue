<script setup lang="ts">
import { onMounted, useTemplateRef } from 'vue'
import { Button } from '@/components/atoms/button'
import { Sheet, SheetFooter, SheetTitle } from '@/components/molecules/sheet'

/**
 * 이름 확인 · 외부 처리 안내(Figma 1314:7791, log 12/22). 처음 [비슷한 품목 찾기]를 누를 때 연다.
 * [찾아보기]가 동의(accept)이고 [안 할래요]는 요청 없이 닫는다(close).
 * `busy`(후보를 기다리는 최대 4초)이면 [찾아보기]를 잠가 '찾는 중이에요'로 바꾸고 닫지 않는다.
 * 누른 버튼에 포커스가 남도록 disabled 대신 aria-disabled로 잠근다.
 * 안내 세 문단은 Figma대로 14px이라 16px인 SheetDescription 대신 문단으로 둔다.
 * 열리면 제목에 포커스를 둔다. 동의를 고르는 시트라 어느 버튼에도 먼저 두지 않는다.
 */
const props = defineProps<{ busy?: boolean }>()
const emit = defineEmits<{ accept: []; close: [] }>()

const title = useTemplateRef<{ $el: HTMLElement }>('title')
onMounted(() => title.value?.$el.focus())

function close() {
  if (!props.busy) emit('close')
}
</script>

<template>
  <Sheet @close="close()">
    <SheetTitle ref="title" tabindex="-1" class="outline-none"
      >비슷한 품목을 AI로 찾아볼까요?</SheetTitle
    >
    <div class="mt-3 flex flex-col gap-3 text-14 break-keep text-ink-2">
      <p>입력한 짐 이름과 나너짐의 품목 목록을 SSAFY GMS를 거쳐 OpenAI에 보낼 수 있어요.</p>
      <p>
        OpenAI는 오남용 방지를 위해 요청과 응답이 담긴 기록을 기본적으로 최대 30일 보관할 수 있어요.
      </p>
      <p>동의하지 않아도 짐을 저장할 수 있어요.</p>
    </div>
    <SheetFooter class="mt-6">
      <Button variant="secondary" class="flex-1" :disabled="busy" @click="close()"
        >안 할래요</Button
      >
      <Button
        class="flex-1 aria-disabled:opacity-50"
        :aria-disabled="busy"
        @click="busy || emit('accept')"
      >
        <span aria-live="polite">{{ busy ? '찾는 중이에요' : '찾아보기' }}</span>
      </Button>
    </SheetFooter>
  </Sheet>
</template>
