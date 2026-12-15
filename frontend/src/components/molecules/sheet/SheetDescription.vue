<script setup lang="ts">
import { onBeforeUnmount } from 'vue'
import { useSheet } from '.'

/**
 * 시트 설명. 있으면 대화 상자의 설명(aria-describedby)이 된다. setup에서 바로 알려,
 * 시트를 연 쪽이 onMounted에서 포커스를 옮길 때 설명이 이미 이어져 있게 한다.
 */
const { descriptionId, hasDescription } = useSheet('SheetDescription')
hasDescription.value = true
onBeforeUnmount(() => (hasDescription.value = false))
</script>

<template>
  <p :id="descriptionId" class="text-16 break-keep text-ink-2"><slot /></p>
</template>
