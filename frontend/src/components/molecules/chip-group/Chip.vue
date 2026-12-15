<script setup lang="ts">
import check from '@/assets/icons/check.svg'
import AppIcon from '@/components/atoms/app-icon/AppIcon.vue'
import { chipVariants, useChipGroup } from '.'

/**
 * 칩 하나. 하나 고르기는 라디오, 여러 개 고르기는 체크 상자로 그린다.
 * 바꿀 수 없는 누름(읽기 전용, 더 뺄 수 없는 칩)은 click에서 막아 체크가 바뀌지 않게 한다.
 * 이미 고른 라디오는 눌러도 change가 없어 읽기 전용 알림도 click에서 한다.
 */
const { value } = defineProps<{ value: string | number }>()
const { name, multi, layout, readonly, isSelected, isLocked, select, blocked } = useChipGroup()

function guard(event: MouseEvent) {
  if (readonly.value) {
    event.preventDefault()
    blocked()
  } else if (isLocked(value)) {
    event.preventDefault()
  }
}
</script>

<template>
  <label :class="chipVariants({ multi, layout, readonly })">
    <input
      :type="multi ? 'checkbox' : 'radio'"
      class="sr-only"
      :name="name"
      :value="value"
      :checked="isSelected(value)"
      :aria-disabled="readonly || isLocked(value) ? 'true' : undefined"
      @click="guard"
      @change="select(value, ($event.target as HTMLInputElement).checked)"
    />
    <AppIcon v-if="multi && isSelected(value)" :src="check" class="size-3.5" />
    <span :class="{ truncate: layout === 'grid' }"><slot /></span>
  </label>
</template>
