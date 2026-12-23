<script setup lang="ts">
import { computed, onMounted, useTemplateRef } from 'vue'
import type { components } from '@/api/schema'
import chevronRight from '@/assets/icons/chevron-right.svg'
import { Button } from '@/components/atoms/button'
import AppIcon from '@/components/atoms/app-icon/AppIcon.vue'
import PageHeader from '@/components/molecules/page-header/PageHeader.vue'
import { verdictText, type Location } from '@/utils/carriage'
import {
  CONDITION_LABELS,
  conditionButtonLabel,
  type ConditionField,
  type ItemConditions,
} from '@/utils/itemConditions'
import { carriageReasonRows, carriageSources } from '@/utils/carriageDetail'

type Schemas = components['schemas']

/**
 * 반입 규정 상세(Figma 1471:54605, log 12/23). 짐 추가·수정 위에 덮는 전체 화면이다.
 * 품목 이름과 고른 위치의 판정, 사유 모두, 적용 조건, 규정 출처를 보인다.
 * 서버가 묻는 조건(`fields`)이 있으면 필요 정보와 입력 버튼을 두고, 누르면 edit을 낸다(S25). `route`를 아직 모르면 노선 줄을 뺀다.
 * 닫기와 Esc는 close를 낸다. 뒤 화면을 막고 포커스를 돌려주는 것은 연 쪽이 한다.
 */
const props = defineProps<{
  name: string
  location: Location
  verdict: Schemas['CarriageVerdict']
  route: Schemas['TripSummary']['route'] | null
  fields?: ConditionField[]
  conditions?: ItemConditions | null
}>()
const emit = defineEmits<{ close: []; edit: [] }>()

const needed = computed(() =>
  props.fields?.length
    ? [...props.fields.map((field) => CONDITION_LABELS[field]), '수량'].join(' · ')
    : null,
)
const editLabel = computed(() => conditionButtonLabel(props.fields ?? [], props.conditions ?? null))

const reasons = computed(() => carriageReasonRows(props.verdict))
const sources = computed(() => carriageSources(props.verdict))

const panel = useTemplateRef<HTMLElement>('panel')
onMounted(() => panel.value?.querySelector('button')?.focus())
</script>

<template>
  <div
    ref="panel"
    role="dialog"
    aria-modal="true"
    aria-label="반입 규정 상세"
    class="fixed inset-0 z-10 overflow-y-auto bg-paper"
    @keydown.esc="emit('close')"
  >
    <div class="mx-auto w-full max-w-app">
      <PageHeader title="반입 규정 상세" close @back="emit('close')" />
      <div class="flex flex-col gap-6 px-5 pt-4 pb-safe-6">
        <section class="flex flex-col gap-2 border-b border-line pb-6">
          <h2 class="text-26 font-bold break-words text-ink">{{ name }}</h2>
          <p
            class="text-16 font-bold"
            :class="verdict.result === 'FORBIDDEN' ? 'text-danger' : 'text-brand'"
          >
            {{ verdictText(verdict, location) }}
          </p>
          <ul v-if="reasons.length" class="mt-2 flex flex-col gap-3">
            <li v-for="reason in reasons" :key="reason.key" class="text-14 break-keep text-ink">
              {{ reason.text }}
              <span v-if="reason.note" class="block text-muted">{{ reason.note }}</span>
            </li>
          </ul>
        </section>
        <section class="flex flex-col gap-3 border-b border-line pb-6">
          <h3 class="text-16 font-bold text-ink">적용 조건</h3>
          <dl class="flex flex-col gap-3 text-14">
            <div v-if="route" class="flex justify-between gap-4">
              <dt class="text-muted">노선</dt>
              <dd class="text-ink">{{ route === 'DOMESTIC' ? '국내선' : '국제선' }}</dd>
            </div>
            <div class="flex justify-between gap-4">
              <dt class="text-muted">검사 범위</dt>
              <dd class="text-ink">내가 운반하는 짐</dd>
            </div>
            <div v-if="needed" class="flex justify-between gap-4">
              <dt class="shrink-0 text-muted">필요 정보</dt>
              <dd class="text-right break-keep text-ink">{{ needed }}</dd>
            </div>
          </dl>
        </section>
        <section class="flex flex-col gap-3">
          <h3 class="text-16 font-bold text-ink">규정 출처</h3>
          <dl v-for="source in sources" :key="source.sourceUrl" class="flex flex-col gap-3 text-14">
            <div class="flex justify-between gap-4">
              <dt class="text-muted">공식 자료</dt>
              <!-- 줄 높이는 그대로 두고 누르는 영역만 위아래로 44px까지 넓힌다. -->
              <dd>
                <a
                  :href="source.sourceUrl"
                  target="_blank"
                  rel="noopener noreferrer"
                  class="-my-3 flex items-center gap-1 py-3 font-bold text-brand"
                  >공식 규정 보기<span class="sr-only"> (새 탭)</span
                  ><AppIcon :src="chevronRight" class="size-4"
                /></a>
              </dd>
            </div>
            <div class="flex justify-between gap-4">
              <dt class="text-muted">확인 기준일</dt>
              <dd class="text-ink">{{ source.effectiveDate ?? '확인 전' }}</dd>
            </div>
          </dl>
          <dl v-if="sources.length === 0" class="flex justify-between gap-4 text-14">
            <dt class="text-muted">확인 기준일</dt>
            <dd class="text-ink">확인 전</dd>
          </dl>
          <p class="text-12 break-keep text-muted">
            국내선·국제선 공통 규정만 확인해요. 항공사·경유지·세관 기준은 포함하지 않아요.
          </p>
        </section>
        <Button v-if="editLabel" @click="emit('edit')">{{ editLabel }}</Button>
      </div>
    </div>
  </div>
</template>
