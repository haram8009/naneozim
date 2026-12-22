<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, ref, toRef, useTemplateRef, watch } from 'vue'
import type { components } from '@/api/schema'
import CatalogCandidateSheet from '@/components/organisms/catalog-candidate-sheet/CatalogCandidateSheet.vue'
import CatalogConsentSheet from '@/components/organisms/catalog-consent-sheet/CatalogConsentSheet.vue'
import NameCheckNotice from '@/components/organisms/name-check-notice/NameCheckNotice.vue'
import { useCatalogSuggestion } from '@/composables/useCatalogSuggestion'

type CatalogCandidate = components['schemas']['CatalogCandidate']

/**
 * 짐 추가·수정의 이름 칸 아래 이름 확인 흐름(N03, Figma 이름 확인 6장, log 12/22).
 * [비슷한 품목 찾기] → 처음이면 외부 처리 안내 → 후보 고르기, 후보가 없거나 실패하거나 '잘 모르겠어요'면 후보 없음.
 * 기능이 꺼져 있으면(OFF) 찾기 링크를 숨긴다. 꺼짐은 `off`로 화면에 알려, 이름을 고쳐 이 표시가 다시 그려져도 링크를 숨겨 둔다. 고르면 `choose`로 후보와 이름 바꾸기 동의를 알리고,
 * '잘 모르겠어요'면 null로 알려 고른 품목을 잊게 한다. 화면이 'chosen'으로 돌려주면 '보조배터리로 확인했어요 · 바꾸기'를 보인다. [바꾸기]는 후보 시트를 다시 연다.
 * [바꾸기]로 연 후보 시트는 전에 고른 후보(`chosen`)를 골라 둔다. 짐 이름이 바뀌면 후보 없음과 열린 시트를 닫는다.
 * 시트는 이름 칸이 아니라 `sheetTo`(화면이 `main` 밖에 둔 자리)에 그리고, 열린 동안 `open`을 켠다.
 * 화면은 `open`으로 머리글과 `main`을 inert로 막는다(다른 시트와 같다).
 */
const props = withDefaults(
  defineProps<{
    tripId: string
    name: string
    state: 'unmatched' | 'chosen'
    chosen?: CatalogCandidate | null
    sheetTo?: string
  }>(),
  { chosen: null, sheetTo: 'body' },
)
const emit = defineEmits<{ choose: [candidate: CatalogCandidate | null, rename: boolean] }>()
const open = defineModel<boolean>('open', { default: false })
const off = defineModel<boolean>('off', { default: false })

const { consented, consent, searching, result, found, search } = useCatalogSuggestion(
  toRef(() => props.tripId),
  () => props.name,
  { off },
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
// 꺼짐(OFF)으로 버튼이 모두 사라졌으면 이름 확인 표시 자체로 옮긴다.
const notice = useTemplateRef<{ $el: HTMLElement }>('notice')
function focusNotice() {
  void nextTick(() => {
    const el = notice.value?.$el
    ;(el?.querySelector('button') ?? el)?.focus()
  })
}
watch(sheet, (now, before) => {
  if (before && !now) focusNotice()
})
// 시트가 닫히는 그 차례에 inert도 풀려야 포커스를 뒤 화면으로 돌려줄 수 있다.
watch(
  () => sheet.value !== null,
  (value) => (open.value = value),
  { flush: 'sync' },
)
onBeforeUnmount(() => (open.value = false))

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
  // 누른 버튼이 사라져 포커스가 빠졌을 때만 옮긴다. 기다리는 동안 다른 칸으로 옮겼으면 그대로 둔다.
  const active = document.activeElement
  if (
    next.status === 'OFF' &&
    (!active || active === document.body || notice.value?.$el.contains(active))
  )
    focusNotice()
}

function accept() {
  consent()
  void run()
}

// 짐 수정은 저장된 품목으로 'chosen'을 열어 받은 후보 없이 [바꾸기]가 보일 수 있다. 동의 전이면 안내부터 연다(log 12/22 N05).
function change() {
  if (found.value) sheet.value = 'candidates'
  else if (!consented.value) sheet.value = 'consent'
  else void run()
}

function confirm({ candidate, rename }: { candidate: CatalogCandidate | null; rename: boolean }) {
  sheet.value = null
  // 이름을 바꾸면 이름 확인이 사라지므로 포커스를 이름 칸으로 돌려준다. 이름 칸은 이 표시를 감싼 칸에 있다.
  let field = notice.value?.$el.parentElement
  while (field && !field.querySelector('input')) field = field.parentElement
  const input = field?.querySelector('input')
  emit('choose', candidate, rename)
  notFound.value = !candidate
  if (candidate && rename) void nextTick(() => input?.focus())
}
</script>

<template>
  <NameCheckNotice
    ref="notice"
    :state="shown"
    :chosen-name="chosen?.name"
    :searchable="!off"
    :busy="searching && sheet !== 'consent'"
    @search="consented ? run() : (sheet = 'consent')"
    @keep="((notFound = false), focusNotice())"
    @change="change"
  />
  <Teleport :to="sheetTo" defer>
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
      :chosen-id="chosen?.catalogItemId"
      @confirm="confirm"
      @close="sheet = null"
    />
  </Teleport>
</template>
