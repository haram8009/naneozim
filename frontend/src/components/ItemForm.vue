<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import type { components } from '@/api/schema'
import { Chip, ChipGroup } from '@/components/ui/chip-group'
import { Field, FieldHint, FieldInput, FieldLabel } from '@/components/ui/field'
import type { ItemFormValue } from '@/utils/itemForm'

/** 화면들이 ItemForm과 함께 가져다 쓰도록 다시 내보낸다. 정의는 utils/itemForm. */
export type { ItemFormValue }

type Item = components['schemas']['ItemResponse']

/**
 * 짐 추가·수정의 이름·수량·무게·분류·위치 칸(Figma 내 짐 수정 1122:8205 · 1122:8282).
 * 공개(S17)는 내 짐 추가·수정 화면이 이 칸들 아래에 둔다. 반입 경고(S19·S10)는 그 이슈에서 더한다(log 12/10 '짐 화면 나눠 만들기').
 * categories가 비면 분류 칸을 두지 않는다. shared는 공용 짐 추가·수정(Figma 1114:14377 · 1122:7344):
 * 이름 칸 제목이 '무엇을 가져가나요?'이고 수량 칸이 없다(log 12/10 '공용 짐 수량'). '몸에 지님'은
 * 위치가 이미 몸에 지님인 짐에만 보이고, 한 번 보이면 다른 칸을 골라도 남는다(log 12/10 '공용 짐 위치').
 */
const props = defineProps<{
  categories: Item['category'][]
  nameHint?: string[]
  shared?: boolean
}>()
const form = defineModel<ItemFormValue>({ required: true })

const categoryLabel: Record<Item['category'], string> = {
  SHARED: '공용',
  REQUIRED: '필수',
  PERSONAL: '개인',
}
const allLocations: { value: NonNullable<Item['location']>; label: string }[] = [
  { value: 'CABIN', label: '기내' },
  { value: 'CHECKED', label: '위탁' },
  { value: 'ON_BODY', label: '몸에 지님' },
]
const showOnBody = ref(!props.shared)
watch(
  () => form.value.location,
  (location) => {
    if (location === 'ON_BODY') showOnBody.value = true
  },
  { immediate: true },
)
const locations = computed(() =>
  showOnBody.value ? allLocations : allLocations.filter(({ value }) => value !== 'ON_BODY'),
)
</script>

<template>
  <div class="flex flex-col gap-6">
    <Field>
      <FieldLabel>{{ props.shared ? '무엇을 가져가나요?' : '이름' }}</FieldLabel>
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
      <Field v-if="!props.shared" class="w-24">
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
