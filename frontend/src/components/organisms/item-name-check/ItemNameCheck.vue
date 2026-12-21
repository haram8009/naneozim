<script setup lang="ts">
import { computed, ref, toRef, watch } from 'vue'
import type { components } from '@/api/schema'
import CatalogCandidateSheet from '@/components/organisms/catalog-candidate-sheet/CatalogCandidateSheet.vue'
import CatalogConsentSheet from '@/components/organisms/catalog-consent-sheet/CatalogConsentSheet.vue'
import NameCheckNotice from '@/components/organisms/name-check-notice/NameCheckNotice.vue'
import { useCatalogSuggestion } from '@/composables/useCatalogSuggestion'

type CatalogCandidate = components['schemas']['CatalogCandidate']

/**
 * 짐 추가·수정의 이름 칸 아래 이름 확인 흐름(N03, Figma 이름 확인 6장, log 12/22).
 * [비슷한 품목 찾기] → 처음이면 외부 처리 안내 → 후보 고르기, 후보가 없거나 실패하거나 '잘 모르겠어요'면 후보 없음.
 * 기능이 꺼져 있으면(OFF) 찾기 링크를 숨긴다. 고르면 `choose`로 후보와 이름 바꾸기 동의를 알리고,
 * 화면이 'chosen'으로 돌려주면 '보조배터리로 확인했어요 · 바꾸기'를 보인다. [바꾸기]는 후보 시트를 다시 연다.
 * 짐 이름이 바뀌면 후보 없음과 열린 시트를 닫는다.
 */
const props = defineProps<{
  tripId: string
  name: string
  state: 'unmatched' | 'chosen'
  chosenName?: string
}>()
const emit = defineEmits<{ choose: [candidate: CatalogCandidate, rename: boolean] }>()

const { consented, consent, searching, result, found, off, search } = useCatalogSuggestion(
  toRef(() => props.tripId),
  () => props.name,
)
const notFound = ref(false)
const sheet = ref<'consent' | 'candidates' | null>(null)
watch(
  () => props.name.trim(),
  () => {
    notFound.value = false
    sheet.value = null
  },
)

const shown = computed(() =>
  props.state === 'chosen' ? 'chosen' : notFound.value ? 'notFound' : 'unmatched',
)

async function run() {
  const next = await search()
  if (!next) {
    sheet.value = null
    return
  }
  notFound.value = !found.value && next.status !== 'OFF'
  sheet.value = found.value ? 'candidates' : null
}

function find() {
  if (consented.value) void run()
  else sheet.value = 'consent'
}

function accept() {
  consent()
  void run()
}

function change() {
  if (found.value) sheet.value = 'candidates'
  else void run()
}

function confirm({ candidate, rename }: { candidate: CatalogCandidate | null; rename: boolean }) {
  sheet.value = null
  if (candidate) emit('choose', candidate, rename)
  else notFound.value = true
}

function closeConsent() {
  if (!searching.value) sheet.value = null
}
</script>

<template>
  <NameCheckNotice
    :state="shown"
    :chosen-name="chosenName"
    :searchable="!off"
    :busy="searching && sheet !== 'consent'"
    @search="find"
    @keep="notFound = false"
    @change="change"
  />
  <CatalogConsentSheet
    v-if="sheet === 'consent'"
    :busy="searching"
    @accept="accept"
    @close="closeConsent"
  />
  <CatalogCandidateSheet
    v-else-if="sheet === 'candidates' && result"
    :name="name"
    :candidates="result.candidates"
    :keeps-detail="result.keepsDetail"
    @confirm="confirm"
    @close="sheet = null"
  />
</template>
