<script setup lang="ts">
import { provide, ref, useId, useTemplateRef } from 'vue'
import { sheetKey } from '.'

/**
 * 화면 아래에서 올라오는 시트. 바깥 막(scrim)과 패널을 그리고, Esc나 바깥을 누르면 close를 낸다.
 * 요청 중에 닫지 않으려면 부르는 쪽이 close를 받아 막는다. 처음 포커스도 부르는 쪽이 정한다.
 * 넘긴 속성(class, @submit …)은 패널이 받는다. `as="form"`이면 패널이 폼이 된다.
 * `inset`을 끄면 패널의 좌우 여백을 빼서, 안쪽 칸이 스크롤 영역까지 여백을 직접 준다.
 * `id`를 주면 제목 id가 `<id>-title`이 되어, 시트 안의 다른 요소도 제목을 이름으로 쓸 수 있다.
 * `peek`이면 내용이 길어도 위에 뒤 화면을 84px 남긴다(초기 짐 고르기 · 참여 직후 1314:5713).
 */
defineOptions({ inheritAttrs: false })
const props = withDefaults(
  defineProps<{ as?: 'div' | 'form'; inset?: boolean; id?: string; peek?: boolean }>(),
  {
    as: 'div',
    inset: true,
  },
)
const emit = defineEmits<{ close: [] }>()

const id = props.id ?? useId()

const hasDescription = ref(false)
provide(sheetKey, { titleId: `${id}-title`, descriptionId: `${id}-description`, hasDescription })

const panel = useTemplateRef<HTMLElement>('panel')
defineExpose({ panel })
</script>

<template>
  <div
    class="fixed inset-0 z-10 mx-auto flex max-w-app items-end bg-scrim"
    :class="{ 'pt-21': props.peek }"
    @click.self="emit('close')"
    @keydown.esc="emit('close')"
  >
    <component
      :is="props.as"
      ref="panel"
      role="dialog"
      aria-modal="true"
      :aria-labelledby="`${id}-title`"
      :aria-describedby="hasDescription ? `${id}-description` : undefined"
      class="flex max-h-full w-full flex-col rounded-t-sheet bg-paper pt-7 pb-safe-6"
      :class="{ 'px-5': props.inset }"
      v-bind="$attrs"
    >
      <slot />
    </component>
  </div>
</template>
