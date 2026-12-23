<script setup lang="ts">
import { tripCovers } from '@/utils/tripCovers'

const selected = defineModel<number | null>()
defineProps<{ disabled?: boolean }>()
</script>

<template>
  <fieldset :disabled="disabled" class="min-w-0">
    <legend class="mb-3 text-16 font-bold text-ink">
      여행 이미지 <span class="text-14 font-medium text-muted">(선택)</span>
    </legend>
    <div class="grid grid-cols-5 gap-2">
      <button
        v-for="cover in tripCovers"
        :key="cover.id"
        type="button"
        :aria-label="cover.name"
        :aria-pressed="selected === cover.id"
        class="relative aspect-square min-h-11 rounded-sm aria-pressed:ring-2 aria-pressed:ring-brand aria-pressed:ring-offset-2"
        @click="selected = selected === cover.id ? undefined : cover.id"
      >
        <img :src="cover.src" alt="" class="size-full rounded-sm" />
        <span
          v-if="selected === cover.id"
          aria-hidden="true"
          class="absolute top-1 right-1 grid size-5 place-items-center rounded-full bg-brand text-14 font-bold text-paper ring-1 ring-paper"
          >✓</span
        >
      </button>
    </div>
    <p v-if="selected" class="mt-3 text-14 text-muted">
      선택한 그림을 다시 누르면 기본 이미지로 돌아가요.
    </p>
  </fieldset>
</template>
