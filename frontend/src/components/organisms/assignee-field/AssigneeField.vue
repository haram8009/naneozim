<script setup lang="ts">
import { useId } from 'vue'
import type { AssigneeOption } from '@/utils/assignee'
import AssigneeOptions from '@/components/organisms/assignee-options/AssigneeOptions.vue'

/**
 * 공용 짐 추가·수정의 '누가 가져갈까요?' 칸(Figma 1114:14377 · 1122:7344). 테두리 상자 안에 줄을 둔다.
 * 고른 사람을 저장할지는 연 화면이 정한다.
 */
defineProps<{ options: AssigneeOption[] }>()
const selected = defineModel<number | null>({ required: true })

const id = useId()
</script>

<template>
  <section class="flex flex-col gap-2">
    <h2 :id="id" class="text-14 font-bold text-ink-2">누가 가져갈까요?</h2>
    <div class="rounded-md border border-line px-3">
      <AssigneeOptions v-model="selected" :options="options" :labelledby="id" />
    </div>
  </section>
</template>
