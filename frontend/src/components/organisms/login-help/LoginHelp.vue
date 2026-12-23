<script setup lang="ts">
import { useId, useTemplateRef } from 'vue'
import { Button } from '@/components/atoms/button'

const dialog = useTemplateRef<HTMLDialogElement>('dialog')
const title = useId()
</script>

<template>
  <button
    type="button"
    class="block min-h-11 w-full text-14 text-ink-2 underline"
    @click="dialog?.showModal()"
  >
    로그인이 잘 안 되시나요?
  </button>
  <dialog
    ref="dialog"
    :aria-labelledby="title"
    class="fixed inset-x-0 top-auto bottom-0 mx-auto w-full max-w-app rounded-t-md bg-paper px-5 pt-5 pb-safe-7 text-left text-ink backdrop:bg-scrim"
  >
    <h2 :id="title" class="text-20 font-bold">아이폰에서 로그인이 안 되나요?</h2>
    <div class="my-4 flex flex-col gap-3 text-16 break-keep text-ink-2">
      <p>
        카카오에서 접속 정보를 확인해 달라고 하면 다른 브라우저에서 나너짐 링크를 다시 열어 보세요.
      </p>
      <p>
        그래도 안 되면 아이폰 설정 → 내 이름 → iCloud → 비공개 릴레이에서 기능을 잠시 꺼 보세요.
      </p>
      <p>로그인을 마치면 비공개 릴레이를 다시 켜 주세요.</p>
    </div>
    <Button class="w-full" type="button" @click="dialog?.close()">닫기</Button>
  </dialog>
</template>
