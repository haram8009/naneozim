<script setup lang="ts">
import SwitchRow from '@/components/molecules/switch-row/SwitchRow.vue'

/** 개인 짐의 '동행자에게 공개'(S17, Figma 1122:9111 · 1386:7143). 기본은 비공개다. */
const visible = defineModel<boolean>({ required: true })
</script>

<template>
  <SwitchRow
    v-model="visible"
    label="동행자에게 공개"
    :description="
      visible ? '이름과 무게가 동행자에게 보여요.' : '무게만 비공개 짐 합계에 더해져요.'
    "
  />
</template>
