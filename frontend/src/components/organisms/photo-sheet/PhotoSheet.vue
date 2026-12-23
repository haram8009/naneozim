<script setup lang="ts">
import { computed, onMounted, ref, useTemplateRef } from 'vue'
import { api, call } from '@/api/client'
import type { components } from '@/api/schema'
import { Button } from '@/components/atoms/button'
import { Sheet, SheetTitle } from '@/components/molecules/sheet'
import type { useAiPreferences } from '@/composables/useAiPreferences'
import { useTripErrorHandler } from '@/composables/useTripErrorHandler'
import { draft, reviewRows, targetKey } from './photo'
import { usePhotoInput } from './usePhotoInput'

const props = defineProps<{
  tripId: string
  items: components['schemas']['ItemResponse'][]
  ai: ReturnType<typeof useAiPreferences>
}>()
const emit = defineEmits<{ close: [] }>()
const title = useTemplateRef<InstanceType<typeof SheetTitle>>('title')
onMounted(() => title.value?.$el.focus())
const camera = useTemplateRef('camera')
const gallery = useTemplateRef('gallery')
const handleError = useTripErrorHandler()
const rows = ref<ReturnType<typeof draft>[] | null>(null)
const results = computed(() => reviewRows(rows.value ?? [], props.items))
const allowed = computed(() => props.ai.preferences.value?.photoAcknowledged === true)
const { signal, preview, busy, error, clear, pick, select, getPhoto } = usePhotoInput(
  cancelPick,
  () => (rows.value = null),
)
// 다시 고르다 취소하면 미리보기와 고친 결과를 남기고, 남길 것이 없을 때만 내 짐으로 돌아간다.
function cancelPick() {
  if (!rows.value && !preview.value) emit('close')
}
async function analyze() {
  const photo = getPhoto()
  if (!photo || busy.value || !allowed.value) return
  busy.value = '사진을 분석하고 있어요.'
  error.value = ''
  try {
    if (
      !(await props.ai.load()) ||
      !allowed.value ||
      !props.ai.preferences.value?.available?.photo ||
      signal.aborted
    ) {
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
    if (result.unavailableReason)
      error.value = '지금은 사진을 분석할 수 없어요. 잠시 후 다시 시도해 주세요.'
    else if (!result.rows.length)
      error.value = '짐을 찾지 못했어요. 다시 찍거나 내 짐에서 직접 추가해 주세요.'
    else {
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
  <Sheet @close="emit('close')">
    <SheetTitle ref="title" tabindex="-1">{{
      rows ? '인식 결과 검토' : preview ? '사진 미리보기' : '사진 선택'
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
        @cancel="cancelPick"
      />
      <input
        ref="gallery"
        hidden
        type="file"
        accept="image/jpeg,image/png"
        aria-label="갤러리"
        @change="select"
        @cancel="cancelPick"
      />
      <p v-if="busy" role="status">{{ busy }}</p>
      <template v-else>
        <p v-if="error" role="alert">{{ error }}</p>
        <template v-if="rows">
          <p role="status">
            확인 필요 {{ results.filter((r) => r.status === '확인 필요').length }}건 · 내 짐에는
            아직 반영되지 않아요.
          </p>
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
                placeholder="수량"
                @input="row.targets = []"
              />
            </div>
            <p v-if="!row.quantity || row.quantity < 1 || !Number.isInteger(row.quantity)">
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
        </template>
        <template v-else-if="preview">
          <img
            :src="preview"
            alt="분석할 사진"
            class="max-h-72 shrink-0 rounded-md object-contain"
          />
          <p>사진 한 장만 AI에 보내요. 분석 후 삭제해요. 얼굴과 개인정보는 가려 주세요.</p>
          <p v-if="!allowed">허용하면 AI 전송 설정이 켜져요. 보낼 때마다 다시 확인해요.</p>
          <Button
            v-if="!allowed"
            class="shrink-0"
            :disabled="ai.saving.value"
            @click="ai.choose('PHOTO', true)"
            >사진 보내기 허용</Button
          >
          <Button v-else class="shrink-0" @click="analyze">{{
            error ? '다시 시도' : '이 사진 분석하기'
          }}</Button>
        </template>
        <p v-else>카메라 권한이 없으면 브라우저 설정에서 허용하거나 갤러리에서 골라 주세요.</p>
        <div class="flex gap-2">
          <Button class="flex-1" variant="secondary" @click="pick(camera)">{{
            preview || rows ? '다시 촬영' : '사진 촬영'
          }}</Button>
          <Button class="flex-1" variant="secondary" @click="pick(gallery)">갤러리에서 선택</Button>
        </div>
      </template>
    </div>
    <Button class="shrink-0" variant="ghost" @click="emit('close')">{{
      rows ? '검토 종료' : '취소'
    }}</Button>
  </Sheet>
</template>
