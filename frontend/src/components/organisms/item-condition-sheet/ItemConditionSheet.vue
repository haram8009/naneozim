<script setup lang="ts">
import { computed, nextTick, onMounted, reactive, ref, useTemplateRef } from 'vue'
import { Button } from '@/components/atoms/button'
import { Field, FieldHint, FieldInput, FieldLabel } from '@/components/molecules/field'
import { Segment, SegmentOption } from '@/components/molecules/segment'
import { Sheet, SheetFooter, SheetTitle } from '@/components/molecules/sheet'
import {
  conditionSteps,
  countFromInput,
  decimalFromInput,
  type ConditionField,
  type ItemConditions,
} from '@/utils/itemConditions'

/**
 * 짐별 추가 조건을 받는 시트(Figma 배터리 1453:8204 · 액체류 1453:8386 · 날붙이 1453:25795 · 복수 조건 1453:8755, S25).
 * 물을 조건은 서버의 `conditionFields`(`fields`)가 정하고, 여러 개면 한 시트에서 차례로 받는다.
 * 저장하지 않고 `confirm`으로 조건 전체와 수량을 알린다. 반입할 수 있는지는 판정하지 않는다.
 * '잘 모르겠어요'는 그 단계의 숫자를 비우고 넘어간다. 고른 스프레이 여부와 공구 종류는 남긴다.
 * 열 때마다 저장된 값으로 새로 그린다. 뒤 화면을 막고 포커스를 돌려주는 것은 연 쪽이 한다.
 */
const props = defineProps<{
  fields: ConditionField[]
  /** 짐의 수량. 수량을 두지 않는 공용 짐은 넘기지 않고, 그러면 수량 칸도 없다. */
  quantity?: number
  initial?: ItemConditions | null
}>()
const emit = defineEmits<{
  confirm: [conditions: ItemConditions, quantity: number | undefined]
  cancel: []
}>()

const TITLES = {
  battery: '배터리 정보',
  liquid: '액체류 정보',
  tool: '공구 정보',
  blade: '날붙이 정보',
}
const DECIMAL_ERROR = '0.01부터 999,999.99까지 소수 둘째 자리 이내로 적어 주세요.'
const COUNT_ERROR = '1부터 2,147,483,647까지 정수로 적어 주세요.'
const ML_ERROR = '1부터 100,000까지 정수로 적어 주세요.'

const text = (value?: number | null) => (value == null ? '' : String(value))
const saved = props.initial ?? {}
const texts = reactive({
  batteryWh: text(saved.batteryWh),
  batteryMah: text(saved.batteryMah),
  batteryVoltage: text(saved.batteryVoltage),
  containerMl: text(saved.containerMl),
  bladeLengthCm: text(saved.bladeLengthCm),
  toolLengthCm: text(saved.toolLengthCm),
  quantity: text(props.quantity),
})
type Key = keyof typeof texts
const mode = ref<'mah' | 'wh'>(saved.batteryWh == null ? 'mah' : 'wh')
const aerosol = ref(saved.aerosol ?? null)
const toolType = ref(saved.toolType ?? null)

const steps = conditionSteps(props.fields)
const index = ref(0)
const step = computed(() => steps[index.value])
const heading = computed(() => {
  if (!step.value) return ''
  const title = TITLES[step.value]
  return steps.length > 1 ? `${title} ${index.value + 1} / ${steps.length}` : title
})
const last = computed(() => index.value === steps.length - 1)

function parse(key: Key) {
  if (key === 'containerMl') return countFromInput(texts[key], 100000)
  return key === 'quantity' ? countFromInput(texts[key]) : decimalFromInput(texts[key])
}

interface Input {
  key: Key
  label: string
  unit: string
  error: string
  hint?: string
}
const decimal = { error: DECIMAL_ERROR }
const blade: Input = {
  key: 'bladeLengthCm',
  label: '날 길이 (손잡이 제외)',
  unit: 'cm',
  ...decimal,
}
const asksVolume = computed(() => aerosol.value === true || props.fields.includes('CONTAINER_ML'))
/**
 * 스프레이로 저장한 짐은 그래서 용량을 물었을 수 있다. '아니요'로 바꾸면 비워도 넘어간다.
 * 스프레이가 아니어도 필요하면 확인한 뒤 서버가 다시 알린다.
 */
const volumeOptional = computed(() => aerosol.value === false && saved.aerosol === true)
/** 지금 단계에서 보이는 숫자 칸. */
const inputs = computed<Input[]>(() => {
  if (step.value === 'battery')
    return mode.value === 'wh'
      ? [{ key: 'batteryWh', label: '정격 용량', unit: 'Wh', ...decimal }]
      : [
          { key: 'batteryMah', label: '정격 용량', unit: 'mAh', ...decimal },
          { key: 'batteryVoltage', label: '정격 전압', unit: 'V', ...decimal },
        ]
  if (step.value === 'liquid') {
    if (!asksVolume.value) return []
    const hint = volumeOptional.value
      ? '모르면 비워 두어도 돼요.'
      : '남은 양이 아니라 용기에 적힌 용량이에요.'
    const volume: Input = {
      key: 'containerMl',
      label: '용기 표시 용량',
      unit: 'mL',
      error: ML_ERROR,
      hint,
    }
    if (props.quantity === undefined) return [volume]
    return [volume, { key: 'quantity', label: '수량', unit: '개', error: COUNT_ERROR }]
  }
  if (step.value === 'blade' || toolType.value === 'DRIVER') return [blade]
  if (props.fields.includes('TOOL_TYPE') && !toolType.value) return []
  return [{ key: 'toolLengthCm', label: '총길이', unit: 'cm', ...decimal }]
})
const invalid = (key: Key) => texts[key].trim() !== '' && parse(key) === null
const ready = computed(() => {
  if (inputs.value.length > 0)
    return inputs.value.every(
      ({ key }) =>
        parse(key) !== null || (key === 'containerMl' && volumeOptional.value && !invalid(key)),
    )
  return step.value === 'liquid' && aerosol.value !== null
})

const wh = computed(() => {
  const [mah, voltage] = [parse('batteryMah'), parse('batteryVoltage')]
  return mah && voltage ? Number(((mah * voltage) / 1000).toPrecision(12)) : null
})
const totalMl = computed(() => {
  const [ml, quantity] = [parse('containerMl'), parse('quantity')]
  return asksVolume.value && ml && quantity ? (ml * quantity).toLocaleString('ko-KR') : null
})

/** 단계마다 바꾸는 조건. */
const KEYS = {
  battery: ['batteryWh', 'batteryMah', 'batteryVoltage'],
  liquid: ['aerosol', 'containerMl'],
  tool: ['toolType', 'bladeLengthCm', 'toolLengthCm'],
  blade: ['bladeLengthCm'],
} as const

/** 지금까지 확인한 조건과 수량. */
let conditions: ItemConditions = saved
let quantity = props.quantity
function next() {
  if (!step.value) return
  const answer = { ...conditions }
  for (const key of KEYS[step.value]) delete answer[key]
  if (step.value === 'liquid') {
    if (aerosol.value !== null) answer.aerosol = aerosol.value
    // 묻지 않은 용량과 수량은 저장된 값 그대로 둔다.
    if (!asksVolume.value && saved.containerMl != null) answer.containerMl = saved.containerMl
    quantity = (asksVolume.value && parse('quantity')) || props.quantity
  }
  if (step.value === 'tool' && toolType.value) answer.toolType = toolType.value
  for (const { key } of inputs.value) {
    const value = parse(key)
    if (key !== 'quantity' && value !== null) answer[key] = value
  }
  conditions = answer
  if (last.value) emit('confirm', conditions, quantity)
  else move(1)
}
function skip() {
  // 모르는 것은 조건이지 수량이 아니다. 틀린 수량은 오류를 보고 고치게 둔다.
  if (inputs.value.some(({ key }) => key === 'quantity') && parse('quantity') === null) return
  for (const { key } of inputs.value) if (key !== 'quantity') texts[key] = ''
  next()
}

const title = useTemplateRef<InstanceType<typeof SheetTitle>>('title')
const focusTitle = () => title.value?.$el.focus()
onMounted(focusTitle)
function move(by: 1 | -1) {
  index.value += by
  void nextTick(focusTitle)
}
</script>

<template>
  <Sheet v-if="step" as="form" @close="emit('cancel')" @submit.prevent="ready && next()">
    <SheetTitle ref="title" tabindex="-1" class="outline-hidden">{{ heading }}</SheetTitle>
    <div class="-mx-1 mt-5 flex min-h-0 flex-col gap-5 overflow-y-auto px-1">
      <Segment v-if="step === 'battery'" v-model="mode" legend="용량 입력 방법" hide-legend>
        <SegmentOption value="mah">mAh와 전압</SegmentOption>
        <SegmentOption value="wh">Wh</SegmentOption>
      </Segment>
      <Segment
        v-if="step === 'liquid' && fields.includes('AEROSOL')"
        v-model="aerosol"
        legend="스프레이인가요?"
      >
        <SegmentOption :value="true">예</SegmentOption>
        <SegmentOption :value="false">아니요</SegmentOption>
      </Segment>
      <Segment
        v-if="step === 'tool' && fields.includes('TOOL_TYPE')"
        v-model="toolType"
        legend="공구 종류"
      >
        <SegmentOption value="DRIVER">드라이버</SegmentOption>
        <SegmentOption value="OTHER">그 밖의 공구</SegmentOption>
      </Segment>
      <div
        v-if="inputs.length > 0"
        class="grid gap-x-3 gap-y-5"
        :class="{ 'grid-cols-2': step === 'battery' && mode === 'mah' }"
      >
        <Field v-for="input in inputs" :key="input.key">
          <FieldLabel>{{ input.label }}</FieldLabel>
          <FieldInput
            v-model="texts[input.key]"
            :inputmode="input.error === DECIMAL_ERROR ? 'decimal' : 'numeric'"
            autocomplete="off"
            :unit="input.unit"
            :aria-invalid="invalid(input.key) || undefined"
          />
          <FieldHint v-if="invalid(input.key)" error class="break-keep">{{
            input.error
          }}</FieldHint>
          <FieldHint v-else-if="input.hint">{{ input.hint }}</FieldHint>
        </Field>
      </div>
      <p
        v-if="step === 'battery' || step === 'liquid'"
        aria-live="polite"
        class="min-h-5 text-14 font-bold text-brand"
      >
        <template v-if="step === 'battery' && mode === 'mah' && wh">환산 용량 {{ wh }} Wh</template>
        <template v-else-if="step === 'liquid' && totalMl">총 용량 {{ totalMl }} mL</template>
      </p>
      <Button variant="ghost" size="md" class="shrink-0" @click="skip">잘 모르겠어요</Button>
    </div>
    <SheetFooter class="mt-5">
      <Button v-if="index > 0" variant="secondary" class="flex-1" @click="move(-1)">이전</Button>
      <Button v-else variant="secondary" class="flex-1" @click="emit('cancel')">취소</Button>
      <Button type="submit" class="flex-2" :disabled="!ready">{{
        last ? '반입 조건 확인' : '다음 조건 확인'
      }}</Button>
    </SheetFooter>
  </Sheet>
</template>
