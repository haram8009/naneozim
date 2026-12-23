<script setup lang="ts">
import { computed } from 'vue'
import { RouterLink, type RouteLocationRaw } from 'vue-router'
import chevronRight from '@/assets/icons/chevron-right.svg'
import AppIcon from '@/components/atoms/app-icon/AppIcon.vue'

/**
 * 목록 한 줄(Figma 메뉴 1399:7722, 멤버 관리 1397:8126의 Row). 앞 아이콘, 이름, 끝 ›, 아래 line.
 * `to`면 링크, `button`이면 버튼이고 click을 낸다. 둘 다 없으면 누를 수 없는 줄이다.
 * `chevron`이면 끝에 ›를 단다. `danger`는 빨강(방 나가기·내보내기·로그아웃), `disabled`는 muted 글자(방장만 잠긴 줄).
 * `quiet`는 누를 수 있지만 덜 쓰는 줄의 muted 글자다(회원 탈퇴).
 * 아이콘 대신 아바타를 두려면 `leading`, 끝에 '방장만' 같은 글을 두려면 `trailing` slot을 쓴다.
 * `roomy`는 내 정보와 메뉴 시트의 큰 줄(Figma 1471:57708·1471:57762)이다. 68px, 굵은 글자, 아래 줄은 글자부터 긋는다.
 * `tall`은 아바타 줄(60px), `flush`는 시트 안처럼 좌우 여백을 바깥이 줄 때 쓴다.
 */
const props = defineProps<{
  icon?: string
  to?: RouteLocationRaw
  button?: boolean
  chevron?: boolean
  danger?: boolean
  disabled?: boolean
  quiet?: boolean
  tall?: boolean
  roomy?: boolean
  flush?: boolean
}>()
defineEmits<{ click: [] }>()

const tag = computed(() => (props.to ? RouterLink : props.button ? 'button' : 'div'))
const box = computed(() => {
  if (!props.roomy) return ['gap-3 border-b border-line', props.tall ? 'min-h-15' : 'min-h-14']
  const from = props.icon ? 'after:left-15' : props.flush ? 'after:left-0' : 'after:left-5'
  return [
    'relative min-h-17 gap-4 after:absolute after:bottom-0 after:h-px after:bg-line',
    from,
    props.flush ? 'after:right-0' : 'after:right-5',
  ]
})
const tone = computed(() =>
  props.danger ? 'text-danger' : props.disabled || props.quiet ? 'text-muted' : 'text-ink',
)
</script>

<template>
  <component
    :is="tag"
    :to="to"
    :type="tag === 'button' ? 'button' : undefined"
    class="flex w-full items-center text-left focus-visible:outline-2 focus-visible:outline-brand"
    :class="[box, flush ? '' : 'px-5']"
    @click="button && $emit('click')"
  >
    <slot name="leading">
      <AppIcon v-if="icon" :src="icon" :class="[roomy ? 'size-6' : 'size-5.5', tone]" />
    </slot>
    <span
      class="flex min-w-0 flex-1 items-center gap-1.5 text-16"
      :class="[roomy ? 'font-bold' : 'font-medium', tone]"
    >
      <slot />
    </span>
    <slot name="trailing" />
    <AppIcon v-if="chevron" :src="chevronRight" class="size-5 text-muted" />
  </component>
</template>
