<script setup lang="ts">
import { useId } from 'vue'

/**
 * 수를 하나씩 늘리고 줄이는 칸(Figma 내 짐 수정 · 개인 1386:7143의 '수량' Stepper, 132×54).
 * 이름표 `label`을 위에 두고 묶음 이름으로 잇는다. `min`(기본 1)보다 작게 줄일 수 없고 위로는 상한이 없다
 * (log '짐 입력 상한'). min에서 줄이기는 disabled가 아닌 aria-disabled로 잠가
 * 키보드로 줄이던 포커스가 버튼에 남게 한다. 바뀐 수는 화면 낭독기가 읽도록 알린다.
 * `inline`이면 이름표를 왼쪽, 칸을 오른쪽 끝에 한 줄로 둔다(자주 챙기는 짐 1453:9669).
 */
const { label, min = 1 } = defineProps<{ label: string; min?: number; inline?: boolean }>()
const model = defineModel<number>({ required: true })
const labelId = useId()
</script>

<template>
  <div class="flex" :class="inline ? 'items-center justify-between' : 'flex-col gap-2'">
    <span :id="labelId" class="text-14 font-bold text-ink-2">{{ label }}</span>
    <div
      role="group"
      :aria-labelledby="labelId"
      class="flex h-13.5 w-33 items-center rounded-md bg-paper border-control"
    >
      <button
        type="button"
        aria-label="하나 줄이기"
        :aria-disabled="model <= min"
        class="flex h-full w-11 items-center justify-center rounded-md text-20 text-ink focus-visible:outline-2 focus-visible:outline-brand aria-disabled:text-line-strong"
        @click="model > min && (model = model - 1)"
      >
        −
      </button>
      <output aria-live="polite" class="flex-1 text-center text-16 font-bold text-ink">
        {{ model }}
      </output>
      <button
        type="button"
        aria-label="하나 늘리기"
        class="flex h-full w-11 items-center justify-center rounded-md text-20 text-ink focus-visible:outline-2 focus-visible:outline-brand"
        @click="model = model + 1"
      >
        +
      </button>
    </div>
  </div>
</template>
