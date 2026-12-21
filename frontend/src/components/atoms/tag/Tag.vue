<script setup lang="ts">
import { tagVariants, type TagVariants } from '.'

const { variant } = defineProps<{ variant?: TagVariants['variant'] }>()
</script>

<template>
  <span :class="tagVariants({ variant })"><slot /></span>
</template>
