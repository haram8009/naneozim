<script setup lang="ts">
import { computed, watch, onMounted, ref, useTemplateRef } from 'vue'
import { RouterLink } from 'vue-router'
import { api, call } from '@/api/client'
import type { components } from '@/api/schema'
import { Button } from '@/components/atoms/button'
import { Sheet, SheetTitle } from '@/components/molecules/sheet'
import type { useAiPreferences } from '@/composables/useAiPreferences'
import { useTripErrorHandler } from '@/composables/useTripErrorHandler'
import { LOCATION_LABELS } from '@/utils/format'
import AnalysisNoticeSheet from '../analysis-notice-sheet/AnalysisNoticeSheet.vue'
import PhotoUnavailableSheet from '../photo-unavailable-sheet/PhotoUnavailableSheet.vue'
import RecommendationSheet from '../recommendation-sheet/RecommendationSheet.vue'
import { finding, labels, useScan } from './useScan'
import { draft, reviewRows, targetKey } from './photo'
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
watch([phase, offer, allowed], () => title.value?.$el.focus(), { flush: 'post' })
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
async function analyze() {
  const photo = getPhoto()
  if (!photo || busy.value || !allowed.value) return
  busy.value = '사진을 분석하고 있어요.'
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
    } else if (reason || (!result.analysisId && result.rows.length))
      error.value = '지금은 사진을 분석할 수 없어요. 잠시 후 다시 시도해 주세요.'
    else if (!result.rows.length)
      error.value = '짐을 찾지 못했어요. 다시 찍거나 내 짐에서 직접 추가해 주세요.'
    else {
      analysisId.value = result.analysisId!
      rows.value = result.rows.map(draft)
      clear()
    }
  } catch (e) {
    if (!signal.aborted) {
      handleError(e)
      error.value = '사진 분석에 실패했어요.'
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
  <Sheet v-else @close="phase !== 'pending' && emit('close')">
    <SheetTitle ref="title" tabindex="-1">{{
      phase === 'result'
        ? '적용 결과'
        : phase === 'locations'
          ? '신규 짐 보관 위치'
          : phase !== 'review'
            ? '내 짐 적용'
            : rows
              ? '인식 결과 검토'
              : preview
                ? '사진 미리보기'
                : '사진 선택'
    }}</SheetTitle>
    <div class="flex min-h-0 flex-col gap-3 overflow-y-auto py-3 text-14 text-ink-2">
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
        <Button variant="ghost" class="shrink-0" @click="phase = 'review'">검토로 돌아가기</Button>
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
          <p v-if="outcome?.result === 'HELD'">내 짐이 바뀌었어요. 목록에서 다시 확인해 주세요.</p>
          <p v-if="outcome?.result === 'REJECTED'">이름·수량과 반입 규정을 확인해 주세요.</p>
          <details
            v-if="
              outcome &&
              (outcome.findings.length || (outcome.result === 'CREATED' && outcome.itemId !== null))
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
        <template v-if="rows">
          <p role="status">
            확인 필요 {{ results.filter((r) => r.status === '확인 필요').length }}건 · 제외
            {{ results.filter((r) => ['확인 필요', '건너뜀'].includes(r.status)).length }}건
          </p>
          <p v-if="plan.length > 100">한 번에 100건까지 적용할 수 있어요.</p>
          <div
            v-for="({ row, status, candidates, selected, mismatch }, i) in results"
            :key="row.key"
            class="flex flex-col gap-2 rounded-md bg-surface p-3"
          >
            <div class="flex items-center justify-between">
              <strong>{{ status }}</strong>
              <Button size="md" class="px-3" variant="ghost" @click="rows.splice(i, 1)"
                >삭제</Button
              >
            </div>
            <div class="flex gap-2">
              <input
                v-model="row.name"
                aria-label="인식 이름"
                class="h-11 min-w-0 flex-1 rounded-md bg-paper px-3"
                maxlength="20"
                placeholder="짐 이름"
                @input="row.targets = []"
              />
              <input
                v-model.number="row.quantity"
                aria-label="인식 수량"
                class="h-11 w-20 rounded-md bg-paper px-3"
                type="number"
                min="1"
                max="2147483647"
                placeholder="수량"
                @input="row.targets = []"
              />
            </div>
            <p
              v-if="
                !row.quantity ||
                row.quantity < 1 ||
                !Number.isInteger(row.quantity) ||
                row.quantity > 2147483647
              "
            >
              수량을 입력해 주세요.
            </p>
            <template v-if="mismatch">
              <p>{{ mismatch.name }} · 등록 {{ mismatch.quantity }}개, 인식 {{ row.quantity }}개</p>
              <div class="flex gap-2">
                <Button size="md" class="flex-1" @click="row.targets = [targetKey(mismatch)]"
                  >{{ mismatch.quantity }}개 모두 체크</Button
                >
                <Button size="md" variant="ghost" class="flex-1" @click="row.targets = ['skip']"
                  >건너뛰기</Button
                >
              </div>
            </template>
            <p v-for="item in selected" :key="item.id">
              {{ item.name }} · {{ item.quantity }}개 {{ item.checked ? '· 이미 체크' : '' }}
            </p>
            <details>
              <summary class="flex min-h-11 items-center font-bold">
                {{ status === '확인 필요' ? '매칭 대상 선택' : '매칭 변경' }} · 후보
                {{ candidates.length }}개
              </summary>
              <p>기존 짐은 여러 개 고를 수 있어요. 등록 수량은 바뀌지 않아요.</p>
              <select
                v-model="row.targets"
                multiple
                aria-label="매칭 대상"
                class="min-h-11 w-full rounded-md bg-paper p-2"
              >
                <option value="new">신규 짐으로 등록 예정</option>
                <option v-for="item in items" :key="item.id" :value="targetKey(item)">
                  {{ candidates.includes(item) ? '후보 · ' : '' }}{{ item.name }} ·
                  {{ item.quantity }}개 (#{{ item.id }})
                </option>
              </select>
            </details>
          </div>
          <Button
            class="shrink-0"
            variant="secondary"
            @click="rows.push(draft({ name: '', quantity: 1, uncertain: false, candidates: [] }))"
            >누락된 짐 추가</Button
          >
          <Button
            class="shrink-0"
            :disabled="suggesting || !plan.length || plan.length > 100"
            @click="begin(analysisId)"
            >{{
              plan.some((t) => t.input.action === 'CREATE')
                ? '보관 위치 선택'
                : plan.length + '건 적용'
            }}</Button
          >
        </template>
        <template v-else-if="preview">
          <img
            :src="preview"
            alt="분석할 사진"
            class="max-h-72 shrink-0 rounded-md object-contain"
          />
          <p>사진 한 장만 AI에 보내요. 분석 후 삭제해요. 얼굴과 개인정보는 가려 주세요.</p>
          <Button class="shrink-0" @click="analyze">{{
            error ? '다시 시도' : '이 사진 분석하기'
          }}</Button>
        </template>
        <p v-else-if="!cameraHelp">
          카메라 권한이 없으면 브라우저 설정에서 허용하거나 갤러리에서 골라 주세요.
        </p>
        <p v-if="cameraHelp" role="alert">
          브라우저 설정에서 카메라 권한을 허용하거나 갤러리에서 사진을 골라 주세요.
        </p>
        <div class="flex gap-2">
          <Button class="flex-1" variant="secondary" @click="pick(camera)">{{
            preview || rows ? '다시 촬영' : '사진 촬영'
          }}</Button>
          <Button class="flex-1" variant="secondary" @click="pick(gallery)">갤러리에서 선택</Button>
        </div>
      </template>
    </div>
    <Button v-if="phase !== 'pending'" class="shrink-0" variant="ghost" @click="emit('close')">{{
      phase === 'result' ? '완료' : rows ? '검토 종료' : '취소'
    }}</Button>
  </Sheet>
</template>
