<script setup lang="ts">
import { computed } from 'vue'
import { Field, FieldHint, FieldInput, FieldLabel } from '@/components/molecules/field'
import { Segment, SegmentOption } from '@/components/molecules/segment'
import { Stepper } from '@/components/molecules/stepper'
import { gramsFromInput, LOCATION_LABELS } from '@/utils/format'
import type { ItemFormValue } from '@/utils/itemForm'

/**
 * 자주 챙기는 짐의 기본 정보 칸(Figma 직접 저장 1453:9669 · 기본 정보 수정 1453:9751).
 * 여행의 짐 칸(ItemForm)과 달리 분류·합계가 없고 위치를 '미정'으로 되돌릴 수 있다.
 * '추가 정보'는 자주 챙기는 짐의 API에 아직 없어 두지 않는다.
 */
defineProps<{ weightEstimated?: boolean }>()
const form = defineModel<ItemFormValue>({ required: true })
const invalidWeight = computed(() => Number.isNaN(gramsFromInput(form.value.weightText)))
</script>

<template>
  <div class="flex flex-col gap-5">
    <Field>
      <FieldLabel>무엇을 챙기나요?</FieldLabel>
      <FieldInput v-model="form.name" maxlength="20" autocomplete="off" />
    </Field>
    <Stepper v-model="form.quantity" label="기본 수량" inline />
    <Field>
      <FieldLabel>무게 (1개, 선택)</FieldLabel>
      <FieldInput
        v-model="form.weightText"
        inputmode="numeric"
        placeholder="직접 입력"
        autocomplete="off"
        :unit="weightEstimated ? '예상 g' : 'g'"
        :aria-invalid="invalidWeight || undefined"
      />
      <div aria-live="polite" class="contents">
        <FieldHint v-if="invalidWeight" error>g 단위 숫자만 넣어 주세요</FieldHint>
      </div>
    </Field>
    <Segment v-model="form.location" legend="기본 보관 위치">
      <SegmentOption :value="null">미정</SegmentOption>
      <SegmentOption v-for="(label, value) in LOCATION_LABELS" :key="value" :value="value">
        {{ label }}
      </SegmentOption>
    </Segment>
  </div>
</template>
