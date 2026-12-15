<script setup lang="ts">
import { onMounted, useId, useTemplateRef } from 'vue'
import { Button } from '@/components/atoms/button'

/**
 * 아래에서 올라오는 확인 시트(Figma 개인 짐 삭제 확인 1122:8561, 필수 짐 삭제 확인 1122:9019).
 * 확인 버튼은 파랑. 빨강(`danger`)은 돈이 함께 사라지는 삭제에만 쓴다(log 12/06, 공용 짐 삭제 확인 · 지출 있음 1122:7704).
 * 열리면 취소에 포커스를 둔다. 닫힌 뒤 포커스를 돌려주는 것과 뒤 화면을 inert로 막는 것은 연 쪽이 한다
 * (Safari는 버튼을 눌러도 포커스를 주지 않아 연 버튼을 시트가 알 수 없다).
 */
const props = defineProps<{
  title: string
  body: string[]
  confirmLabel: string
  busy?: boolean
  danger?: boolean
}>()
const emit = defineEmits<{ confirm: []; cancel: [] }>()

const id = useId()
const cancelButton = useTemplateRef('cancel-button')
onMounted(() => cancelButton.value?.focus())

/** 확인 요청 중에는 닫지 않는다. 닫혀도 요청은 끝까지 가기 때문이다. */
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
      :aria-describedby="`${id}-body`"
      class="w-full rounded-t-sheet bg-paper px-5 pt-7 pb-safe-6"
    >
      <h2 :id="`${id}-title`" class="text-20 font-bold text-ink">{{ title }}</h2>
      <p :id="`${id}-body`" class="mt-2 text-16 break-keep text-ink-2">
        <template v-for="(line, index) in body" :key="line"
          ><br v-if="index > 0" />{{ line }}</template
        >
      </p>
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
        <Button
          :variant="danger ? 'danger' : 'primary'"
          class="flex-1"
          :disabled="busy"
          @click="emit('confirm')"
        >
          {{ confirmLabel }}
        </Button>
      </div>
    </div>
  </div>
</template>
