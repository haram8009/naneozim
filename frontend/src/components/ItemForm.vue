<script lang="ts">
import type { components } from '@/api/schema'

type Item = components['schemas']['ItemResponse']

/** 짐 추가·수정 화면의 칸. 무게는 kg 글자, 수량은 숫자(비면 ''). */
export interface ItemFormValue {
  name: string
  quantity: number | ''
  weightKg: string
  category: Item['category']
  location: Item['location']
}

/** 짐 추가의 처음 값이자 짐 수정이 응답을 받기 전의 값. 수량 1, 개인, 위치는 고르지 않음. */
export function emptyItemForm(): ItemFormValue {
  return { name: '', quantity: 1, weightKg: '', category: 'PERSONAL', location: null }
}
</script>

<script setup lang="ts">
import { Chip, ChipGroup } from '@/components/ui/chip-group'
import { Field, FieldHint, FieldInput, FieldLabel } from '@/components/ui/field'

/**
 * 짐 추가·수정의 이름·수량·무게·분류·위치 칸(Figma 내 짐 수정 1122:8205 · 1122:8282).
 * 공개(S17)·반입 경고(S19·S10)는 그 이슈에서 더한다(log 12/10 '짐 화면 나눠 만들기').
 * categories가 비면 분류 칸을 두지 않는다(공용 짐).
 */
const props = defineProps<{ categories: Item['category'][]; nameHint?: string[] }>()
const form = defineModel<ItemFormValue>({ required: true })

const categoryLabel: Record<Item['category'], string> = {
  SHARED: '공용',
  REQUIRED: '필수',
  PERSONAL: '개인',
}
const locations: { value: NonNullable<Item['location']>; label: string }[] = [
  { value: 'CABIN', label: '기내' },
  { value: 'CHECKED', label: '위탁' },
  { value: 'ON_BODY', label: '몸에 지님' },
]
</script>

<template>
  <div class="flex flex-col gap-6">
    <Field>
      <FieldLabel>이름</FieldLabel>
      <FieldInput v-model="form.name" maxlength="20" autocomplete="off" />
      <FieldHint v-if="props.nameHint">
        <template v-for="(line, index) in props.nameHint" :key="line">
          <br v-if="index > 0" />{{ line }}
        </template>
      </FieldHint>
    </Field>
    <div class="flex gap-3">
      <Field class="min-w-0 flex-1">
        <FieldLabel>무게 (kg)</FieldLabel>
        <FieldInput v-model="form.weightKg" inputmode="decimal" autocomplete="off" />
      </Field>
      <Field class="w-24">
        <FieldLabel>수량</FieldLabel>
        <FieldInput v-model.number="form.quantity" type="number" min="1" inputmode="numeric" />
      </Field>
    </div>
    <ChipGroup v-if="props.categories.length > 0" v-model="form.category" legend="분류">
      <Chip v-for="category in props.categories" :key="category" :value="category">
        {{ categoryLabel[category] }}
      </Chip>
    </ChipGroup>
    <ChipGroup v-model="form.location" legend="어디에 넣나요?">
      <Chip v-for="location in locations" :key="location.value" :value="location.value">
        {{ location.label }}
      </Chip>
    </ChipGroup>
  </div>
</template>
