<script setup lang="ts">
import { useSheet } from '.'

/** 시트 아래 버튼 줄. 버튼을 나란히 둔다. 위 여백은 시트마다 달라 class로 준다. */
useSheet('SheetFooter')
</script>

<template>
  <div class="flex gap-2"><slot /></div>
</template>
