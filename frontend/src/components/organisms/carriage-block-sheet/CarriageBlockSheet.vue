<script setup lang="ts">
import { computed, onMounted, toRef, useTemplateRef } from 'vue'
import chevronRight from '@/assets/icons/chevron-right.svg'
import AppIcon from '@/components/atoms/app-icon/AppIcon.vue'
import { Button } from '@/components/atoms/button'
import { Sheet, SheetDescription, SheetFooter, SheetTitle } from '@/components/molecules/sheet'
import CarriageDetail from '@/components/organisms/carriage-detail/CarriageDetail.vue'
import { useCarriageDetail } from '@/composables/useCarriageDetail'
import type { CarriageBlock } from '@/composables/useCarriageBlock'
import { carriageReasonRows } from '@/utils/carriageDetail'
import { withTopicParticle } from '@/utils/josa'

/**
 * 어디에도 실을 수 없어 저장하지 않은 짐(Figma 반입 금지 1471:49601, S25 #443).
 * [관련 규정 보기]는 규정 상세를 시트 위에 열고, 닫으면 시트로 돌아온다.
 * [물품 수정]은 `edit`, [목록으로]는 `leave`를 낸다. 뒤 화면을 막는 것은 연 쪽이 한다.
 */
const props = defineProps<{ tripId: string; block: CarriageBlock }>()
const emit = defineEmits<{ edit: []; leave: [] }>()

const reason = computed(() => carriageReasonRows(props.block.verdict)[0])

const ruleButton = useTemplateRef<HTMLButtonElement>('rule-button')
const editButton = useTemplateRef('edit-button')
onMounted(() => editButton.value?.focus())
const { open, route, show, close } = useCarriageDetail(
  toRef(props, 'tripId'),
  () => true,
  ruleButton,
)
</script>

<template>
  <div>
    <Sheet :inert="open || undefined" @close="emit('edit')">
      <SheetTitle class="break-words"
        >{{ withTopicParticle(block.name) }} {{ block.saved ? '저장할' : '등록할' }} 수
        없어요</SheetTitle
      >
      <SheetDescription v-if="reason" class="mt-2">
        {{ reason.text }}
        <span v-if="reason.note" class="block">{{ reason.note }}</span>
      </SheetDescription>
      <button
        ref="rule-button"
        type="button"
        class="mt-2 flex h-11 items-center gap-1 self-start text-14 font-bold text-brand"
        @click="show"
      >
        관련 규정 보기<AppIcon :src="chevronRight" class="size-4" />
      </button>
      <SheetFooter class="mt-5">
        <Button ref="edit-button" variant="secondary" class="flex-2" @click="emit('edit')"
          >물품 수정</Button
        >
        <Button class="flex-3" @click="emit('leave')">목록으로</Button>
      </SheetFooter>
    </Sheet>
    <CarriageDetail
      v-if="open"
      :name="block.name"
      :location="block.location"
      :verdict="block.verdict"
      :route="route"
      @close="close"
    />
  </div>
</template>
