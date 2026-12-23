<script setup lang="ts">
import { onMounted, ref, useTemplateRef, computed, nextTick } from 'vue'
import type { components } from '@/api/schema'
import { Button } from '@/components/atoms/button'
import Checkbox from '@/components/atoms/checkbox/Checkbox.vue'
import { Sheet, SheetTitle } from '@/components/molecules/sheet'
import { formatKg, LOCATION_LABELS } from '@/utils/format'

type Rows = components['schemas']['ItemRecommendationRequest']['rows']
const props = defineProps<{
  items: components['schemas']['ItemRecommendation'][]
  busy: boolean
  startExpanded?: boolean
}>()
const emit = defineEmits<{ decide: [rows: Rows] }>()
const multiple = computed(() => props.items.length > 1)
const expanded = ref(props.startExpanded && multiple.value)
const selected = ref(new Set<number>())
const title = useTemplateRef<InstanceType<typeof SheetTitle>>('title')
function focusTitle() {
  title.value?.$el.focus()
}
onMounted(focusTitle)
function expand() {
  expanded.value = true
  void nextTick(focusTitle)
}
function submit(action: Rows[number]['action']) {
  if (props.busy) return
  emit(
    'decide',
    props.items.map(({ itemId }) => ({
      itemId,
      action:
        expanded.value && !selected.value.has(itemId) && (action === 'SAVE' || action === 'EXCLUDE')
          ? 'LATER'
          : action,
    })),
  )
}
</script>

<template>
  <Sheet @close="submit('DISMISS')">
    <SheetTitle ref="title" tabindex="-1" class="outline-none">
      <template v-if="multiple && !expanded">자주 챙기는 짐 {{ items.length }}개가 있어요</template>
      <template v-else>자주 챙기는 짐에 저장할까요?</template>
    </SheetTitle>
    <fieldset v-if="!multiple || expanded" :disabled="busy" class="min-h-0 overflow-y-auto py-3">
      <div v-for="item in items" :key="item.itemId" class="flex min-h-14 items-center gap-3 py-2">
        <Checkbox
          v-if="multiple"
          :label="item.name"
          :checked="selected.has(item.itemId)"
          @change="$event ? selected.add(item.itemId) : selected.delete(item.itemId)"
        />
        <div class="min-w-0 text-16 wrap-break-word text-ink">
          {{ item.name }} · 여행 {{ item.tripCount }}회
          <p class="text-14 text-muted">
            최근 등록
            {{
              [
                item.quantity + '개',
                item.weightG === null ? null : formatKg(item.weightG),
                item.location && LOCATION_LABELS[item.location],
              ]
                .filter(Boolean)
                .join(' · ')
            }}
          </p>
        </div>
      </div>
      <p v-if="multiple" class="text-14 text-muted">
        고르지 않은 짐은 이번 여행에서 다시 추천하지 않아요.
      </p>
    </fieldset>
    <div class="mt-3 flex gap-2">
      <Button variant="secondary" class="flex-1" :disabled="busy" @click="submit('LATER')"
        >다음에</Button
      >
      <Button v-if="multiple && !expanded" class="flex-1" :disabled="busy" @click="expand"
        >확인하기</Button
      >
      <Button
        v-else
        class="flex-1"
        :disabled="busy || (multiple && !selected.size)"
        @click="submit('SAVE')"
        >{{ multiple ? '선택한 짐 저장' : '저장' }}</Button
      >
    </div>
    <div class="flex gap-2">
      <Button variant="ghost" class="min-w-11" size="md" :disabled="busy" @click="submit('DISMISS')"
        >무시</Button
      >
      <Button
        v-if="!multiple || expanded"
        variant="ghost"
        class="flex-1"
        size="md"
        :disabled="busy || (multiple && !selected.size)"
        @click="submit('EXCLUDE')"
        >{{ multiple ? '선택한 짐 ' : '' }}다시 추천하지 않기</Button
      >
    </div>
  </Sheet>
</template>
