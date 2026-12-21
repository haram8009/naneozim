<script setup lang="ts">
import { useId } from 'vue'
import Radio from '@/components/atoms/radio/Radio.vue'
import MemberAvatar from '@/components/organisms/member-avatar/MemberAvatar.vue'

/** 고를 수 있는 다음 방장. 색은 홈 멤버 목록 순서다. */
export interface HostCandidate {
  memberId: number
  name: string
  colorIndex: number
}

/**
 * 다음 방장 라디오 묶음(Figma Option row, 방장 넘기기 1304:6003 · 방 나가기 확인 · 방장 1304:6124).
 * `anyone`이면 맨 아래에 '아무에게나'(남은 멤버 중 무작위)를 둔다. 고른 값은 memberId, '아무에게나'는 'anyone',
 * 고르기 전은 null이다. 이름은 `labelledby`의 제목, 덧붙일 안내가 있으면 `describedby`.
 */
defineProps<{
  candidates: HostCandidate[]
  anyone?: boolean
  labelledby: string
  describedby?: string
}>()
const selected = defineModel<number | 'anyone' | null>({ required: true })

const name = useId()
/** 라디오의 값 타입을 고른 값과 맞춘다. 글자 그대로 넘기면 string으로 좁혀진다. */
const ANYONE: number | 'anyone' | null = 'anyone'
</script>

<template>
  <div
    role="radiogroup"
    :aria-labelledby="labelledby"
    :aria-describedby="describedby"
    class="flex flex-col"
  >
    <label
      v-for="candidate in candidates"
      :key="candidate.memberId"
      class="flex min-h-15 cursor-pointer items-center gap-3 border-b border-line px-1 py-2"
    >
      <MemberAvatar :name="candidate.name" :color-index="candidate.colorIndex" size="lg" />
      <span class="min-w-0 flex-1 truncate text-16 font-bold text-ink">{{ candidate.name }}</span>
      <Radio v-model="selected" :name="name" :value="candidate.memberId" />
    </label>
    <label
      v-if="anyone"
      class="flex min-h-15 cursor-pointer items-center gap-3 border-b border-line px-1 py-2"
    >
      <svg class="size-9 shrink-0" viewBox="0 0 36 36" aria-hidden="true">
        <circle
          cx="18"
          cy="18"
          r="17.25"
          fill="none"
          stroke-width="1.5"
          stroke-dasharray="4 3"
          class="stroke-line-strong"
        />
      </svg>
      <span class="flex min-w-0 flex-1 flex-col">
        <span class="text-16 font-bold text-ink">아무에게나</span>
        <span class="text-14 text-muted">남은 멤버 중 한 명이 무작위로 맡아요</span>
      </span>
      <Radio v-model="selected" :name="name" :value="ANYONE" />
    </label>
  </div>
</template>
