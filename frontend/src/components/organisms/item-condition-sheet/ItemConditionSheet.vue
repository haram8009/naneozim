<script setup lang="ts">
import { computed, onMounted, reactive, ref, useTemplateRef } from 'vue'
import { Button } from '@/components/atoms/button'
import { Field, FieldHint, FieldInput, FieldLabel } from '@/components/molecules/field'
import { Segment, SegmentOption } from '@/components/molecules/segment'
import { Sheet, SheetFooter, SheetTitle } from '@/components/molecules/sheet'
import { decimalFromInput, type ItemConditions } from '@/utils/itemConditions'

/**
 * 짐별 추가 조건을 받는 시트(Figma 배터리 1453:8204, S25).
 * 저장하지 않고 `confirm`으로 조건 전체를 알린다. 반입할 수 있는지는 판정하지 않는다.
 * '잘 모르겠어요'는 숫자를 비우고 알린다.
 * 열 때마다 저장된 값으로 새로 그린다. 뒤 화면을 막고 포커스를 돌려주는 것은 연 쪽이 한다.
 */
const props = defineProps<{ initial?: ItemConditions | null }>()
const emit = defineEmits<{ confirm: [conditions: ItemConditions]; cancel: [] }>()

const DECIMAL_ERROR = '0.01부터 999,999.99까지 소수 둘째 자리 이내로 적어 주세요.'

const text = (value?: number | null) => (value == null ? '' : String(value))
const saved = props.initial ?? {}
const texts = reactive({
  batteryWh: text(saved.batteryWh),
  batteryMah: text(saved.batteryMah),
  batteryVoltage: text(saved.batteryVoltage),
})
type Key = keyof typeof texts
const mode = ref<'mah' | 'wh'>(saved.batteryWh == null ? 'mah' : 'wh')
const parse = (key: Key) => decimalFromInput(texts[key])

/** 지금 보이는 숫자 칸. */
const inputs = computed<{ key: Key; label: string; unit: string }[]>(() =>
  mode.value === 'wh'
    ? [{ key: 'batteryWh', label: '정격 용량', unit: 'Wh' }]
    : [
        { key: 'batteryMah', label: '정격 용량', unit: 'mAh' },
        { key: 'batteryVoltage', label: '정격 전압', unit: 'V' },
      ],
)
const invalid = (key: Key) => texts[key].trim() !== '' && parse(key) === null
const ready = computed(() => inputs.value.every(({ key }) => parse(key) !== null))
const wh = computed(() => {
  const [mah, voltage] = [parse('batteryMah'), parse('batteryVoltage')]
  return mah && voltage ? Number(((mah * voltage) / 1000).toPrecision(12)) : null
})

function confirm() {
  const answer = { ...saved }
  for (const key of Object.keys(texts) as Key[]) delete answer[key]
  for (const { key } of inputs.value) {
    const value = parse(key)
    if (value !== null) answer[key] = value
  }
  emit('confirm', answer)
}
function skip() {
  for (const { key } of inputs.value) texts[key] = ''
  confirm()
}

const title = useTemplateRef<InstanceType<typeof SheetTitle>>('title')
onMounted(() => title.value?.$el.focus())
</script>

<template>
  <Sheet as="form" @close="emit('cancel')" @submit.prevent="ready && confirm()">
    <SheetTitle ref="title" tabindex="-1" class="outline-hidden">배터리 정보</SheetTitle>
    <div class="-mx-1 mt-5 flex min-h-0 flex-col gap-5 overflow-y-auto px-1">
      <Segment v-model="mode" legend="용량 입력 방법" hide-legend>
        <SegmentOption value="mah">mAh와 전압</SegmentOption>
        <SegmentOption value="wh">Wh</SegmentOption>
      </Segment>
      <div class="grid gap-x-3 gap-y-5" :class="{ 'grid-cols-2': mode === 'mah' }">
        <Field v-for="input in inputs" :key="input.key">
          <FieldLabel>{{ input.label }}</FieldLabel>
          <FieldInput
            v-model="texts[input.key]"
            inputmode="decimal"
            autocomplete="off"
            :unit="input.unit"
            :aria-invalid="invalid(input.key) || undefined"
          />
          <FieldHint v-if="invalid(input.key)" error class="break-keep">{{
            DECIMAL_ERROR
          }}</FieldHint>
        </Field>
      </div>
      <p aria-live="polite" class="min-h-5 text-14 font-bold text-brand">
        <template v-if="mode === 'mah' && wh">환산 용량 {{ wh }} Wh</template>
      </p>
      <Button variant="ghost" size="md" class="shrink-0" @click="skip">잘 모르겠어요</Button>
    </div>
    <SheetFooter class="mt-5">
      <Button variant="secondary" class="flex-1" @click="emit('cancel')">취소</Button>
      <Button type="submit" class="flex-2" :disabled="!ready">반입 조건 확인</Button>
    </SheetFooter>
  </Sheet>
</template>
