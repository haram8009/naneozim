<script setup lang="ts">
import { computed, provide, useId } from 'vue'
import { Chip, chipGroupKey } from '@/components/molecules/chip-group'

type View = 'category' | 'bag'

/**
 * 내 짐 '짐 N개' 오른쪽의 '종류별 | 가방별' 칩 두 개(Figma 1127:4922, log 12/04 '내 짐 보기 바꾸는 자리').
 * Chip을 그대로 쓰되 제목은 화면에 보이지 않아 ChipGroup 대신 여기서 하나 고르기 값을 나눠 준다.
 */
const model = defineModel<View>({ required: true })
provide(chipGroupKey, {
  name: useId(),
  multi: computed(() => false),
  layout: computed(() => 'row' as const),
  readonly: computed(() => false),
  isSelected: (value) => model.value === value,
  isLocked: () => false,
  select: (value) => {
    model.value = value as View
  },
  blocked: () => {},
})
</script>

<template>
  <fieldset class="flex w-44 gap-2">
    <legend class="sr-only">보기</legend>
    <Chip value="category">종류별</Chip>
    <Chip value="bag">가방별</Chip>
  </fieldset>
</template>
