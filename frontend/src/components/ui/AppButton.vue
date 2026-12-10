<script setup lang="ts">
/**
 * Figma Button(21:34) {type=primary|quiet}. 높이 54, 폭은 부모를 채운다. 글자는 단계 A 16 Bold.
 * 누르면 scale(0.97) 160ms ease-out. 잠기면 primary는 line-strong 면에 paper 글자, quiet는 muted 글자.
 * busy는 멱등키 없는 요청을 보내는 동안 쓴다. 네이티브 disabled는 누른 버튼의 포커스를 잃게 하므로
 * aria-disabled·aria-busy로 알리고 클릭은 여기서 막는다. 모양은 잠긴 버튼과 같다.
 */
const {
  variant = 'primary',
  busy = false,
  disabled = false,
} = defineProps<{
  variant?: 'primary' | 'quiet'
  busy?: boolean
  disabled?: boolean
}>()
const emit = defineEmits<{ click: [event: MouseEvent] }>()

function onClick(event: MouseEvent) {
  if (!busy) emit('click', event)
}
</script>

<template>
  <button
    type="button"
    :disabled="disabled"
    :aria-disabled="busy || undefined"
    :aria-busy="busy || undefined"
    class="flex h-13.5 w-full items-center justify-center rounded-md px-4 text-16 font-bold transition-transform duration-160 ease-out focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand active:scale-97 disabled:active:scale-100 aria-disabled:active:scale-100 motion-reduce:transition-none"
    :class="
      variant === 'primary'
        ? 'bg-brand text-on-brand active:bg-brand-press disabled:bg-line-strong disabled:text-paper aria-disabled:bg-line-strong aria-disabled:text-paper aria-disabled:active:bg-line-strong'
        : 'bg-surface text-ink active:bg-line disabled:text-muted aria-disabled:text-muted aria-disabled:active:bg-surface'
    "
    @click="onClick"
  >
    <slot />
  </button>
</template>
