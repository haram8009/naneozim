<script setup lang="ts" generic="T">
/**
 * 라디오 하나(Figma Assignee option의 오른쪽 동그라미). 이름과 설명은 감싸는 label이 준다.
 * 입력은 화면에서 숨기고 22px 동그라미를 그린다. 고르면 brand로 채우고 가운데 흰 점을 둔다.
 * 넘긴 속성(aria-describedby 등)은 숨긴 입력에 붙는다.
 */
defineOptions({ inheritAttrs: false })
const { value, name } = defineProps<{ value: T; name: string }>()
const model = defineModel<T>({ required: true })
</script>

<template>
  <input
    v-model="model"
    v-bind="$attrs"
    type="radio"
    :name="name"
    :value="value"
    class="peer sr-only"
  />
  <span
    aria-hidden="true"
    class="flex size-5.5 shrink-0 items-center justify-center rounded-pill border-2 border-line-control peer-checked:border-brand peer-checked:bg-brand peer-focus-visible:outline-2 peer-focus-visible:outline-offset-2 peer-focus-visible:outline-brand"
  >
    <span class="size-2 rounded-pill bg-paper" :class="model !== value && 'invisible'" />
  </span>
</template>
