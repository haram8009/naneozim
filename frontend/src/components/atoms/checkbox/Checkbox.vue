<script setup lang="ts">
import check from '@/assets/icons/check.svg'
import AppIcon from '@/components/atoms/app-icon/AppIcon.vue'

/**
 * 체크 상자(짐 줄 앞의 챙김 상자, S8). label을 주면 그 이름의 누를 수 있는 체크 상자가 되고 change로 바꿀 값을 알린다.
 * label이 없으면 모양만 보인다(다른 멤버가 가져가는 공용 짐 자리).
 * 상자는 28px이고 누르는 영역은 44px이라 바깥 여백을 음수로 둬서 줄 배치는 그대로다.
 */
const props = defineProps<{ checked: boolean; label?: string }>()
const emit = defineEmits<{ change: [checked: boolean] }>()

/**
 * 바꿀 값을 알리고 상자는 받은 checked로 되돌린다. 화면이 값을 바꾸면 그 값으로 다시 그려진다.
 * 요청 중에 다시 눌러 무시된 경우에도 상자가 보이는 값과 어긋나지 않게 한다.
 */
function onChange(event: Event) {
  const input = event.target as HTMLInputElement
  emit('change', input.checked)
  input.checked = props.checked
}
</script>

<template>
  <label v-if="label" class="-m-2 flex size-11 shrink-0 cursor-pointer items-center justify-center">
    <input
      type="checkbox"
      class="peer sr-only"
      :checked="checked"
      :aria-label="label"
      @change="onChange"
    />
    <span
      aria-hidden="true"
      class="flex size-7 items-center justify-center rounded-sm peer-focus-visible:outline-2 peer-focus-visible:outline-offset-2 peer-focus-visible:outline-brand"
      :class="checked ? 'bg-brand text-on-brand' : 'border-2 border-line-control'"
    >
      <AppIcon v-if="checked" :src="check" class="size-4" />
    </span>
  </label>
  <span
    v-else
    aria-hidden="true"
    class="flex size-7 shrink-0 items-center justify-center rounded-sm"
    :class="checked ? 'bg-brand text-on-brand' : 'border-2 border-line-control'"
  >
    <AppIcon v-if="checked" :src="check" class="size-4" />
  </span>
</template>
