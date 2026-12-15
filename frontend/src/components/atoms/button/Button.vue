<script setup lang="ts">
import { useTemplateRef } from 'vue'
import { buttonVariants, type ButtonVariants } from '.'

const {
  variant,
  size,
  type = 'button',
  disabled = false,
} = defineProps<{
  variant?: ButtonVariants['variant']
  size?: ButtonVariants['size']
  type?: 'button' | 'submit'
  disabled?: boolean
}>()

const button = useTemplateRef('button')
/** 시트를 닫은 뒤 포커스를 돌려줄 때 쓴다. */
defineExpose({ focus: () => button.value?.focus() })
</script>

<template>
  <button ref="button" :type="type" :disabled="disabled" :class="buttonVariants({ variant, size })">
    <slot />
  </button>
</template>
