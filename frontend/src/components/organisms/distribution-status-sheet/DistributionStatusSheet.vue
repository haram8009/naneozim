<script setup lang="ts">
import { computed, onMounted, useTemplateRef, watch } from 'vue'
import alert from '@/assets/icons/alert-triangle.svg'
import check from '@/assets/icons/check-circle.svg'
import info from '@/assets/icons/info.svg'
import members from '@/assets/icons/users.svg'
import AppIcon from '@/components/atoms/app-icon/AppIcon.vue'
import { Button } from '@/components/atoms/button'
import { Sheet, SheetDescription, SheetFooter, SheetTitle } from '@/components/molecules/sheet'

// #271 확정 화면 31~36. 호출자가 이전 미리보기를 폐기하고 본인의 결과만 상태로 전달한다.
// 뒤 화면의 inert 처리와 닫은 뒤 포커스 복원은 여는 쪽에서 맡는다.
defineOptions({ inheritAttrs: false })
const screens = {
  membersChanged: {
    title: '여행방 참여자가 바뀌었어요',
    body: '이전 미리보기는 사용할 수 없어요. 지금 참여한 멤버를 기준으로 다시 계산해 주세요.',
    icon: members,
    tone: 'bg-brand-soft text-brand',
    label: '다시 계산',
    action: 'recalculate',
  },
  expired: {
    title: '미리보기가 만료됐어요',
    body: '지금 여행방에 있는 공용 짐으로 다시 계산해 주세요.',
    icon: info,
    tone: 'bg-brand-soft text-brand',
    label: '다시 계산',
    action: 'recalculate',
  },
  applying: {
    title: '공용 짐을 나누고 있어요',
    body: '담당자와 보관 위치를 저장하고 있어요. 잠시만 기다려 주세요.',
    icon: null,
    tone: 'bg-brand-soft text-brand',
    label: '적용 중',
    action: null,
  },
  blocked: {
    title: '내 짐 목록 확정이 풀렸어요',
    body: '공용 짐을 나눈 뒤 보관 위치를 바꿔야 하는 짐이 생겼어요. 위치를 고르고 다시 확정해 주세요.',
    icon: alert,
    tone: 'bg-danger-bg text-danger',
    label: '보관 위치 선택',
    action: 'chooseLocation',
  },
  warning: {
    title: '주의 사항을 다시 확인해 주세요',
    body: '공용 짐을 나눈 뒤 내가 맡은 짐에 새 주의 사항이 생겼어요.',
    icon: alert,
    tone: 'bg-warn-bg text-warn',
    label: '주의 사항 확인',
    action: 'reviewWarnings',
  },
  confirmed: {
    title: '내 짐 목록 확정을 유지했어요',
    body: '공용 짐을 나눴어요. 여행방에서 내가 맡은 짐을 확인해 보세요.',
    icon: check,
    tone: 'bg-ok-bg text-ok',
    label: '여행방으로 돌아가기',
    action: 'returnToTrip',
  },
} as const

type State = keyof typeof screens
type Action = NonNullable<(typeof screens)[State]['action']>
const props = defineProps<{ state: State }>()
const emit = defineEmits<{ action: [action: Action]; close: [] }>()
const screen = computed(() => screens[props.state])
const busy = computed(() => props.state === 'applying')
const title = useTemplateRef<InstanceType<typeof SheetTitle>>('title')
function focusTitle() {
  title.value?.$el.focus()
}
onMounted(focusTitle)
watch(() => props.state, focusTitle, { flush: 'post' })

function close() {
  if (!busy.value) emit('close')
}
function proceed() {
  const action = screen.value.action
  if (action) emit('action', action)
}
</script>

<template>
  <Sheet :aria-busy="busy" @close="close">
    <div class="min-h-0 overflow-y-auto">
      <div class="mb-4 flex size-12 items-center justify-center rounded-full" :class="screen.tone">
        <AppIcon v-if="screen.icon" :src="screen.icon" class="size-6" />
        <span
          v-else
          aria-hidden="true"
          class="size-6 rounded-full border-2 border-current border-t-transparent motion-safe:animate-spin"
        />
      </div>
      <div aria-live="polite" aria-atomic="true">
        <SheetTitle ref="title" tabindex="-1" class="break-keep outline-none">{{
          screen.title
        }}</SheetTitle>
        <SheetDescription class="mt-2">{{ screen.body }}</SheetDescription>
      </div>
    </div>
    <SheetFooter class="mt-7">
      <Button
        v-if="screen.action === 'recalculate'"
        class="flex-1"
        variant="secondary"
        @click="close"
        >닫기</Button
      >
      <Button class="flex-1" :disabled="busy" @click="proceed">{{ screen.label }}</Button>
    </SheetFooter>
  </Sheet>
</template>
