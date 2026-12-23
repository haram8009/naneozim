<script setup lang="ts">
import { computed, onMounted, ref, useTemplateRef } from 'vue'
import { Button } from '@/components/atoms/button'
import { Segment, SegmentOption } from '@/components/molecules/segment'
import { Sheet, SheetDescription, SheetFooter, SheetTitle } from '@/components/molecules/sheet'
import type { Location } from '@/utils/carriage'
import type { CarriageFix } from '@/utils/carriageFix'
import { LOCATION_LABELS } from '@/utils/format'
import { withDirection } from '@/utils/josa'

/**
 * 저장할 때 반입 문제를 고치게 하는 시트(Figma 위치 변경 1453:8971, 합산 수량 초과 1453:9042).
 * [나중에 수정]은 `later`, 변경은 `move`·`quantity`로 알린다. 이미 한도가 찼으면 변경 대신 [돌아가기]가 close를 낸다.
 * 저장하는 동안(`busy`)에는 닫지 않는다. 뒤 화면을 막고 포커스를 돌려주는 것은 연 쪽이 한다.
 * 위치에서 수량으로 넘어갈 때는 연 쪽이 `key`를 바꿔 새로 그린다.
 */
const props = defineProps<{ fix: CarriageFix; busy?: boolean }>()
const emit = defineEmits<{
  later: []
  move: [location: Location]
  quantity: [quantity: number]
  close: []
}>()

const location = ref<Location>(props.fix.kind === 'location' ? props.fix.initial : 'CABIN')
const changeLabel = computed(() => {
  if (props.fix.kind === 'location') return `${withDirection(LOCATION_LABELS[location.value])} 변경`
  return props.fix.changeTo === null ? '돌아가기' : `${props.fix.changeTo}개로 변경`
})

function change() {
  if (props.fix.kind === 'location') emit('move', location.value)
  else if (props.fix.changeTo === null) emit('close')
  else emit('quantity', props.fix.changeTo)
}
function close() {
  if (!props.busy) emit('close')
}

const laterButton = useTemplateRef('later-button')
onMounted(() => laterButton.value?.focus())
</script>

<template>
  <Sheet @close="close">
    <SheetTitle>{{ fix.title }}</SheetTitle>
    <SheetDescription v-if="fix.kind === 'quantity'" class="mt-2">
      {{ fix.description }}
    </SheetDescription>
    <Segment v-else v-model="location" legend="옮길 위치" hide-legend :disabled="busy" class="mt-5">
      <SegmentOption
        v-for="option in fix.options"
        :key="option.value"
        :value="option.value"
        :disabled="option.disabled"
      >
        {{ option.label }}
      </SegmentOption>
    </Segment>
    <SheetFooter class="mt-7">
      <Button
        ref="later-button"
        variant="secondary"
        class="flex-1"
        :disabled="busy"
        @click="emit('later')"
      >
        나중에 수정
      </Button>
      <Button class="flex-2" :disabled="busy" @click="change">{{ changeLabel }}</Button>
    </SheetFooter>
  </Sheet>
</template>
