<script setup lang="ts">
import { onMounted, ref, useId, useTemplateRef } from 'vue'
import { Button } from '@/components/atoms/button'
import { Sheet, SheetFooter, SheetTitle } from '@/components/molecules/sheet'
import type { AssigneeOption } from '@/utils/assignee'
import AssigneeOptions from '@/components/organisms/assignee-options/AssigneeOptions.vue'

/**
 * 담당자 선택 시트(Figma 1127:6500, log 12/06 '담당자 선택'). 지금 담당자를 골라 둔 채 열고,
 * 고른 줄에 포커스를 두고 열며, 확인을 누르면 고른 사람을 알린다. 그대로인지, '아직 미정'이면 한 번 더 묻는지는 연 쪽이 정한다.
 * 닫힌 뒤 포커스를 돌려주는 것과 뒤 화면을 inert로 막는 것은 연 쪽이 한다(ConfirmSheet와 같다).
 */
const props = defineProps<{
  itemName: string
  /** 제목 아래 보조 글씨. 짐의 위치('위탁'). */
  sub: string | null
  options: AssigneeOption[]
  currentId: number | null
  busy?: boolean
}>()
const emit = defineEmits<{ confirm: [memberId: number | null]; close: [] }>()

const id = useId()
const selected = ref(props.currentId)
const sheet = useTemplateRef('sheet')
onMounted(() => sheet.value?.panel?.querySelector<HTMLInputElement>('input:checked')?.focus())

function close() {
  if (!props.busy) emit('close')
}
</script>

<template>
  <Sheet :id="id" ref="sheet" @close="close()">
    <SheetTitle class="break-keep"> {{ itemName }}, 누가 가져갈까요? </SheetTitle>
    <p v-if="sub" class="mt-1 text-14 text-muted">{{ sub }}</p>
    <fieldset :disabled="busy" class="mt-4 -mx-1 min-h-0 min-w-0 overflow-y-auto px-1">
      <AssigneeOptions v-model="selected" :options="options" :labelledby="`${id}-title`" />
    </fieldset>
    <SheetFooter class="mt-5">
      <Button variant="secondary" class="flex-1" :disabled="busy" @click="close()">닫기</Button>
      <Button class="flex-1" :disabled="busy" @click="emit('confirm', selected)">확인</Button>
    </SheetFooter>
  </Sheet>
</template>
