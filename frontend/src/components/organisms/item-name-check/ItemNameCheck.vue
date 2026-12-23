<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, ref, toRef, useTemplateRef, watch } from 'vue'
import type { components } from '@/api/schema'
import CatalogCandidateSheet from '@/components/organisms/catalog-candidate-sheet/CatalogCandidateSheet.vue'
import DailyLimitSheet from '@/components/organisms/daily-limit-sheet/DailyLimitSheet.vue'
import NameCheckNotice from '@/components/organisms/name-check-notice/NameCheckNotice.vue'
import NameSendNoticeSheet from '@/components/organisms/name-send-notice-sheet/NameSendNoticeSheet.vue'
import { useAiPreferences } from '@/composables/useAiPreferences'
import { useCatalogSuggestion, type CatalogSuggestion } from '@/composables/useCatalogSuggestion'

type CatalogCandidate = components['schemas']['CatalogCandidate']

/**
 * 짐 추가·수정의 이름 칸 아래 이름 확인 흐름(N03, Figma 이름 확인 섹션 1314:7637, log 12/22).
 * [비슷한 품목 찾기] → 후보 고르기, 후보가 없거나 '잘 모르겠어요'면 후보 없음.
 * 실패하면 '분석하지 못했어요'와 [다시 시도]를 보이고, 하루 횟수를 다 썼으면 그 위에 한도 시트도 연다(#515의 `unavailableReason`).
 * 한도 시트의 [직접 입력하기]는 `manual`로 알려 화면이 무게 칸으로 포커스를 옮긴다.
 * 기능이 꺼져 있으면(OFF) 찾기 링크를 숨긴다. 꺼짐은 `off`로 화면에 알려, 이름을 고쳐 이 표시가 다시 그려져도 링크를 숨겨 둔다. 고르면 `choose`로 후보와 이름 바꾸기 동의를 알리고,
 * '잘 모르겠어요'면 null로 알려 고른 품목을 잊게 한다. 화면이 'chosen'으로 돌려주면 '보조배터리로 확인했어요 · 바꾸기'를 보인다. [바꾸기]는 후보 시트를 다시 연다.
 * [바꾸기]로 연 후보 시트는 전에 고른 후보(`chosen`)를 골라 둔다. 짐 이름이 바뀌면 후보 없음과 열린 시트를 닫는다.
 * 짐 이름 전송을 허용하지 않은 계정이면 찾기 전에 전송 안내를 연다. 거절한 사람도 직접 다시 누르면 안내한다(S23 #437).
 * 서버에서 AI를 꺼 두었으면(`available`) 안내 없이 찾기 링크를 숨긴다(#528).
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
const emit = defineEmits<{
  choose: [candidate: CatalogCandidate | null, rename: boolean]
  manual: []
}>()
const open = defineModel<boolean>('open', { default: false })
const off = defineModel<boolean>('off', { default: false })

const { searching, result, found, search } = useCatalogSuggestion(
  toRef(() => props.tripId),
  () => props.name,
  { off },
)
const { preferences, loading, saving, load, choose } = useAiPreferences()
/** 찾은 결과를 알릴 문구. 찾기 전이거나 [그대로 두기]를 눌렀으면 null이다. */
const outcome = ref<'notFound' | 'failed' | 'preferencesFailed' | null>(null)
const sheet = ref(false)
const notice = ref(false)
const limit = ref(false)
/** [직접 입력하기]로 닫는 중이면 이름 확인 대신 무게 칸으로 보낸다. */
let toManual = false
watch(
  () => props.name.trim(),
  () => {
    outcome.value = null
    sheet.value = false
    notice.value = false
    limit.value = false
  },
)

// 시트가 닫히거나 누른 버튼이 사라지면 지금 보이는 첫 버튼([바꾸기]나 [비슷한 품목 찾기])으로 포커스를 옮긴다.
// 꺼짐(OFF)으로 버튼이 모두 사라졌으면 이름 확인 표시 자체로 옮긴다.
const status = useTemplateRef<{ $el: HTMLElement }>('status')
function focusNotice() {
  void nextTick(() => {
    const el = status.value?.$el
    ;(el?.querySelector('button') ?? el)?.focus()
  })
}
watch([sheet, notice, limit], (now, before) => {
  if (!before.some(Boolean) || now.some(Boolean)) return
  if (toManual) void nextTick(() => emit('manual'))
  else focusNotice()
  toManual = false
})
// 시트가 닫히는 그 차례에 inert도 풀려야 포커스를 뒤 화면으로 돌려줄 수 있다.
watch(
  () => sheet.value || notice.value || limit.value,
  (value) => (open.value = value),
  { flush: 'sync' },
)
onBeforeUnmount(() => (open.value = false))

const shown = computed(() => {
  if (props.state === 'chosen') return 'chosen'
  return outcome.value === 'preferencesFailed' ? 'failed' : (outcome.value ?? 'unmatched')
})

// 서버가 먼저 배포되지 않아 값이 없을 때도 꺼짐으로 본다. 모르면서 동의를 받지 않는다.
const textAvailable = () => preferences.value?.available?.text === true

function turnOff() {
  off.value = true
  outcome.value = null
  keepFocus()
}

/** 짐 이름 전송을 허용했으면 바로 찾고, 아니면 안내를 연다. 기다리는 사이 이름이나 방이 바뀌면 그만둔다. */
async function run() {
  if (loading.value || saving.value) return
  const { name, tripId } = props
  const loaded = await load()
  if (name !== props.name || tripId !== props.tripId) return
  if (!loaded) {
    outcome.value = 'preferencesFailed'
    keepFocus()
    return
  }
  if (outcome.value === 'preferencesFailed') outcome.value = null
  if (!textAvailable()) turnOff()
  else if (preferences.value?.textEnabled) await find()
  else notice.value = true
}

async function allow() {
  const saved = await choose('TEXT', true)
  if (!notice.value) return
  if (!textAvailable()) {
    notice.value = false
    turnOff()
  } else if (saved) {
    notice.value = false
    await find()
  }
}

async function decline() {
  if (preferences.value?.textEnabled === false || (await choose('TEXT', false)))
    notice.value = false
}

function outcomeOf({ status }: CatalogSuggestion) {
  if (found.value || status === 'OFF') return null
  return status === 'FAILED' ? 'failed' : 'notFound'
}

function enterManually() {
  toManual = true
  limit.value = false
}

async function find() {
  const next = await search()
  if (!next) {
    sheet.value = false
    return
  }
  sheet.value = found.value
  // 그사이 다른 기기에서 거절했다. 찾기를 숨기지 않고 다시 묻는다.
  if (next.unavailableReason === 'DECLINED') {
    notice.value = true
    return
  }
  outcome.value = outcomeOf(next)
  limit.value = next.unavailableReason === 'DAILY_LIMIT'
  if (next.status === 'OFF') keepFocus()
}

// 누른 버튼이 사라져 포커스가 빠졌을 때만 옮긴다. 기다리는 동안 다른 칸으로 옮겼으면 그대로 둔다.
function keepFocus() {
  const active = document.activeElement
  if (!active || active === document.body || status.value?.$el.contains(active)) focusNotice()
}

// 짐 수정은 저장된 품목으로 'chosen'을 열어 받은 후보 없이 [바꾸기]가 보일 수 있다. 그때는 바로 찾는다(log 12/22 N05).
function change() {
  if (found.value) sheet.value = true
  else void run()
}

function confirm({ candidate, rename }: { candidate: CatalogCandidate | null; rename: boolean }) {
  sheet.value = false
  // 이름을 바꾸면 이름 확인이 사라지므로 포커스를 이름 칸으로 돌려준다. 이름 칸은 이 표시를 감싼 칸에 있다.
  let field = status.value?.$el.parentElement
  while (field && !field.querySelector('input')) field = field.parentElement
  const input = field?.querySelector('input')
  emit('choose', candidate, rename)
  outcome.value = candidate ? null : 'notFound'
  if (candidate && rename) void nextTick(() => input?.focus())
}
</script>

<template>
  <NameCheckNotice
    ref="status"
    :state="shown"
    :preferences-failed="outcome === 'preferencesFailed'"
    :chosen-name="chosen?.name"
    :searchable="!off"
    :busy="searching || loading"
    @search="run"
    @keep="((outcome = null), focusNotice())"
    @change="change"
  />
  <Teleport :to="sheetTo" defer>
    <NameSendNoticeSheet
      v-if="notice"
      :busy="saving"
      @allow="allow"
      @decline="decline"
      @close="notice = false"
    />
    <DailyLimitSheet v-if="limit" @manual="enterManually" @close="limit = false" />
    <CatalogCandidateSheet
      v-if="sheet && result"
      :name="name"
      :candidates="result.candidates"
      :keeps-detail="result.keepsDetail"
      :chosen-id="chosen?.catalogItemId"
      @confirm="confirm"
      @close="sheet = false"
    />
  </Teleport>
</template>
