<script setup lang="ts">
import { provide, ref, useId } from 'vue'
import { fieldKey } from '.'

/** 이름표 + 입력 칸 + 안내 글 한 묶음. 안의 FieldLabel·FieldInput·FieldHint가 id를 나눠 쓴다. */
const id = useId()
provide(fieldKey, { id, hintId: `${id}-hint`, hasHint: ref(false) })
</script>

<template>
  <div class="flex flex-col gap-2">
    <slot />
  </div>
</template>
