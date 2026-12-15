<script setup lang="ts">
import { onBeforeUnmount, onMounted } from 'vue'
import { useField } from '.'

/**
 * 칸 아래 안내 글. 칸의 aria-describedby로 이어져 화면 낭독기가 칸과 함께 읽는다.
 * `error`면 빨간 글자로 칸이 왜 틀렸는지 알린다(Figma Input state=error, 이름 중복 1122:6435).
 */
const { error } = defineProps<{ error?: boolean }>()
const { hintId, hasHint } = useField('FieldHint')
onMounted(() => (hasHint.value = true))
onBeforeUnmount(() => (hasHint.value = false))
</script>

<template>
  <p :id="hintId" class="text-12" :class="error ? 'text-danger' : 'text-muted'"><slot /></p>
</template>
