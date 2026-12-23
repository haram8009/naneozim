import { ref } from 'vue'
import type { components } from '@/api/schema'
import { todayInSeoul } from './calendar'
import { APP_VERSION } from './feedback'

const events = [
  'suggestion_requested',
  'suggestion_chosen',
  'invite_view',
  'login_start',
  'login_result',
  'join_saved',
  'trip_saved',
  'invite_share',
  'suggestion_shown',
  'suggestion_saved',
  'match_requested',
  'match_chosen',
  'match_saved',
  'item_added',
  'item_edited',
  'item_deleted',
  'self_assigned',
  'item_checked',
  'list_confirmed',
  'distribution_ready',
  'distribution_preview',
  'distribution_applied',
  'reassigned',
  'baggage_saved',
  'expense_saved',
  'settlement_view',
  'feedback_saved',
  'photo_applied',
] as const
type EventName = (typeof events)[number]
type BetaCohort = components['schemas']['BetaCohort']
/** 방과 관계없거나 아직 멤버가 아닌 사람의 사건. 분류를 보내지 않는다. */
type OutsideName = 'invite_view' | 'login_start' | 'login_result' | 'feedback_saved'
/** 사건이 생긴 방. 만드는 중이라 ID가 없거나 응답에서 막 받았으면 분류를 바로 준다. 방 ID는 보내지 않는다. */
type Room = { tripId: string } | { cohort: BetaCohort | null | undefined }
export type BetaEvent = { name: OutsideName } | ({ name: Exclude<EventName, OutsideName> } & Room)
const keyName = 'beta-session'
const loginKey = 'beta-login'
/** 모든 탭이 함께 보는 무작위 표시. 가명과 무관하고 보내지 않는다. 로그아웃하면 지워 지난 동의를 모두 무효로 한다(#686). */
const sharedKey = 'beta-shared'
let project = ''
let actor = ''
let shared = ''
let channel: BroadcastChannel | undefined
let controller = new AbortController()
const sent = new Set<string>()
const distributed = new Set<string>()
/** 방마다 서버가 알려 준 분류(#707). 분류는 바뀌지 않는다. 방 ID로 찾으므로 다른 방의 분류가 붙지 않는다. */
const cohorts = new Map<string, BetaCohort>()
/** 이 환경에서 분석을 켰는지 확인했는지. 그전에는 `betaAvailable`이 false여도 꺼졌다고 말할 수 없다. */
export const betaChecked = ref(false)
export const betaAvailable = ref(false)
export const betaConsent = ref(false)

/** 방 조회 응답의 분류를 기억한다. 미분류 방(null)과 분류를 모르는 옛 서버(undefined)는 비워 두고 추측하지 않는다. */
export function rememberRoom(tripId: string, cohort: BetaCohort | null | undefined) {
  if (cohort === 'REAL' || cohort === 'DEMO') cohorts.set(tripId, cohort)
}

export function configureBeta(key: string) {
  project = /^phc_[A-Za-z0-9]+$/.test(key) ? key : ''
  betaAvailable.value = !!project
}

function readShared() {
  try {
    return localStorage.getItem(sharedKey) ?? ''
  } catch {
    return ''
  }
}

/** 표시가 없으면 만든다. 저장이 막혀 있으면 빈 값이고, 그때는 열려 있는 탭에만 로그아웃을 알릴 수 있다. */
function joinShared() {
  const found = readShared()
  if (found) return found
  try {
    localStorage.setItem(sharedKey, crypto.randomUUID())
  } catch {
    /* 현재 화면에서만 허용한다. */
  }
  return readShared()
}

/** 동의한 뒤 다른 탭에서 로그아웃했으면 멈춘다. 알림을 받지 못한 탭도 보내기 전에 여기서 걸린다. */
function stopIfLoggedOut() {
  if (actor && readShared() !== shared) setBetaConsent(false)
}

function start(id: string, sharedId: string) {
  actor = id
  shared = sharedId
  betaConsent.value = true
  document.addEventListener('visibilitychange', stopIfLoggedOut)
  channel?.close()
  try {
    channel = new BroadcastChannel(sharedKey)
    channel.onmessage = () => setBetaConsent(false)
  } catch {
    /* 알림이 없어도 보내기 전에 표시를 확인한다. */
  }
}

/** 이 탭의 동의만 바꾼다. */
export function setBetaConsent(allow: boolean) {
  if (allow && betaConsent.value) return
  controller.abort()
  controller = new AbortController()
  sent.clear()
  distributed.clear()
  channel?.close()
  channel = undefined
  document.removeEventListener('visibilitychange', stopIfLoggedOut)
  actor = shared = ''
  betaConsent.value = false
  if (allow && project) start(crypto.randomUUID(), joinShared())
  try {
    sessionStorage.removeItem(keyName)
    sessionStorage.removeItem(loginKey)
    if (actor && shared) sessionStorage.setItem(keyName, [project, actor, shared].join(':'))
  } catch {
    /* 저장이 막혀 있으면 현재 화면에서만 허용한다. */
  }
}

/** 로그아웃·탈퇴한 뒤 모든 탭에서 멈춘다. 기다리지 않고 오류도 내지 않는다. */
export function stopBetaEverywhere() {
  setBetaConsent(false)
  try {
    localStorage.removeItem(sharedKey)
  } catch {
    /* 열려 있는 탭에는 아래에서 알린다. */
  }
  try {
    const notice = new BroadcastChannel(sharedKey)
    notice.postMessage('stop')
    notice.close()
  } catch {
    /* 다른 탭은 보내기 전에 표시를 확인한다. */
  }
}

export async function initBeta() {
  try {
    const { signal } = controller
    const response = await fetch('/beta-key.txt', {
      cache: 'no-store',
      referrerPolicy: 'no-referrer',
    })
    if (!response.ok) return
    configureBeta((await response.text()).trim())
    if (signal.aborted) return
    const [savedProject, saved, savedShared] = (sessionStorage.getItem(keyName) ?? '').split(':')
    if (project && project === savedProject && saved && /^[a-f0-9-]{36}$/.test(saved)) {
      // 닫혀 있거나 다른 주소에 있는 동안 로그아웃했으면 지난 동의를 잇지 않는다.
      if (!savedShared || savedShared !== readShared()) return setBetaConsent(false)
      start(saved, savedShared)
      if (sessionStorage.getItem(loginKey) === actor) {
        sessionStorage.removeItem(loginKey)
        // 인증에서 돌아온 첫 진입만 센다. 로그인 성공 여부는 추측하지 않는다.
        trackBeta({ name: 'login_result' })
      }
    }
  } catch {
    /* 설정이 없으면 분석은 꺼 둔다. */
  } finally {
    betaChecked.value = true
  }
}

// SDK 자동 수집·녹화·재시도 없이 명시한 사건만 보낸다. 중복 검사 키는 메모리에만 둔다.
export function trackBeta(event: BetaEvent, once?: string) {
  send(event, once)
}

// 요청 중 철회했다가 다시 동의해도 이전 요청은 기록하지 않는다.
export function distributionSession() {
  const { signal } = controller
  return () => !!actor && !signal.aborted
}

export function recordApplication(tripId: string, previewId: string, appliedItemIds: number[]) {
  if (!actor || !appliedItemIds.length) return
  trackBeta({ name: 'distribution_applied', tripId }, previewId)
  for (const id of appliedItemIds) distributed.add(tripId + ':' + id)
}

export function onReassignment(
  trip: { id: string; startDate: string } | undefined,
  item: { id: number; version: number; assigneeMemberId: number | null },
  next: number | null | undefined,
) {
  const key = trip?.id + ':' + item.id
  if (!trip || !distributed.has(key) || next === undefined || next === item.assigneeMemberId) return
  const current = distributionSession()
  const { version, assigneeMemberId } = item
  return () => {
    if (!current()) return
    if (next === null) distributed.delete(key)
    else if (assigneeMemberId !== null && trip.startDate > todayInSeoul())
      trackBeta({ name: 'reassigned', tripId: trip.id }, key + ':' + version)
  }
}

// 동의 뒤에 연 작성 화면만 시간을 잰다. 작성 중 철회하면 시간은 버린다.
export function startItemTimer() {
  const session = actor
  const start = performance.now()
  const operation = actor ? crypto.randomUUID() : ''
  return (tripId: string) => {
    if (session && session === actor) {
      const durationSeconds = Math.floor((performance.now() - start) / 1000)
      trackPacking({ name: 'item_added', tripId, durationSeconds }, operation)
    } else trackBeta({ name: 'item_added', tripId })
  }
}

type PackingEvent = { tripId: string } & (
  | {
      name:
        | 'distribution_ready'
        | 'distribution_preview'
        | 'distribution_applied'
        | 'reassigned'
        | 'suggestion_requested'
        | 'suggestion_shown'
        | 'suggestion_chosen'
        | 'suggestion_saved'
        | 'item_edited'
        | 'item_deleted'
    }
  | { name: 'photo_applied'; checkedCount: number }
  | { name: 'item_added'; durationSeconds: number }
)

// 작업 ID는 호출자가 재시도에도 유지한다. 숫자도 원본 객체를 전개하지 않고 새로 만든다.
export function trackPacking(event: PackingEvent, operation: string) {
  if (!operation) return
  if (event.name === 'photo_applied') {
    const { checkedCount } = event
    if (Number.isSafeInteger(checkedCount) && checkedCount >= 0)
      send(event, operation, { checkedCount })
  } else if (event.name === 'item_added') {
    const { durationSeconds } = event
    if (Number.isSafeInteger(durationSeconds) && durationSeconds >= 0)
      send(event, operation, { durationSeconds })
  } else send(event, operation)
}

function send(event: BetaEvent, once?: string, metrics?: Record<string, number>) {
  const { name } = event
  stopIfLoggedOut()
  if (!actor || !project || !events.includes(name)) return
  if (name === 'login_start') {
    try {
      sessionStorage.setItem(loginKey, actor)
    } catch {
      /* 귀환은 연결하지 않는다. */
    }
  }
  if (once) {
    const id = name + ':' + once
    if (sent.has(id)) return
    sent.add(id)
  }
  const cohort =
    'tripId' in event ? cohorts.get(event.tripId) : 'cohort' in event ? event.cohort : undefined
  void fetch('https://us.i.posthog.com/i/v0/e/', {
    method: 'POST',
    credentials: 'omit',
    referrerPolicy: 'no-referrer',
    redirect: 'error',
    signal: controller.signal,
    keepalive: true,
    body: JSON.stringify({
      api_key: project,
      event: name,
      properties: {
        ...metrics,
        ...((cohort === 'REAL' || cohort === 'DEMO') && { betaCohort: cohort }),
        version: APP_VERSION,
        distinct_id: actor,
        $ip: null,
        $process_person_profile: false,
      },
    }),
  }).catch(() => undefined)
}
