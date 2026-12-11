<script setup lang="ts">
import { onBeforeUnmount, onMounted } from 'vue'
import { useField } from '.'

/** 칸 아래 회색 안내 글. 칸의 aria-describedby로 이어져 화면 낭독기가 칸과 함께 읽는다. */
const { hintId, hasHint } = useField('FieldHint')
onMounted(() => (hasHint.value = true))
onBeforeUnmount(() => (hasHint.value = false))
</script>

<template>
  <p :id="hintId" class="text-12 text-muted"><slot /></p>
</template>
