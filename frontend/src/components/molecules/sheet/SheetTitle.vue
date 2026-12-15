<script setup lang="ts">
import { useSheet } from '.'

/** 시트 제목. 대화 상자의 이름이 된다. 넘긴 속성(class, tabindex …)은 h2가 받는다. */
const { titleId } = useSheet('SheetTitle')
</script>

<template>
  <h2 :id="titleId" class="text-20 font-bold text-ink"><slot /></h2>
</template>
