<script setup lang="ts">
import { computed, onMounted, ref, useId, useTemplateRef, watch } from 'vue'
import type { components } from '@/api/schema'
import { Button } from '@/components/atoms/button'
import Checkbox from '@/components/atoms/checkbox/Checkbox.vue'
import Radio from '@/components/atoms/radio/Radio.vue'
import { Sheet, SheetFooter, SheetTitle } from '@/components/molecules/sheet'
import { withDirection } from '@/utils/josa'

type CatalogCandidate = components['schemas']['CatalogCandidate']

/**
 * 이름 확인 · 후보 고르기(Figma 1314:7845)와 용량 있는 이름(1314:7980), log 12/22.
 * 서버가 준 후보 1~3개 뒤에 '잘 모르겠어요'를 덧붙이고 첫 후보를 골라 둔다. [바꾸기]로 다시 열면(`chosenId`)
 * 전에 고른 후보를 골라 둔다(figma-map '고른 뒤 판정').
 * 이름 바꾸기는 후보 고르기와 따로 묻고 기본으로 꺼 둔다. `keepsDetail`이면(이름에 숫자가 있음)
 * 바꾸면 용량이 사라지므로 묻지 않고 원문을 둔다. 제목도 이름 대신 '어떤 물건인가요?'다.
 * [이 품목으로 확인]은 고른 후보(잘 모르겠어요면 null)와 이름 바꾸기 동의를 알린다.
 */
const props = defineProps<{
  name: string
  candidates: CatalogCandidate[]
  keepsDetail: boolean
  chosenId?: number
}>()
const emit = defineEmits<{
  confirm: [value: { candidate: CatalogCandidate | null; rename: boolean }]
  close: []
}>()

const selectedId = ref<number | null>(
  (
    props.candidates.find((candidate) => candidate.catalogItemId === props.chosenId) ??
    props.candidates[0]
  )?.catalogItemId ?? null,
)
const selected = computed(
  () => props.candidates.find((candidate) => candidate.catalogItemId === selectedId.value) ?? null,
)
const rename = ref(false)
// 고른 후보가 바뀌면 이름 바꾸기 동의를 다시 받는다.
watch(selectedId, () => (rename.value = false))

const title = computed(() =>
  props.keepsDetail ? '어떤 물건인가요?' : `어떤 ${props.name.trim()}인가요?`,
)
/** 따옴표 안 이름에 맞춰 로/으로를 고른다. "이름도 '보조배터리'로 바꾸기" */
const renameLabel = computed(() => {
  if (!selected.value) return ''
  const { name } = selected.value
  return `이름도 '${name}'${withDirection(name).slice(name.length)} 바꾸기`
})

const id = useId()
const group = useTemplateRef<HTMLElement>('group')
onMounted(() => group.value?.querySelector<HTMLInputElement>('input:checked')?.focus())

function confirm() {
  const candidate = selected.value
  emit('confirm', { candidate, rename: candidate !== null && !props.keepsDetail && rename.value })
}
</script>

<template>
  <Sheet :id="id" @close="emit('close')">
    <SheetTitle>{{ title }}</SheetTitle>
    <div ref="group" role="radiogroup" :aria-labelledby="`${id}-title`" class="mt-3 flex flex-col">
      <label
        v-for="option in [...candidates, null]"
        :key="option?.catalogItemId ?? 'unknown'"
        class="flex min-h-13 cursor-pointer items-center gap-3"
      >
        <Radio v-model="selectedId" :name="id" :value="option?.catalogItemId ?? null" />
        <span class="text-16 text-ink">{{ option?.name ?? '잘 모르겠어요' }}</span>
      </label>
    </div>
    <div
      v-if="selected && !keepsDetail"
      class="mt-2 flex items-center gap-3 border-t border-line pt-3"
    >
      <Checkbox :checked="rename" :label="renameLabel" @change="rename = $event" />
      <!-- 상자 밖 글자도 눌러 바꾼다. 이름은 상자의 label이 주므로 글자는 숨긴다. -->
      <span aria-hidden="true" class="cursor-pointer text-16 text-ink" @click="rename = !rename">{{
        renameLabel
      }}</span>
    </div>
    <SheetFooter class="mt-6">
      <Button variant="secondary" class="flex-1" @click="emit('close')">취소</Button>
      <Button class="flex-1" @click="confirm()">이 품목으로 확인</Button>
    </SheetFooter>
  </Sheet>
</template>
