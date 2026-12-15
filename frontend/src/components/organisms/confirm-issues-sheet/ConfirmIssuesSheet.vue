<script setup lang="ts">
import { onMounted, useId, useTemplateRef } from 'vue'
import { Button } from '@/components/atoms/button'
import type { ConfirmWarningRow } from '@/utils/carriage'

/**
 * 목록 확정 · 확인할 짐 시트(Figma 1127:5452). 짐마다 한 줄(이름 label-medium · 빨간 이유 caption)과
 * '그대로 확정해도 나중에 고칠 수 있어요.'(log 12/06 '목록 확정 확인 시트').
 * 모양과 포커스는 ConfirmSheet와 같다. 열리면 취소에 포커스를 두고, 닫힌 뒤 포커스와 뒤 화면 inert는 연 쪽이 한다.
 */
const props = defineProps<{ rows: ConfirmWarningRow[]; busy?: boolean }>()
const emit = defineEmits<{ confirm: []; cancel: [] }>()

const id = useId()
const cancelButton = useTemplateRef('cancel-button')
onMounted(() => cancelButton.value?.focus())

/** 확정 요청 중에는 닫지 않는다. 닫혀도 요청은 끝까지 가기 때문이다. */
function cancel() {
  if (!props.busy) emit('cancel')
}
</script>

<template>
  <div
    class="fixed inset-0 z-10 flex items-end bg-scrim"
    @click.self="cancel()"
    @keydown.esc="cancel()"
  >
    <div
      role="dialog"
      aria-modal="true"
      :aria-labelledby="`${id}-title`"
      class="flex max-h-svh w-full flex-col rounded-t-sheet bg-paper px-5 pt-7 pb-safe-6"
    >
      <h2 :id="`${id}-title`" class="text-20 font-bold text-ink">
        확인할 짐이 {{ rows.length }}개 있어요
      </h2>
      <!-- 줄이 많으면 목록만 스크롤한다. 제목과 버튼은 늘 보인다. -->
      <ul class="mt-4 flex min-h-0 flex-col gap-2 overflow-y-auto">
        <li v-for="row in rows" :key="row.key" class="flex items-baseline justify-between gap-3">
          <span class="min-w-0 text-14 font-medium wrap-break-word text-ink">{{ row.name }}</span>
          <span class="shrink-0 text-12 text-danger">{{ row.reason }}</span>
        </li>
      </ul>
      <p class="mt-3 text-12 text-muted">그대로 확정해도 나중에 고칠 수 있어요.</p>
      <div class="mt-7 flex gap-2">
        <Button
          ref="cancel-button"
          variant="secondary"
          class="flex-1"
          :disabled="busy"
          @click="cancel()"
        >
          취소
        </Button>
        <Button class="flex-1" :disabled="busy" @click="emit('confirm')">그대로 확정</Button>
      </div>
    </div>
  </div>
</template>
