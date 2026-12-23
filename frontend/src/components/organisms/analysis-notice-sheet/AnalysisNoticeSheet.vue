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
 * 짐 이름이나 사진을 AI에 처음 보내기 전의 안내(Figma P0 · 01 물품명 1471:53678, P0 · 02 사진 1471:53777).
 * [허용하기]는 허용, [허용 안 함]은 거절이다. 바깥이나 Esc로 닫으면(`close`) 고르지 않은 것이다.
 */
const props = withDefaults(defineProps<{ channel?: 'TEXT' | 'PHOTO'; busy?: boolean }>(), {
  channel: 'TEXT',
})
const emit = defineEmits<{ allow: []; decline: []; close: [] }>()

const declineButton = useTemplateRef('decline-button')
onMounted(() => declineButton.value?.focus())
</script>

<template>
  <Sheet class="pb-safe-9" @close="props.busy || emit('close')">
    <SheetHandle />
    <SheetTitle>{{
      props.channel === 'PHOTO' ? '사진 속 짐을 찾아볼까요?' : '물품명을 자동으로 분석할까요?'
    }}</SheetTitle>
    <SheetDescription class="mt-4.5 text-ink!">
      <template v-if="props.channel === 'PHOTO'">사진에서 짐의 이름과 개수를 찾아요.</template>
      <template v-else>
        물품명으로 예상 무게와 필요한 정보를 찾아요.
        <span class="mt-1 block text-14 text-muted">저장된 정보가 없을 때만 AI에 요청해요.</span>
      </template>
    </SheetDescription>
    <dl class="divide-y divide-line text-14" :class="props.channel === 'PHOTO' ? 'mt-5' : 'mt-6'">
      <div class="flex justify-between gap-4 py-3.75">
        <dt class="font-bold text-ink">보내는 정보</dt>
        <dd class="text-muted">
          {{ props.channel === 'PHOTO' ? '선택한 사진 1장' : '입력한 물품명' }}
        </dd>
      </div>
      <div class="flex justify-between gap-4 py-3.75">
        <dt class="font-bold text-ink">받는 곳</dt>
        <dd class="text-muted">OpenAI</dd>
      </div>
    </dl>
    <p class="mt-6 text-14 break-keep text-muted">
      {{
        props.channel === 'PHOTO'
          ? '여행 정보와 짐 목록은 보내지 않아요.'
          : '허용하지 않아도 직접 등록할 수 있어요.'
      }}
    </p>
    <SheetFooter class="mt-9.5 gap-2.5">
      <Button
        ref="decline-button"
        variant="secondary"
        class="flex-2 text-ink!"
        :disabled="busy"
        @click="emit('decline')"
      >
        허용 안 함
      </Button>
      <Button class="flex-3" :disabled="busy" @click="emit('allow')">허용하기</Button>
    </SheetFooter>
  </Sheet>
</template>
