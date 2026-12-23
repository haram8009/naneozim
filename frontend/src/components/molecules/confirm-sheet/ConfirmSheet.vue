<script setup lang="ts">
import { onMounted, useTemplateRef } from 'vue'
import { Button } from '@/components/atoms/button'
import { Sheet, SheetDescription, SheetFooter, SheetTitle } from '@/components/molecules/sheet'

/**
 * 아래에서 올라오는 확인 시트(Figma 개인 짐 삭제 확인 1122:8561, 필수 짐 삭제 확인 1122:9019).
 * 확인 버튼은 파랑. 빨강(`danger`)은 돈이 함께 사라지는 삭제(log 12/06, 공용 짐 삭제 확인 · 지출 있음 1122:7704)와
 * 사람이 방을 떠나는 확인(내보내기 1304:5933, 방 나가기), 자주 챙기는 짐 삭제(1453:9834)에만 쓴다.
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

const cancelButton = useTemplateRef('cancel-button')
onMounted(() => cancelButton.value?.focus())

/** 확인 요청 중에는 닫지 않는다. 닫혀도 요청은 끝까지 가기 때문이다. */
function cancel() {
  if (!props.busy) emit('cancel')
}
</script>

<template>
  <Sheet @close="cancel()">
    <SheetTitle>{{ title }}</SheetTitle>
    <SheetDescription class="mt-2">
      <template v-for="(line, index) in body" :key="line"
        ><br v-if="index > 0" />{{ line }}</template
      >
    </SheetDescription>
    <SheetFooter class="mt-7">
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
    </SheetFooter>
  </Sheet>
</template>
