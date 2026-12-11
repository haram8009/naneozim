<script setup lang="ts">
import { useField } from '.'

const { id } = useField('FieldLabel')
</script>

<template>
  <label :for="id" class="text-14 font-bold text-ink-2"><slot /></label>
</template>
