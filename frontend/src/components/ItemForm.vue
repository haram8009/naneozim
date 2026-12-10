<script setup lang="ts">
import { computed, ref, useId, watch } from 'vue'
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

/**
 * 짐 추가·수정의 이름·수량·무게·분류·위치 칸(Figma 내 짐 수정 1122:8205 · 1122:8282).
 * 공개(S17)·반입 경고(S19·S10)는 그 이슈에서 더한다(log 12/10 '짐 화면 나눠 만들기').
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

const id = useId()
const chip =
  'flex min-h-11 flex-1 cursor-pointer items-center justify-center rounded-pill border px-3 text-14 font-bold has-checked:border-brand has-checked:bg-brand has-checked:text-on-brand has-focus-visible:outline-2 has-focus-visible:outline-brand'
</script>

<template>
  <div class="flex flex-col gap-6">
    <div class="flex flex-col gap-2">
      <label :for="`${id}-name`" class="text-14 font-bold text-ink-2">
        {{ props.shared ? '무엇을 가져가나요?' : '이름' }}
      </label>
      <input
        :id="`${id}-name`"
        v-model="form.name"
        maxlength="20"
        autocomplete="off"
        class="h-12 rounded-md border border-line-strong px-4 text-16 text-ink focus:border-brand focus:outline-none"
      />
      <p v-if="props.nameHint" class="text-12 text-muted">
        <template v-for="(line, index) in props.nameHint" :key="line">
          <br v-if="index > 0" />{{ line }}
        </template>
      </p>
    </div>
    <div class="flex gap-3">
      <div class="flex min-w-0 flex-1 flex-col gap-2">
        <label :for="`${id}-weight`" class="text-14 font-bold text-ink-2">무게 (kg)</label>
        <input
          :id="`${id}-weight`"
          v-model="form.weightKg"
          inputmode="decimal"
          autocomplete="off"
          class="h-12 w-full rounded-md border border-line-strong px-4 text-16 text-ink focus:border-brand focus:outline-none"
        />
      </div>
      <div v-if="!props.shared" class="flex w-24 flex-col gap-2">
        <label :for="`${id}-quantity`" class="text-14 font-bold text-ink-2">수량</label>
        <input
          :id="`${id}-quantity`"
          v-model.number="form.quantity"
          type="number"
          min="1"
          inputmode="numeric"
          class="h-12 w-full rounded-md border border-line-strong px-4 text-16 text-ink focus:border-brand focus:outline-none"
        />
      </div>
    </div>
    <fieldset v-if="props.categories.length > 0" class="flex flex-col gap-2">
      <legend class="pb-2 text-14 font-bold text-ink-2">분류</legend>
      <div class="flex gap-2">
        <label
          v-for="category in props.categories"
          :key="category"
          :class="chip"
          class="border-line-strong text-ink-2"
        >
          <input v-model="form.category" type="radio" :value="category" class="sr-only" />
          {{ categoryLabel[category] }}
        </label>
      </div>
    </fieldset>
    <fieldset class="flex flex-col gap-2">
      <legend class="pb-2 text-14 font-bold text-ink-2">어디에 넣나요?</legend>
      <div class="flex gap-2">
        <label
          v-for="location in locations"
          :key="location.value"
          :class="chip"
          class="border-line-strong text-ink-2"
        >
          <input v-model="form.location" type="radio" :value="location.value" class="sr-only" />
          {{ location.label }}
        </label>
      </div>
    </fieldset>
  </div>
</template>
