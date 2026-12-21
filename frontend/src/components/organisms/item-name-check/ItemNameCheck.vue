<script setup lang="ts">
import { computed, nextTick, ref, toRef, useTemplateRef, watch } from 'vue'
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
 * '잘 모르겠어요'면 null로 알려 고른 품목을 잊게 한다. 화면이 'chosen'으로 돌려주면 '보조배터리로 확인했어요 · 바꾸기'를 보인다. [바꾸기]는 후보 시트를 다시 연다.
 * 짐 이름이 바뀌면 후보 없음과 열린 시트를 닫는다.
 */
const props = defineProps<{
  tripId: string
  name: string
  state: 'unmatched' | 'chosen'
  chosenName?: string
}>()
const emit = defineEmits<{ choose: [candidate: CatalogCandidate | null, rename: boolean] }>()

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

// 시트가 닫히거나 누른 버튼이 사라지면 지금 보이는 첫 버튼([바꾸기]나 [비슷한 품목 찾기])으로 포커스를 옮긴다.
const notice = useTemplateRef<{ $el: HTMLElement }>('notice')
function focusNotice() {
  void nextTick(() => notice.value?.$el.querySelector('button')?.focus())
}
watch(sheet, (now, before) => {
  if (before && !now) focusNotice()
})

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
  // 이름을 바꾸면 이름 확인이 사라지므로 포커스를 이름 칸으로 돌려준다. 이름 칸은 이 표시를 감싼 칸에 있다.
  // 시트도 이 안에 그려지므로 시트 밖의 입력만 찾는다.
  const outside = (el: Element) =>
    [...el.querySelectorAll('input')].find((i) => !i.closest('[role="dialog"]'))
  let field = notice.value?.$el.parentElement
  while (field && !outside(field)) field = field.parentElement
  emit('choose', candidate, rename)
  notFound.value = !candidate
  if (candidate && rename) void nextTick(() => (field && outside(field))?.focus())
}
</script>

<template>
  <NameCheckNotice
    ref="notice"
    :state="shown"
    :chosen-name="chosenName"
    :searchable="!off"
    :busy="searching && sheet !== 'consent'"
    @search="consented ? run() : (sheet = 'consent')"
    @keep="((notFound = false), focusNotice())"
    @change="change"
  />
  <CatalogConsentSheet
    v-if="sheet === 'consent'"
    :busy="searching"
    @accept="accept"
    @close="searching || (sheet = null)"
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
