<script setup lang="ts">
import { useSheet } from '.'

/** 시트 맨 위의 손잡이 막대(Figma F01·P0 시트). 모양만 있고 끌어서 닫지는 않는다. 제목 앞에 둔다. */
useSheet('SheetHandle')
</script>

<template>
  <div
    aria-hidden="true"
    class="mx-auto -mt-4 mb-6 h-1 w-10 shrink-0 rounded-pill bg-line-strong"
  />
</template>
