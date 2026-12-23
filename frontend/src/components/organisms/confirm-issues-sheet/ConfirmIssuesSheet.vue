<script setup lang="ts">
import { onMounted, computed, ref, useTemplateRef, watch } from 'vue'
import type { components } from '@/api/schema'
import { Button } from '@/components/atoms/button'
import { Sheet, SheetFooter, SheetTitle } from '@/components/molecules/sheet'
import CarriageNotice from '@/components/organisms/carriage-notice/CarriageNotice.vue'
import { carriageNotice, type ConfirmWarningRow } from '@/utils/carriage'

const props = defineProps<{
  rows: ConfirmWarningRow[]
  busy?: boolean
  confirmed?: boolean
  blocked?: boolean
  result?: boolean
}>()
const emit = defineEmits<{
  confirm: []
  cancel: []
  edit: [item: components['schemas']['ItemResponse']]
}>()

const key = ref<string>()
const finished = ref(props.result)
const step = computed(() => props.rows.findIndex((row) => row.key === key.value))
const current = computed(() => props.rows[step.value])
const entry = computed(() => current.value?.entry)
const verdict = computed(() => {
  const location = entry.value?.item.location
  return location ? entry.value?.carriage?.[location] : undefined
})
const cancelButton = useTemplateRef('cancel-button')
onMounted(() => cancelButton.value?.focus())
watch(
  () => current.value?.key,
  () => cancelButton.value?.focus(),
  { flush: 'post' },
)
function skip() {
  key.value = props.rows[step.value + 1]?.key
  if (!key.value) finished.value = true
}
function cancel() {
  if (!props.busy) emit('cancel')
}
</script>

<template>
  <Sheet @close="cancel">
    <SheetTitle aria-live="polite">
      <template v-if="current">{{ step + 1 }} / {{ rows.length }} · {{ current.name }}</template>
      <template v-else-if="finished">{{ blocked ? '미해결 항목이 있어요' : '정리 끝' }}</template>
      <template v-else>확인할 짐이 {{ rows.length }}개 있어요</template>
    </SheetTitle>
    <div class="mt-4 flex min-h-0 flex-col gap-3 overflow-y-auto">
      <template v-if="current">
        <p class="text-14 text-danger">{{ current.reason }}</p>
        <template v-if="verdict?.reasons.length">
          <div v-for="reason in verdict.reasons" :key="reason.code">
            <p
              v-if="
                reason.code === 'QUANTITY_EXCEEDED' &&
                reason.totalQuantity != null &&
                reason.maxQuantity != null
              "
            >
              합계 {{ reason.totalQuantity }}개 · 허용 {{ reason.maxQuantity }}개 ·
              {{ reason.totalQuantity - reason.maxQuantity }}개 초과
            </p>
            <p v-if="reason.code === 'CONDITION_REQUIRED'">추가 정보가 필요해요.</p>
            <CarriageNotice
              v-if="reason.note || reason.sourceUrl"
              :notice="{
                kind: 'rule',
                note: reason.note ?? current.reason,
                effectiveDate: reason.effectiveDate,
                sourceUrl: reason.sourceUrl,
              }"
            />
          </div>
        </template>
        <CarriageNotice v-else-if="verdict" :notice="carriageNotice(verdict)" />
        <template v-if="entry">
          <p class="text-14 text-muted">
            {{
              entry.item.category === 'SHARED'
                ? '공용 짐의 위치를 확인해 주세요.'
                : '위치와 수량을 수정하거나 목록에서 뺄 수 있어요.'
            }}
          </p>
          <Button @click="emit('edit', entry.item)">짐 수정하기</Button>
        </template>
      </template>
      <template v-else>
        <ul>
          <li v-for="row in rows" :key="row.key">
            <button
              type="button"
              :disabled="busy"
              class="flex min-h-11 w-full items-center justify-between gap-3 text-left"
              @click="key = row.key"
            >
              <span class="min-w-0 text-14 font-medium wrap-break-word text-ink">{{
                row.name
              }}</span>
              <span class="shrink-0 text-12 text-danger">{{ row.reason }}</span>
            </button>
          </li>
        </ul>
        <p v-if="blocked" class="text-14 text-danger">확정하기 전에 고칠 짐이 있어요.</p>
        <p v-else-if="rows.length && !confirmed" class="text-12 text-muted">
          그대로 확정해도 나중에 고칠 수 있어요.
        </p>
        <Button v-if="rows.length" :disabled="busy" variant="secondary" @click="key = rows[0]?.key"
          >하나씩 정리하기</Button
        >
      </template>
    </div>
    <SheetFooter class="mt-7">
      <Button
        ref="cancel-button"
        variant="secondary"
        class="flex-1"
        :disabled="busy"
        @click="current ? (key = undefined) : cancel()"
      >
        {{ current ? '목록 보기' : confirmed ? '닫기' : '취소' }}
      </Button>
      <Button v-if="current" class="flex-1" @click="skip">건너뛰기</Button>
      <Button
        v-else-if="!blocked && !confirmed"
        class="flex-1"
        :disabled="busy"
        @click="emit('confirm')"
        >{{ rows.length ? '그대로 확정' : '목록 확정' }}</Button
      >
    </SheetFooter>
  </Sheet>
</template>
