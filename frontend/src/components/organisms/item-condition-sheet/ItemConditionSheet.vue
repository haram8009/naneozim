<script setup lang="ts">
import { computed, onMounted, ref, useTemplateRef, watch } from 'vue'
import { Button } from '@/components/atoms/button'
import { Chip, ChipGroup } from '@/components/molecules/chip-group'
import { Field, FieldHint, FieldInput, FieldLabel } from '@/components/molecules/field'
import { Sheet, SheetTitle } from '@/components/molecules/sheet'

// F03 04·07. 입력용 값만 다룬다. 종류와 예외 선택지는 호출자가 해당 품목에 맞게 준다.
type Condition =
  | { kind: 'battery'; types: string[]; removableFor?: string[] }
  | { kind: 'liquid'; quantity: number; exceptions?: string[] }
const ranges = ['100 Wh 이하', '100 Wh 초과 160 Wh 이하', '160 Wh 초과'] as const
type Capacity =
  | { mode: 'range'; range: (typeof ranges)[number] }
  | { mode: 'wh'; wh: number }
  | { mode: 'mah'; mah: number; voltage: number; wh: number }
export type ConditionInput =
  | ({ kind: 'battery'; type: string; removable?: boolean } & Capacity)
  | { kind: 'liquid'; ml: number; quantity: number; exception?: string }

// 열 때마다 한 항목의 저장된 값으로 마운트하고, 취소 시 초안만 버린다.
const props = defineProps<{ condition: Condition; initial?: ConditionInput }>()
const emit = defineEmits<{ confirm: [value: ConditionInput]; cancel: []; unknown: [] }>()
const title = useTemplateRef<InstanceType<typeof SheetTitle>>('title')
onMounted(() => title.value?.$el.focus())
const battery = props.initial?.kind === 'battery' ? props.initial : undefined
const liquid = props.initial?.kind === 'liquid' ? props.initial : undefined
const type = ref(battery?.type ?? '')
const removable = ref(battery?.removable == null ? '' : battery.removable ? 'yes' : 'no')
const mode = ref<Capacity['mode']>(battery?.mode ?? 'range')
const range = ref<(typeof ranges)[number] | null>(battery?.mode === 'range' ? battery.range : null)
const wh = ref(battery?.mode === 'wh' ? String(battery.wh) : '')
const mah = ref(battery?.mode === 'mah' ? String(battery.mah) : '')
const voltage = ref(battery?.mode === 'mah' ? String(battery.voltage) : '')
const ml = ref(String(liquid?.ml ?? ''))
const exception = ref(liquid?.exception ?? '')
watch(type, () => {
  removable.value = ''
})
const needsRemoval = computed(
  () => props.condition.kind === 'battery' && props.condition.removableFor?.includes(type.value),
)

function positive(text: string) {
  const value = Number(text)
  return /^\d+(\.\d+)?$/.test(text) && Number.isFinite(value) && value > 0
}
const capacity = computed<Capacity | null>(() => {
  if (mode.value === 'range') return range.value ? { mode: 'range', range: range.value } : null
  if (mode.value === 'wh') return positive(wh.value) ? { mode: 'wh', wh: Number(wh.value) } : null
  if (!positive(mah.value) || !positive(voltage.value)) return null
  const energy = (Number(mah.value) * Number(voltage.value)) / 1000
  if (!Number.isFinite(energy) || energy <= 0) return null
  return { mode: 'mah', mah: Number(mah.value), voltage: Number(voltage.value), wh: energy }
})
const total = computed(() => {
  const c = props.condition
  if (
    c.kind !== 'liquid' ||
    !positive(ml.value) ||
    !Number.isSafeInteger(c.quantity) ||
    c.quantity < 1
  )
    return null
  const sum = Number(ml.value) * c.quantity
  return Number.isFinite(sum) ? sum : null
})
const result = computed<ConditionInput | null>(() => {
  const c = props.condition
  if (c.kind === 'liquid') {
    if (total.value === null || (c.exceptions?.length && !c.exceptions.includes(exception.value)))
      return null
    return {
      kind: 'liquid',
      ml: Number(ml.value),
      quantity: c.quantity,
      ...(c.exceptions?.length && { exception: exception.value }),
    }
  }
  if (!capacity.value || !c.types.includes(type.value) || (needsRemoval.value && !removable.value))
    return null
  return {
    kind: 'battery',
    type: type.value,
    ...capacity.value,
    ...(needsRemoval.value && { removable: removable.value === 'yes' }),
  }
})
</script>

<template>
  <Sheet as="form" @close="emit('cancel')" @submit.prevent="result && emit('confirm', result)">
    <SheetTitle ref="title" tabindex="-1">{{
      condition.kind === 'battery' ? '배터리 정보' : '액체류 정보'
    }}</SheetTitle>
    <div class="flex min-h-0 flex-col gap-5 overflow-y-auto py-5">
      <template v-if="condition.kind === 'battery'">
        <ChipGroup v-model="type" layout="wrap" legend="배터리 종류">
          <Chip v-for="option in condition.types" :key="option" :value="option">{{ option }}</Chip>
        </ChipGroup>
        <ChipGroup v-if="needsRemoval" v-model="removable" legend="분리할 수 있나요?">
          <Chip value="yes">예</Chip>
          <Chip value="no">아니요</Chip>
        </ChipGroup>
        <ChipGroup v-model="mode" layout="wrap" legend="용량 입력 방법">
          <Chip value="range">구간</Chip>
          <Chip value="wh">Wh</Chip>
          <Chip value="mah">mAh + V</Chip>
        </ChipGroup>
        <ChipGroup v-if="mode === 'range'" v-model="range" layout="wrap" legend="배터리 용량">
          <Chip v-for="option in ranges" :key="option" :value="option">{{ option }}</Chip>
        </ChipGroup>
        <Field v-else-if="mode === 'wh'">
          <FieldLabel>배터리 용량</FieldLabel>
          <FieldInput v-model="wh" inputmode="decimal" unit="Wh" />
        </Field>
        <template v-else>
          <Field>
            <FieldLabel>배터리 용량</FieldLabel>
            <FieldInput v-model="mah" inputmode="decimal" unit="mAh" />
          </Field>
          <Field>
            <FieldLabel>정격 전압</FieldLabel>
            <FieldInput v-model="voltage" inputmode="decimal" unit="V" />
            <FieldHint>배터리에 적힌 정격 전압을 입력해 주세요.</FieldHint>
          </Field>
          <output v-if="capacity?.mode === 'mah'" class="font-bold"
            >배터리 용량 {{ Number(capacity.wh.toPrecision(12)) }} Wh</output
          >
        </template>
      </template>
      <template v-else>
        <Field>
          <FieldLabel>용기 한 개의 전체 용량</FieldLabel>
          <FieldInput v-model="ml" inputmode="decimal" unit="mL" />
          <FieldHint>남은 양이 아닌 용기에 적힌 전체 용량을 입력해 주세요.</FieldHint>
        </Field>
        <output v-if="total !== null" class="font-bold"
          >{{ condition.quantity }}개 · 합계 {{ Number(total.toPrecision(12)) }} mL</output
        >
        <ChipGroup
          v-if="condition.exceptions?.length"
          v-model="exception"
          layout="wrap"
          legend="예외 유형"
        >
          <Chip v-for="option in condition.exceptions" :key="option" :value="option">{{
            option
          }}</Chip>
        </ChipGroup>
      </template>
      <Button variant="ghost" size="md" class="shrink-0" @click="emit('unknown')"
        >잘 모르겠어요</Button
      >
    </div>
    <div class="flex gap-2">
      <Button class="flex-1" variant="secondary" @click="emit('cancel')">취소</Button>
      <Button class="flex-1" type="submit" :disabled="!result">적용</Button>
    </div>
  </Sheet>
</template>
