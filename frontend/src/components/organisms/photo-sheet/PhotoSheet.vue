<script setup lang="ts">
import { computed, watch, onMounted, ref, useTemplateRef } from 'vue'
import { RouterLink } from 'vue-router'
import { api, call } from '@/api/client'
import type { components } from '@/api/schema'
import PageHeader from '@/components/molecules/page-header/PageHeader.vue'
import AppIcon from '@/components/atoms/app-icon/AppIcon.vue'
import refresh from '@/assets/icons/refresh.svg'
import { Button } from '@/components/atoms/button'
import { Sheet, SheetTitle } from '@/components/molecules/sheet'
import type { useAiPreferences } from '@/composables/useAiPreferences'
import { useTripErrorHandler } from '@/composables/useTripErrorHandler'
import { LOCATION_LABELS } from '@/utils/format'
import AnalysisNoticeSheet from '../analysis-notice-sheet/AnalysisNoticeSheet.vue'
import PhotoUnavailableSheet from '../photo-unavailable-sheet/PhotoUnavailableSheet.vue'
import RecommendationSheet from '../recommendation-sheet/RecommendationSheet.vue'
import { finding, labels, useScan } from './useScan'
import PhotoReview from './PhotoReview.vue'
import { draft, reviewRows } from './photo'
import { usePhotoInput } from './usePhotoInput'

const props = defineProps<{
  tripId: string
  defaultLocation?: 'CABIN' | 'CHECKED'
  items: components['schemas']['ItemResponse'][]
  ai: ReturnType<typeof useAiPreferences>
}>()
const emit = defineEmits<{ close: []; applied: [] }>()
const title = useTemplateRef<InstanceType<typeof SheetTitle>>('title')
onMounted(() => title.value?.$el.focus())
const page = useTemplateRef('page')
const problem = ref<'empty' | 'failed' | null>(null)
const camera = useTemplateRef('camera')
const gallery = useTemplateRef('gallery')
const handleError = useTripErrorHandler()
const rows = ref<ReturnType<typeof draft>[] | null>(null)
const results = computed(() => reviewRows(rows.value ?? [], props.items))
/** 허용하기 전에는 사진 시트 대신 전송 안내를 보인다. 고른 사진은 남아 허용하면 이어서 보낸다. */
const allowed = computed(() => props.ai.preferences.value?.photoAcknowledged === true)
const { signal, preview, busy, error, cameraHelp, clear, pick, cancel, select, getPhoto } =
  usePhotoInput(cancelPick, () => (rows.value = null))
// 다시 고르다 취소하면 미리보기와 고친 결과를 남기고, 남길 것이 없을 때만 내 짐으로 돌아간다.
function cancelPick() {
  if (!rows.value && !preview.value) emit('close')
}
/** 다시 눌러도 보낼 수 없는 이유. 있으면 사진 시트 대신 그 안내를 보인다. */
const unavailable = ref<'limit' | 'paused' | null>(null)
const analysisId = ref('')
const { plan, batch, additions, failed, counts, cleared, phase, begin, submit, recommendations } =
  useScan(
    () => props.tripId,
    () => results.value,
    signal,
    () => emit('applied'),
    props.defaultLocation,
  )
const { suggestions, busy: suggesting, decide, shown } = recommendations
const offer = ref(false)
watch(suggestions, (items) => {
  if (!items.length) offer.value = false
})
watch(
  [phase, offer, allowed, preview, problem, busy],
  () => {
    if (title.value) title.value.$el.focus()
    else page.value?.focus()
  },
  { flush: 'post' },
)
const creates = computed(() => plan.value.filter((t) => t.input.action === 'CREATE').length)
const checks = computed(
  () =>
    plan.value.filter(
      ({ input }) =>
        input.action === 'CHECK' &&
        props.items.some((item) => item.id === input.itemId && !item.checked),
    ).length,
)
function change(row: ReturnType<typeof draft>) {
  if (!rows.value) return
  const index = rows.value.findIndex((r) => r.key === row.key)
  if (index === -1) rows.value.push(row)
  else rows.value[index] = row
}
const locations = { NONE: '미정', ...LOCATION_LABELS }
const commonLocation = computed(() => {
  const first = additions.value[0]?.input.location
  return additions.value.every(({ input }) => input.location === first) ? (first ?? 'NONE') : ''
})
function setAll(event: Event) {
  const value = (event.target as HTMLSelectElement).value as keyof typeof locations
  for (const t of additions.value) t.input.location = value === 'NONE' ? null : value
}
function restart() {
  if (suggestions.value.length)
    void decide(suggestions.value.map(({ itemId }) => ({ itemId, action: 'DISMISS' })))
  rows.value = null
  phase.value = 'review'
}
async function decline() {
  if (await props.ai.choose('PHOTO', false)) emit('close')
}
function retake() {
  problem.value = null
  pick(camera.value)
}
async function analyze() {
  const photo = getPhoto()
  if (!photo || busy.value || !allowed.value) return
  problem.value = null
  busy.value = '사진 속 짐을 찾고 있어요'
  error.value = ''
  try {
    const loaded = await props.ai.load()
    if (loaded && !props.ai.preferences.value?.available?.photo) {
      unavailable.value = 'paused'
      return
    }
    if (!allowed.value || signal.aborted) return
    if (!loaded) {
      error.value = 'AI 전송 설정을 확인해 주세요.'
      return
    }
    const result = await call(
      api.POST('/trips/{tripId}/items/recognize', {
        params: { path: { tripId: props.tripId } },
        signal,
        body: { image: 'photo.jpg', confirmed: true },
        bodySerializer: (body) => {
          const form = new FormData()
          form.append('image', photo, body.image)
          form.append('confirmed', String(body.confirmed))
          return form
        },
      }),
    )
    if (signal.aborted) return
    const reason = result.unavailableReason
    if (reason === 'DAILY_LIMIT') unavailable.value = 'limit'
    else if (reason === 'BUDGET' || reason === 'DISABLED') unavailable.value = 'paused'
    else if (reason === 'DECLINED') {
      // 그사이 다른 기기에서 거절했다. 새 선택을 받으면 전송 안내로 다시 묻는다.
      await props.ai.load()
      if (allowed.value) error.value = 'AI 전송 설정을 확인해 주세요.'
    } else if (reason || (!result.analysisId && result.rows.length)) problem.value = 'failed'
    else if (!result.rows.length) problem.value = 'empty'
    else {
      analysisId.value = result.analysisId!
      rows.value = result.rows.map(draft)
      clear()
    }
  } catch (e) {
    if (!signal.aborted) {
      handleError(e)
      problem.value = 'failed'
    }
  } finally {
    busy.value = ''
  }
}
</script>
<template>
  <RecommendationSheet
    v-if="offer"
    start-expanded
    :items="suggestions"
    :busy="suggesting"
    @vue:mounted="shown"
    @decide="decide"
  />
  <PhotoUnavailableSheet v-else-if="unavailable" :reason="unavailable" @close="emit('close')" />
  <AnalysisNoticeSheet
    v-else-if="!allowed"
    channel="PHOTO"
    :busy="ai.saving.value"
    @allow="ai.choose('PHOTO', true)"
    @decline="decline"
    @close="emit('close')"
  />
  <template v-else>
    <input
      ref="camera"
      hidden
      type="file"
      capture="environment"
      accept="image/jpeg,image/png"
      aria-label="사진 촬영"
      @change="select"
      @cancel="cancel"
    />
    <input
      ref="gallery"
      hidden
      type="file"
      accept="image/jpeg,image/png"
      aria-label="갤러리"
      @change="select"
      @cancel="cancel"
    />
    <template v-if="preview">
      <div
        ref="page"
        role="dialog"
        aria-modal="true"
        :aria-label="busy ? '사진 분석 중' : '사진 확인'"
        :inert="!!problem"
        tabindex="-1"
        @keydown.esc="emit('close')"
        class="fixed inset-0 z-10 mx-auto flex max-w-app flex-col bg-paper outline-none"
      >
        <PageHeader close :title="busy ? '사진 분석 중' : '사진 확인'" @back="emit('close')" />
        <div class="flex min-h-0 flex-1 flex-col overflow-y-auto overscroll-contain px-5 pt-11.5">
          <div
            class="relative aspect-175/207 photo-frame shrink-0 overflow-hidden rounded-lg bg-surface"
          >
            <img :src="preview" alt="분석할 사진" class="size-full object-contain" />
            <div aria-hidden="true" class="pointer-events-none absolute inset-5 text-paper">
              <span class="absolute top-0 left-0 size-6 rounded-tl-sm border-t-3 border-l-3" />
              <span class="absolute top-0 right-0 size-6 rounded-tr-sm border-t-3 border-r-3" />
              <span class="absolute bottom-0 left-0 size-6 rounded-bl-sm border-b-3 border-l-3" />
              <span class="absolute right-0 bottom-0 size-6 rounded-br-sm border-r-3 border-b-3" />
            </div>
            <div
              v-if="busy"
              aria-hidden="true"
              class="scan absolute inset-x-4 top-3/7 h-0.75 rounded-pill bg-brand"
            />
          </div>
          <h2 role="status" class="mt-7 text-18 font-bold">{{ busy || '사진 미리보기' }}</h2>
          <p class="mt-2 text-14 text-muted">분석을 마치거나 취소하면 사진을 삭제해요.</p>
          <p v-if="error" role="alert" class="mt-2 text-14 text-danger">{{ error }}</p>
          <p v-if="cameraHelp" role="alert" class="mt-2 text-14 text-muted">
            브라우저 설정에서 카메라 권한을 허용하거나 갤러리에서 사진을 골라 주세요.
          </p>
          <div v-if="!busy" class="mt-auto flex gap-2.5 pt-5">
            <Button variant="secondary" class="flex-1 shrink-0" @click="pick(camera)"
              >다시 촬영하기</Button
            >
            <Button variant="secondary" class="flex-1 shrink-0" @click="pick(gallery)"
              >다른 사진 선택</Button
            >
          </div>
        </div>
        <footer class="flex shrink-0 flex-col px-5 pt-9.5 pb-safe-9">
          <Button v-if="busy" variant="secondary" @click="emit('close')">분석 취소</Button>
          <Button v-else @click="analyze">이 사진으로 짐 확인하기</Button>
        </footer>
      </div>
      <Sheet v-if="problem" class="pb-safe-9" @close="problem = null">
        <div
          aria-hidden="true"
          class="mx-auto -mt-4 mb-6 h-1 w-10 shrink-0 rounded-pill bg-line-strong"
        />
        <div role="alert">
          <SheetTitle ref="title" tabindex="-1">{{
            problem === 'empty' ? '짐을 찾지 못했어요' : '사진을 분석하지 못했어요'
          }}</SheetTitle>
          <p class="mt-3 text-16 text-ink-2">
            {{
              problem === 'empty'
                ? '물건이 겹치지 않게 놓고 다시 촬영해 주세요.'
                : '연결 상태를 확인한 뒤 다시 시도해 주세요.'
            }}
          </p>
        </div>
        <div class="mt-9 flex gap-2.5">
          <template v-if="problem === 'empty'">
            <RouterLink
              class="flex h-13.5 flex-2 items-center justify-center rounded-md bg-surface font-bold"
              :to="{ name: 'my-item-create', params: { tripId } }"
              >직접 등록</RouterLink
            >
            <Button class="flex-3" @click="retake">다시 촬영</Button>
          </template>
          <template v-else>
            <Button variant="secondary" class="flex-2" @click="problem = null">취소</Button>
            <Button class="flex flex-3 items-center justify-center gap-1" @click="analyze"
              ><AppIcon :src="refresh" class="size-5" />다시 시도</Button
            >
          </template>
        </div>
      </Sheet>
    </template>
    <PhotoReview
      v-else-if="rows && phase === 'review'"
      :results="results"
      :items="items"
      :total="plan.length"
      :checks="checks"
      :creates="creates"
      :disabled="suggesting || !!busy"
      @apply="begin(analysisId)"
      @change="change"
      @remove="(key) => (rows = rows!.filter((r) => r.key !== key))"
      @close="emit('close')"
      @camera="pick(camera)"
      @gallery="pick(gallery)"
    >
      <p v-if="error" role="alert">{{ error }}</p>
      <p v-if="cameraHelp" role="alert">
        브라우저 설정에서 카메라 권한을 허용하거나 갤러리에서 사진을 골라 주세요.
      </p>
      <p v-if="busy" role="status">{{ busy }}</p>
    </PhotoReview>
    <Sheet v-else @close="phase !== 'pending' && emit('close')">
      <SheetTitle ref="title" tabindex="-1">{{
        phase === 'result'
          ? '적용 결과'
          : phase === 'locations'
            ? '신규 짐 보관 위치'
            : phase !== 'review'
              ? '내 짐 적용'
              : '사진 선택'
      }}</SheetTitle>
      <div class="flex min-h-0 flex-col gap-3 overflow-y-auto py-3 text-14 text-ink-2">
        <template v-if="phase === 'locations'">
          <p>
            새 짐의 보관 위치를 확인해 주세요. 적용하면 표시된 위치로 등록되고 목록 확정이 해제돼요.
          </p>
          <label
            >전체 보관 위치
            <select
              class="h-11 w-full bg-surface"
              aria-label="전체 보관 위치"
              :value="commonLocation"
              @change="setAll"
            >
              <option disabled value="">개별 설정</option>
              <option v-for="(label, key) in locations" :key="key" :value="key">{{ label }}</option>
            </select>
          </label>
          <label v-for="{ input, name } in additions" :key="input.clientRowId"
            >{{ name }} · {{ input.quantity }}개
            <select
              v-model="input.location"
              class="h-11 w-full bg-surface"
              :aria-label="name + ' 보관 위치'"
            >
              <option
                v-for="(label, key) in locations"
                :key="key"
                :value="key === 'NONE' ? null : key"
              >
                {{ label }}
              </option>
            </select>
          </label>
          <Button class="shrink-0" @click="submit">{{ batch.length }}건 적용</Button>
          <Button variant="ghost" class="shrink-0" @click="phase = 'review'"
            >검토로 돌아가기</Button
          >
        </template>
        <p v-else-if="phase === 'pending'" role="status">내 짐에 적용하고 있어요.</p>
        <template v-else-if="phase === 'retry'">
          <p role="alert">적용 결과를 받지 못했어요.</p>
          <Button @click="submit">같은 요청 다시 시도</Button>
        </template>
        <template v-else-if="phase === 'result'">
          <p v-if="cleared">목록 확정이 해제됐어요.</p>
          <strong role="status">{{
            counts.map((c) => c.label + ' ' + c.count + '건').join(' · ')
          }}</strong>
          <div v-for="{ input, name, outcome } in batch" :key="input.clientRowId">
            {{ name }} · {{ outcome && labels[outcome.result] }}
            <p v-if="outcome?.result === 'HELD'">
              내 짐이 바뀌었어요. 목록에서 다시 확인해 주세요.
            </p>
            <p v-if="outcome?.result === 'REJECTED'">이름·수량과 반입 규정을 확인해 주세요.</p>
            <details
              v-if="
                outcome &&
                (outcome.findings.length ||
                  (outcome.result === 'CREATED' && outcome.itemId !== null))
              "
            >
              <summary class="min-h-11">추가 정보</summary>
              {{ outcome.findings.map(finding).join(' · ') }}
              <RouterLink
                v-if="outcome.result === 'CREATED' && outcome.itemId !== null"
                class="flex min-h-11 items-center font-bold underline"
                :to="{ name: 'my-item-edit', params: { tripId, itemId: outcome.itemId } }"
                >{{ name }} 정보 수정</RouterLink
              >
            </details>
          </div>
          <Button
            v-if="suggestions.length"
            class="shrink-0"
            :disabled="suggesting"
            @click="offer = true"
            >자주 챙기는 짐 {{ suggestions.length }}개 확인하기</Button
          >
          <Button v-if="failed.length" class="shrink-0" :disabled="suggesting" @click="submit"
            >실패한 짐만 다시 시도</Button
          >
          <Button variant="secondary" class="shrink-0" :disabled="suggesting" @click="restart"
            >다른 사진</Button
          >
        </template>
        <template v-else-if="phase === 'expired'">
          <p role="alert">적용할 수 없어요. 사진을 다시 분석해 주세요.</p>
          <Button @click="restart">다른 사진</Button>
        </template>
        <p v-else-if="busy" role="status">{{ busy }}</p>
        <template v-else>
          <p v-if="error" role="alert">{{ error }}</p>
          <p v-if="!cameraHelp">
            카메라 권한이 없으면 브라우저 설정에서 허용하거나 갤러리에서 골라 주세요.
          </p>
          <p v-if="cameraHelp" role="alert">
            브라우저 설정에서 카메라 권한을 허용하거나 갤러리에서 사진을 골라 주세요.
          </p>
          <div class="flex gap-2">
            <Button class="flex-1" variant="secondary" @click="pick(camera)">사진 촬영</Button>
            <Button class="flex-1" variant="secondary" @click="pick(gallery)"
              >갤러리에서 선택</Button
            >
          </div>
        </template>
      </div>
      <Button v-if="phase !== 'pending'" class="shrink-0" variant="ghost" @click="emit('close')">{{
        phase === 'result' ? '완료' : '취소'
      }}</Button>
    </Sheet>
  </template>
</template>

<style scoped>
.photo-frame {
  /* 390×844에서는 350×414, 짧은 화면에서는 두 줄의 버튼을 위한 공간을 둔다. */
  max-height: clamp(12rem, 100dvh - 25rem - env(safe-area-inset-bottom), 50dvh);
}
@media (prefers-reduced-motion: no-preference) {
  .scan {
    animation: scan 1.7s ease-in-out infinite alternate;
  }
}
@keyframes scan {
  from {
    top: 6%;
  }
  to {
    top: 94%;
  }
}
</style>
