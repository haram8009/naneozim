<script setup lang="ts">
import { computed, useId } from 'vue'

/**
 * Figma Forms/Text field(433:8789) = 제목 + Input(21:88). 입력칸은 높이 54, 1.5 line-control 테두리.
 * focus는 brand 테두리 + 4 brand-soft 링, error는 danger 테두리 + danger-bg 링과 아래 문구.
 * 끝에는 단위(suffix) 또는 글자 수(maxLength)를 둔다. 글자는 단계 A(입력 16, 제목 14 Bold).
 * 글자 수는 서버처럼 앞뒤 공백을 뺀 코드 포인트로 센다(api.md 입력 규칙). 입력을 막는 maxlength는
 * 한글 조합을 깨지 않도록 브라우저 것을 그대로 써서 UTF-16으로 센다(이모지는 조금 먼저 막힌다).
 * placeholder·inputmode 같은 나머지 속성은 입력칸에 붙는다.
 */
defineOptions({ inheritAttrs: false })
const { maxLength, error, hint } = defineProps<{
  label: string
  suffix?: string
  maxLength?: number
  hint?: string
  error?: string
}>()
const model = defineModel<string>({ required: true })

const id = useId()
const count = computed(() => [...model.value.trim()].length)
const describedBy = computed(
  () =>
    [maxLength !== undefined && `${id}-count`, hint && `${id}-hint`, error && `${id}-error`]
      .filter(Boolean)
      .join(' ') || undefined,
)
</script>

<template>
  <div class="flex flex-col gap-2">
    <label :for="id" class="text-14 font-bold text-ink-2">{{ label }}</label>
    <div
      class="flex h-13.5 items-center gap-2 rounded-md border-control bg-paper px-4 has-disabled:border-line has-disabled:bg-surface"
      :class="
        error
          ? 'border-danger ring-4 ring-danger-bg'
          : 'border-line-control focus-within:border-brand focus-within:ring-4 focus-within:ring-brand-soft'
      "
    >
      <input
        :id="id"
        v-model="model"
        :maxlength="maxLength"
        :aria-invalid="error ? true : undefined"
        :aria-describedby="describedBy"
        autocomplete="off"
        v-bind="$attrs"
        class="h-full min-w-0 flex-1 bg-transparent text-16 text-ink outline-none placeholder:text-muted disabled:text-muted"
      />
      <span v-if="suffix" class="shrink-0 text-16 text-ink-2">{{ suffix }}</span>
      <span v-if="maxLength !== undefined" :id="`${id}-count`" class="shrink-0 text-14 text-muted">
        {{ count }}/{{ maxLength }}
      </span>
    </div>
    <p v-if="hint" :id="`${id}-hint`" class="text-14 whitespace-pre-line text-muted">{{ hint }}</p>
    <p v-if="error" :id="`${id}-error`" class="text-14 text-danger">{{ error }}</p>
  </div>
</template>
