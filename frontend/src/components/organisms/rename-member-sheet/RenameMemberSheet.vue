<script setup lang="ts">
import { computed, onMounted, ref, useTemplateRef } from 'vue'
import { Button } from '@/components/atoms/button'
import { Field, FieldHint, FieldInput } from '@/components/molecules/field'
import { Sheet, SheetDescription, SheetFooter, SheetTitle } from '@/components/molecules/sheet'

/**
 * 이름 고치기 시트(Figma 1304:5777)와 이미 쓰는 이름(1304:5854). 내 이름이면 제목이 '방에서 쓸 내 이름'이다(시안 members.html).
 * 이름 규칙은 참여와 같다(S3): 앞뒤 공백을 지운 1~10자, 이 방의 다른 멤버와 다른 이름.
 * `takenNames`(다른 멤버 이름과 서버가 중복이라고 돌려준 이름)와 같으면 보내기 전에 칸 아래에 알린다.
 * 열리면 칸에 포커스를 둔다. 요청 중에는 닫지 않는다.
 */
const NAME_MAX = 10
/** 참여 화면(InviteNameView)과 같은 칸 문구. Figma 1304:5854 그대로다. */
const DUPLICATE = '이미 쓰고 있는 이름이에요'

const props = defineProps<{
  currentName: string
  self: boolean
  takenNames: readonly string[]
  busy?: boolean
}>()
const emit = defineEmits<{ save: [name: string]; close: [] }>()

const name = ref(props.currentName)
const trimmed = computed(() => name.value.trim())
const duplicate = computed(() => props.takenNames.includes(trimmed.value))
const canSave = computed(
  () =>
    trimmed.value !== '' &&
    trimmed.value.length <= NAME_MAX &&
    trimmed.value !== props.currentName &&
    !duplicate.value &&
    !props.busy,
)

const field = useTemplateRef<HTMLElement>('field')
onMounted(() => field.value?.querySelector('input')?.focus())

function close() {
  if (!props.busy) emit('close')
}

/** 한글 조합 중 Enter는 마지막 글자가 아직 칸 값에 없으니 보내지 않는다. */
function saveOnEnter(event: KeyboardEvent) {
  if (!event.isComposing) save()
}

function save() {
  if (canSave.value) emit('save', trimmed.value)
}
</script>

<template>
  <Sheet @close="close()">
    <SheetTitle>{{ self ? '방에서 쓸 내 이름' : `${currentName} 님 이름 고치기` }}</SheetTitle>
    <SheetDescription class="mt-2">이 여행방에서만 바뀌어요.</SheetDescription>
    <div ref="field" class="mt-4">
      <Field>
        <FieldInput
          v-model="name"
          :maxlength="NAME_MAX"
          autocomplete="off"
          aria-label="이름"
          :aria-invalid="duplicate"
          :unit="`${trimmed.length}/${NAME_MAX}`"
          @keydown.enter="saveOnEnter"
        />
        <div aria-live="polite" class="contents">
          <FieldHint v-if="duplicate" error>{{ DUPLICATE }}</FieldHint>
        </div>
      </Field>
    </div>
    <SheetFooter class="mt-6.5">
      <Button variant="secondary" class="flex-1" :disabled="busy" @click="close()">취소</Button>
      <Button class="flex-1" :disabled="!canSave" @click="save()">저장</Button>
    </SheetFooter>
  </Sheet>
</template>
