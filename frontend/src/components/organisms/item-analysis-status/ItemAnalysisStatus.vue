<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, ref, useTemplateRef, watch } from 'vue'
import type { components } from '@/api/schema'
import chevron from '@/assets/icons/chevron-right.svg'
import CatalogSearchSheet from '@/components/organisms/catalog-search-sheet/CatalogSearchSheet.vue'
import refresh from '@/assets/icons/refresh.svg'
import AppIcon from '@/components/atoms/app-icon/AppIcon.vue'
import AnalysisLimitSheet from '@/components/organisms/analysis-limit-sheet/AnalysisLimitSheet.vue'
import AnalysisNoticeSheet from '@/components/organisms/analysis-notice-sheet/AnalysisNoticeSheet.vue'
import CatalogCandidateSheet from '@/components/organisms/catalog-candidate-sheet/CatalogCandidateSheet.vue'
import NameCheckNotice from '@/components/organisms/name-check-notice/NameCheckNotice.vue'
import { trackBeta } from '@/utils/betaEvents'
import type { AnalysisPhase, ItemAnalysis } from '@/composables/useItemAnalysis'

type CatalogCandidate = components['schemas']['CatalogCandidate']

/**
 * 짐 추가·수정의 이름 칸 아래 자동 분석 표시(S24, Figma F03 물품 등록 1453:8161 · 8340 · 9102 · 8293, 1471:58517).
 * 요청과 전송 선택은 화면의 useItemAnalysis가 하고, 여기서는 상태 한 줄과 이름 확인(1314:7637), 시트 셋을 보인다.
 * - 후보는 저절로 열지 않는다. [비슷한 품목 찾기]를 누르면 받아 둔 후보를 바로 열고, 없으면 다시 분석(`run`)해 온 후보를 연다.
 * - 전송을 고르지 않은 계정이 사전에 없는 이름을 적으면 안내를 연다. 고르지 않고 닫으면 이 화면에서는 저절로 다시 열지 않는다.
 *   거절한 계정에는 '자동 분석 꺼짐'과 [설정]을 보이고, 찾기나 [설정]을 직접 누를 때만 다시 안내한다(log 12/23 '자동 분석의 후보와 전송 안내', "'자동 분석 꺼짐' 옆 [설정]").
 * - 한도 시트는 처음 한 번과 [다시 시도]를 누른 때만 연다.
 * 시트는 `sheetTo`(화면이 `main` 밖에 둔 자리)에 그리고, 열린 동안 `open`을 켜 화면이 머리글과 `main`을 막게 한다.
 */
const props = withDefaults(
  defineProps<{
    tripId: string
    name: string
    phase: AnalysisPhase
    /** 저장을 누르고 기다리는 중인지. 분석이 끝나고 미리보기만 남아도 확인 중이라고 알린다(#806) */
    waiting?: boolean
    result: ItemAnalysis | null
    /** 이름 확인 표시(useItemFormCarriage). 사전에 있거나 항공편이 없으면 null */
    nameCheck: 'unmatched' | 'chosen' | null
    chosen?: CatalogCandidate | null
    caution?: CatalogCandidate | null
    /** 지금 이름이 사전에 있는지. 아직 모르면 null */
    matched?: boolean | null
    /** 짐 이름 전송 선택. 고르지 않았으면 null, 아직 모르면 undefined */
    consent?: boolean | null
    deciding?: boolean
    /** 전송 선택을 계정에 저장한다. 저장했는지를 돌려준다 */
    decide?: (enabled: boolean) => Promise<boolean>
    /** 전송을 거절해 분석하지 않았는지 */
    declined?: boolean
    /** 서버가 분석을 꺼 두었으면 찾기를 숨긴다 */
    off?: boolean
    weightMissing?: boolean
    /** 세 위치의 판정에 더 확인할 것이 없는지 */
    verified?: boolean
    catalogTo?: string
    sheetTo?: string
  }>(),
  {
    chosen: null,
    caution: null,
    matched: null,
    consent: undefined,
    decide: () => Promise.resolve(false),
    sheetTo: 'body',
  },
)
const emit = defineEmits<{
  run: []
  cancel: []
  choose: [candidate: CatalogCandidate | null, rename: boolean]
  dismissCaution: []
  direct: []
}>()
const open = defineModel<boolean>('open', { default: false })

type Sheet = 'candidates' | 'notice' | 'limit' | 'catalog'
const sheet = ref<Sheet | null>(null)
const catalog = useTemplateRef<HTMLButtonElement>('catalog')
const canSearch = computed(
  () =>
    !props.caution &&
    props.phase !== 'ANALYZING' &&
    (props.matched === false || !!props.chosen) &&
    !props.result?.candidates.length,
)
/** [그대로 두기]를 눌렀는지. 이름을 고치면 잊는다. */
const kept = ref(false)
/** 후보 가운데 '잘 모르겠어요'를 골랐거나, 고른 뒤 [바꾸기]로 다시 찾았지만 후보가 없는지. */
const missed = ref(false)
/** 사용자가 눌러서 시작한 분석인지. 끝나면 후보·안내·한도 시트를 바로 연다. */
let asked = false
let noticeClosed = false
let limitSeen = false
/** 찾기를 눌러 연 안내인지. 허용하면 후보까지 이어서 연다. */
let noticeByUser = false
/** 시트가 저절로 떴을 때 쓰고 있던 칸. 닫으면 그 칸으로 포커스를 돌려준다. */
let interrupted: HTMLElement | null = null
/** 시트를 닫으며 포커스를 다른 곳으로 보낸다. 이때는 이 표시로 돌려주지 않는다. */
let focusElsewhere = false

const root = useTemplateRef<HTMLElement>('root')
const settings = useTemplateRef<HTMLElement>('settings')
/** [설정]으로 연 안내인지. 닫으면 [설정]으로 포커스를 돌려준다. */
let fromSettings = false
/**
 * 누른 버튼이 사라졌으면 지금 보이는 첫 버튼으로, 버튼이 없으면 이 표시로 포커스를 옮긴다.
 * [설정]은 찾기보다 앞에 있어, [설정]으로 연 안내를 닫을 때가 아니면 다른 버튼이 없을 때만 고른다.
 */
function focusStatus(toSettings = false) {
  void nextTick(() => {
    const others = [...(root.value?.querySelectorAll('button') ?? [])].filter(
      (button) => button !== settings.value,
    )
    const target = toSettings ? (settings.value ?? others[0]) : (others[0] ?? settings.value)
    ;(target ?? root.value)?.focus()
  })
}
function show(next: Sheet, byUser: boolean) {
  const active = document.activeElement
  interrupted = !byUser && active instanceof HTMLInputElement ? active : null
  if (next === 'catalog') interrupted = catalog.value
  sheet.value = next
}
function showNotice(byUser: boolean) {
  noticeByUser = byUser
  show('notice', byUser)
}
/** 선택만 바꾸러 연 안내라서 허용해도 후보는 열지 않는다. */
function openSettings() {
  noticeByUser = false
  fromSettings = true
  show('notice', true)
}

watch(
  () => props.name.trim(),
  () => {
    kept.value = false
    missed.value = false
    sheet.value = null
    asked = false
  },
)
watch(
  () => props.phase,
  (phase) => {
    const active = document.activeElement
    if (active && active !== root.value && root.value?.contains(active)) {
      void nextTick(() => {
        if (!sheet.value && !root.value?.contains(document.activeElement)) focusStatus()
      })
    }
    if (phase === 'ANALYZING') return
    const byUser = asked
    asked = false
    // 안내를 보는 사이 서버가 전송을 껐다. 허용할 것이 없으니 안내를 닫는다.
    if (phase === 'OFF' && sheet.value === 'notice') sheet.value = null
    if (byUser && props.result?.candidates.length) show('candidates', true)
    else if (byUser && (phase === 'NONE' || phase === 'READY')) missed.value = true
    else if (byUser && phase === 'CONSENT_REQUIRED' && (props.chosen || !props.matched))
      showNotice(true)
    else if (phase === 'LIMITED' && (byUser || !limitSeen)) {
      limitSeen = true
      show('limit', byUser)
    }
  },
)
// 사전에 있는 이름은 AI에 보낼 일이 없어 묻지 않는다. 사전 결과가 전송 선택보다 늦게 와도 연다.
watch(
  () => props.phase === 'CONSENT_REQUIRED' && props.consent === null && props.matched === false,
  (needed) => {
    if (needed && !noticeClosed && !sheet.value) showNotice(false)
  },
)

function run() {
  asked = true
  emit('run')
}
const manual = ref<CatalogCandidate | null>(null)
function search() {
  if (props.chosen && props.chosen === manual.value) {
    show('catalog', true)
    interrupted = null // [바꾸기]는 이름 아래 표시로 포커스를 돌린다.
    return
  }
  trackBeta({ name: 'match_requested', tripId: props.tripId })
  kept.value = false
  missed.value = false
  if (props.result?.candidates.length) show('candidates', true)
  else if (props.phase === 'CONSENT_REQUIRED') showNotice(true)
  else run()
}

async function allow() {
  if (!(await props.decide(true)) || sheet.value !== 'notice') return
  sheet.value = null
  if (noticeByUser) run()
  else emit('run')
}
async function decline() {
  if ((await props.decide(false)) && sheet.value === 'notice') sheet.value = null
}
function closeNotice() {
  noticeClosed = true
  sheet.value = null
}
function direct() {
  focusElsewhere = true
  sheet.value = null
  // 막아 둔 본문이 풀린 뒤에 무게 칸으로 보낸다.
  void nextTick(() => emit('direct'))
}

function confirm({ candidate, rename }: { candidate: CatalogCandidate | null; rename: boolean }) {
  manual.value = sheet.value === 'catalog' ? candidate : null
  focusElsewhere = !!candidate && rename
  sheet.value = null
  missed.value = !candidate
  // 이름을 바꾸면 이 표시가 사라지므로 포커스를 이름 칸으로 돌려준다. 이름 칸은 이 표시를 감싼 칸에 있다.
  const input = root.value?.parentElement?.parentElement?.querySelector('input')
  emit('choose', candidate, rename)
  if (candidate && rename) void nextTick(() => input?.focus())
}

// 시트가 닫히는 그 차례에 inert도 풀려야 포커스를 뒤 화면으로 돌려줄 수 있다.
watch(sheet, (now) => (open.value = now !== null), { flush: 'sync' })
watch(sheet, (now, before) => {
  if (before && !now && !focusElsewhere) {
    const back = interrupted
    if (back) void nextTick(() => back.focus())
    else focusStatus(fromSettings)
  }
  focusElsewhere = false
  if (!now) fromSettings = false
})
onBeforeUnmount(() => (open.value = false))

/** 사전에 있는 이름은 분석이 실패해도 아는 품목이라 알리지 않는다. 고른 뒤 [바꾸기]가 실패한 것은 알린다. */
const failed = computed(
  () =>
    (props.phase === 'FAILED' || props.phase === 'LIMITED') && (!!props.chosen || !props.matched),
)
const line = computed(() => {
  if (props.phase === 'ANALYZING' || props.waiting)
    return { text: '반입 조건 확인 중…', class: 'text-12 text-brand' }
  if (failed.value) return { text: '분석하지 못했어요', class: 'text-12 text-danger' }
  if (props.matched && !props.chosen && props.verified && props.phase !== 'IDLE')
    return { text: '반입 조건 확인 완료', class: 'text-12 text-ok' }
  if (props.declined) return { text: '자동 분석 꺼짐', class: 'text-14 text-muted' }
  if ((props.phase === 'READY' || props.phase === 'NONE') && props.weightMissing)
    return { text: '무게 미입력 1건', class: 'text-12 text-brand' }
  return null
})
const check = computed(() => {
  if (!props.nameCheck) return null
  if (props.nameCheck === 'chosen') return missed.value ? 'notFound' : 'chosen'
  if (failed.value) return null
  const none =
    props.phase === 'NONE' || (props.phase === 'READY' && !props.result?.candidates.length)
  return (missed.value || none) && !kept.value ? 'notFound' : 'unmatched'
})
function dismissCaution() {
  emit('dismissCaution')
  focusStatus()
}
function keep() {
  kept.value = true
  missed.value = false
  focusStatus()
}
</script>

<template>
  <!--
    이름 칸을 떠나는 순간 아래 칸이 움직이면 누르던 칸을 놓친다. 상태 줄 자리는 늘 두고(1453:8118과 8161의 무게 칸 위치가
    같다), 보이던 이름 확인도 분석하는 동안 남긴다.
  -->
  <div ref="root" tabindex="-1" class="flex flex-col gap-2">
    <div class="flex min-h-5 items-center justify-between gap-3">
      <p v-if="line" :class="line.class">{{ line.text }}</p>
      <button
        v-if="phase === 'ANALYZING'"
        type="button"
        class="-my-3 py-3 text-14 font-bold text-brand"
        @click="emit('cancel')"
      >
        분석 취소
      </button>
      <button
        v-else-if="failed && !waiting"
        type="button"
        class="-my-3 flex items-center gap-1 py-3 text-14 font-bold text-brand"
        @click="run"
      >
        <AppIcon :src="refresh" class="size-5" />
        다시 시도
      </button>
      <button
        v-else-if="declined && !waiting"
        ref="settings"
        type="button"
        aria-label="자동 분석 설정"
        class="-mx-3 -my-3 flex items-center gap-1 px-3 py-3 text-14 font-bold text-brand"
        @click="openSettings"
      >
        설정
        <AppIcon :src="chevron" class="-mr-1 size-5" />
      </button>
    </div>
    <!-- 누르기 시작할 때 포커스를 옮기지 않는다. 옮기면 이름 칸의 blur로 분석이 시작돼 버튼이 click 전에 사라진다. -->
    <p v-if="caution" class="text-14 break-keep text-warn-ink">
      {{ caution.name }} 기준으로 반입 조건을 확인해요.
      <button type="button" class="-my-3.5 py-3.5 text-brand" @click="dismissCaution">
        다른 물건이에요
      </button>
    </p>
    <NameCheckNotice
      v-else-if="check"
      :state="check"
      :chosen-name="chosen?.name"
      :searchable="!off"
      :busy="phase === 'ANALYZING'"
      @mousedown.prevent
      @search="search"
      @keep="keep"
      @change="search"
    />
  </div>
  <Teleport :to="catalogTo ?? 'body'" :disabled="!catalogTo" defer>
    <button
      v-if="canSearch"
      ref="catalog"
      type="button"
      class="flex min-h-12 w-full items-center justify-between rounded-md bg-surface px-4 text-14 font-bold text-ink"
      @mousedown.prevent
      @click="show('catalog', true)"
    >
      품목 선택
      <AppIcon :src="chevron" class="size-5 text-muted" />
    </button>
  </Teleport>
  <Teleport :to="sheetTo" defer>
    <CatalogSearchSheet
      v-if="sheet === 'catalog'"
      :name="name"
      :initial-query="chosen?.name"
      @confirm="confirm"
      @close="sheet = null"
    />
    <AnalysisNoticeSheet
      v-if="sheet === 'notice'"
      :busy="deciding"
      @allow="allow"
      @decline="decline"
      @close="closeNotice"
    />
    <AnalysisLimitSheet v-if="sheet === 'limit'" @direct="direct" @close="sheet = null" />
    <CatalogCandidateSheet
      v-if="sheet === 'candidates' && result"
      :name="name"
      :candidates="result.candidates"
      :keeps-detail="result.keepsDetail"
      :chosen-id="chosen?.catalogItemId"
      @confirm="confirm"
      @close="sheet = null"
    />
  </Teleport>
</template>
