import { delay, http, HttpResponse } from 'msw'
import type { components } from '../api/schema'

type Item = components['schemas']['ItemResponse']

type SuggestedItem = components['schemas']['SuggestedItem']

function suggested(
  catalogItemId: number,
  name: string,
  category: SuggestedItem['category'],
  recommended = false,
  carriageCaution = false,
): SuggestedItem {
  return { catalogItemId, name, category, quantity: 1, recommended, carriageCaution }
}

/** 6월 오키나와(국제) 짐 제안(Figma 초기 짐 고르기 · 추천 있음 1314:5111). 분류별로 기본 짐, 추천 짐 순서. */
export const mockPackingSuggestion = {
  status: 'READY',
  items: [
    suggested(1, '상비약', 'SHARED'),
    suggested(2, '멀티탭', 'SHARED'),
    suggested(3, '물티슈', 'SHARED'),
    suggested(4, '지퍼백', 'SHARED'),
    suggested(5, '멀티 어댑터', 'SHARED'),
    suggested(6, '모기 기피제', 'SHARED', true),
    suggested(7, '돗자리', 'SHARED', true),
    suggested(11, '여권', 'REQUIRED'),
    suggested(12, '휴대폰 충전기', 'REQUIRED'),
    suggested(13, '지갑', 'REQUIRED'),
  ],
} satisfies components['schemas']['PackingSuggestionResponse']

export const mockSavedCandidate = (id: number): components['schemas']['InitialCandidate'] => ({
  source: 'FAVORITE',
  favoriteId: id,
  catalogItemId: null,
  name: '저장 ' + id,
  quantity: 1,
  location: 'CABIN',
  selected: true,
  alreadyAdded: false,
  carriageCaution: false,
})

/** 6월 오키나와 3박의 고를 개인 짐(Figma 참여 직후 1314:5713). 추천 짐, 기본 짐 순서. */
export const mockInitialItems = {
  pending: true,
  items: [
    ...[
      '반바지',
      '휴대용 선풍기',
      '우비',
      '슬리퍼',
      '모자',
      '선글라스',
      '수영복',
      '래시가드',
      '샌들',
      '방수팩',
      '아쿠아슈즈',
    ].map((name, i) => ({
      catalogItemId: 101 + i,
      name,
      category: 'PERSONAL' as const,
      quantity: 1,
      recommended: true,
      carriageCaution: name === '휴대용 선풍기',
    })),
    ...(
      [
        ['상의', 3],
        ['하의', 1],
        ['속옷', 3],
        ['양말', 3],
        ['잠옷', 1],
        ['세면도구', 1],
        ['스킨케어', 1],
        ['선크림', 1],
        ['보조배터리', 1],
        ['우산', 1],
        ['이어폰', 1],
      ] as const
    ).map(([name, quantity], i) => ({
      catalogItemId: 201 + i,
      name,
      category: 'PERSONAL' as const,
      quantity,
      recommended: false,
      carriageCaution: name === '보조배터리',
    })),
  ],
} satisfies components['schemas']['InitialItemsResponse']

/** 개발 서버에서 방을 만들거나 참여하면 개인 짐을 아직 고르지 않은 상태가 되고, 고르면 끝난다. */
let initialItemsPending = false

/** AI 전송 설정(#437). 처음에는 둘 다 고르지 않았고, 새로고침할 때까지 바꾼 값을 기억한다. */
const mockAiPreferences: components['schemas']['AiPreferencesResponse'] = {
  textEnabled: null,
  photoAcknowledged: null,
  noticeVersion: { text: 2, photo: 1 },
  available: { text: true, photo: true },
}
/**
 * 짐 자동 분석(S24). 사전에 있는 이름은 `MATCHED`, '배터리'는 후보와 AI 무게, 그 밖은 `NONE`이다.
 * 전송을 허용하지 않았으면 사전에 없는 이름은 `CONSENT_REQUIRED`다.
 */
export function mockItemAnalysis(name: string, allowed = true) {
  const { catalogMatched, estimatedWeightG, carriage } = mockCarriagePreview(name)
  const base = { clientRowId: 'item', keepsDetail: /\d/.test(name), availability: carriage }
  if (catalogMatched) {
    return {
      ...base,
      status: 'MATCHED',
      catalogItem: { catalogItemId: 1, name },
      candidates: [],
      unitWeightG: estimatedWeightG,
      weightSource: 'CATALOG',
    } satisfies components['schemas']['ItemAnalysis']
  }
  const found = allowed && name.includes('배터리')
  return {
    ...base,
    status: !allowed ? 'CONSENT_REQUIRED' : found ? 'READY' : 'NONE',
    catalogItem: null,
    candidates: found ? [{ catalogItemId: 2301, name: '보조배터리', unitWeightG: 200 }] : [],
    unitWeightG: found ? 180 : null,
    weightSource: found ? 'AI' : 'UNKNOWN',
  } satisfies components['schemas']['ItemAnalysis']
}

let aiPreferences = mockAiPreferences

/** 테스트마다 가짜 서버의 상태를 처음으로 돌린다(테스트 설정이 부른다). */
export function resetMockState() {
  const { me, sharedItems } = mockTripHome(demo.trip.id)
  Object.assign(demo, { me, sharedItems })
  initialItemsPending = false
  aiPreferences = mockAiPreferences
}

export const mockMe = {
  lastTripId: null,
  email: null,
} satisfies components['schemas']['MeResponse']

/** 내 여행(Figma 1394:7190의 예시, 2026-12-22 기준). 서버처럼 출발일이 빠른 순이다. */
export const mockMyTrips = {
  trips: [
    myTrip('taipeiTrip_1', '타이베이', 'INTERNATIONAL', '2026-06-12', '2026-06-16', -193, 2),
    myTrip('busanTrip_12', '부산', 'DOMESTIC', '2026-10-09', '2026-10-11', -74, 5),
    myTrip('tokyoTrip_42', '도쿄', 'INTERNATIONAL', '2026-12-21', '2026-12-24', -1, 4),
    myTrip('osakaTrip_12', '오사카', 'INTERNATIONAL', '2027-01-15', '2027-01-18', 24, 4),
    myTrip('jejuTrip_123', '제주', 'DOMESTIC', '2027-03-05', '2027-03-07', 73, 3),
  ],
} satisfies components['schemas']['MyTripsResponse']

function myTrip(
  id: string,
  destination: string,
  route: components['schemas']['Route'],
  startDate: string,
  endDate: string,
  dDay: number,
  memberCount: number,
) {
  return {
    trip: { id, destination, route, startDate, endDate, dDay, betaCohort: 'REAL' as const },
    memberCount,
    isHost: false,
  }
}

/** 공용 짐 한 줄. 쓰지 않는 필드는 null(api.md 짐). */
function sharedItem(
  id: number,
  name: string,
  weightG: number | null,
  assigneeMemberId: number | null,
  checked = false,
  weightEstimated = false,
): Item {
  return {
    id,
    category: 'SHARED',
    name,
    quantity: 1,
    weightG,
    weightEstimated,
    location: 'CABIN',
    checked,
    version: 0,
    visible: null,
    needsPurchase: false,
    assigneeMemberId,
    purchaseExpense: null,
    catalogItem: null,
    conditions: null,
  }
}

/** 홈의 멤버 카드 하나. 시온(1)이 방장이다. */
function homeMember(
  memberId: number,
  name: string,
  [checkedCount, totalCount]: [number, number],
  bagRemainingPercent: number | null,
  confirmed = false,
): components['schemas']['HomeMember'] {
  return {
    memberId,
    name,
    isHost: memberId === 1,
    progress: { checkedCount, totalCount },
    hasUncheckedRequired: !confirmed,
    confirmed,
    bagRemainingPercent,
  }
}

/**
 * Figma 여행방 홈(1127:6040)과 챙긴 짐 펼침(1127:6334)의 예시. 보는 사람은 시온(1).
 * 날짜는 Figma(12/3–6)와 달리 D-3과 맞게 12/10 기준으로 둔다.
 */
export function mockTripHome(tripId: string) {
  return {
    trip: {
      id: tripId,
      destination: '도쿄',
      route: 'INTERNATIONAL',
      startDate: '2026-12-13',
      endDate: '2026-12-16',
      dDay: 3,
      betaCohort: 'REAL',
    },
    me: { memberId: 1, isHost: true },
    members: [
      homeMember(1, '시온', [5, 9], 74),
      homeMember(2, '하람', [8, 25], 63),
      homeMember(3, '민지', [7, 9], 59, true),
      homeMember(4, '준호', [4, 23], 84),
    ],
    sharedItems: [
      sharedItem(1, '멀티탭', 400, null, false, true),
      sharedItem(2, '구급상자', 600, null, false, true),
      sharedItem(3, '110V 어댑터', 100, 1),
      sharedItem(4, '헤어드라이어', 600, 2),
      sharedItem(5, '블루투스 스피커', 500, 4),
      sharedItem(6, '포켓 와이파이', 200, 1, true),
      sharedItem(7, '세면도구', 800, 3, true),
      sharedItem(8, '우산', 400, 3, true),
    ],
    sharedProgress: { checkedCount: 3, totalCount: 8 },
    tripAmountWon: 1284000,
  } satisfies components['schemas']['TripHomeResponse']
}

/** 세 위치 모두 실을 수 있는 반입 판정. 화면은 아직 판정을 그리지 않는다(S10·S19). */
const allowedEverywhere: components['schemas']['CarriageByLocation'] = {
  CABIN: { result: 'ALLOWED', note: null, sourceUrl: null, effectiveDate: null, reasons: [] },
  CHECKED: { result: 'ALLOWED', note: null, sourceUrl: null, effectiveDate: null, reasons: [] },
  ON_BODY: { result: 'ALLOWED', note: null, sourceUrl: null, effectiveDate: null, reasons: [] },
}

/** 내 짐 한 줄. 공용 짐은 내가 가져가는 것(시온, 1)만 온다. */
function myItem(
  id: number,
  category: Item['category'],
  name: string,
  weightG: number | null,
  location: Item['location'],
  checked = false,
  weightEstimated = true,
): components['schemas']['MyItem'] {
  return {
    item: {
      id,
      category,
      name,
      quantity: 1,
      weightG,
      weightEstimated,
      location,
      checked,
      version: 0,
      visible: category === 'PERSONAL' ? false : null,
      needsPurchase: category === 'SHARED' ? false : null,
      assigneeMemberId: category === 'SHARED' ? 1 : null,
      purchaseExpense: null,
      catalogItem: mockCatalogItem(name),
      conditions: null,
    },
    carriage: allowedEverywhere,
  }
}

/**
 * Figma 내 짐 · 종류별(1127:4922)의 예시: 공용 2 / 필수 3 / 개인 4.
 * 공용 짐은 홈에서 시온이 가져가는 두 개, 챙긴 짐은 홈의 시온 진행률(5/9)과, 무게는 내 가방 칸(기내 0.6 / 7kg, 위탁 3.5 / 15kg)과 맞춘다.
 */
export function mockMyItems() {
  return {
    items: [
      myItem(3, 'SHARED', '110V 어댑터', 100, 'CABIN', false, false),
      myItem(6, 'SHARED', '포켓 와이파이', 200, 'CABIN', true, false),
      myItem(101, 'REQUIRED', '여권', 100, 'ON_BODY', true),
      myItem(102, 'REQUIRED', '상비약', 200, 'CHECKED'),
      myItem(103, 'REQUIRED', '충전기', 100, 'CABIN', true),
      myItem(201, 'PERSONAL', '보조배터리 10000mAh', 200, 'CABIN'),
      myItem(202, 'PERSONAL', '옷', 2000, 'CHECKED'),
      myItem(203, 'PERSONAL', '세면 파우치', 800, 'CHECKED', true),
      myItem(204, 'PERSONAL', '운동화', 500, 'CHECKED', true),
    ],
    baggage: { noFlight: false, cabinAllowanceG: 7000, checkedAllowanceG: 15000, bagWeightG: 0 },
    bag: { cabinTotalG: 600, checkedTotalG: 3500, cabinOverG: 0, checkedOverG: 0 },
    confirmedAt: null,
    confirmBlockers: [],
    confirmWarnings: [],
    betaCohort: 'REAL',
  } satisfies components['schemas']['MyItemsResponse']
}

/** Figma 다른 멤버의 짐(1122:9241)의 예시: 공용 짐은 홈에서 그 멤버가 가져가는 것, 공개한 짐 보온병, 비공개 합계 5kg. */
export function mockMemberItems(tripId: string, memberId: number) {
  const home = mockTripHome(tripId)
  const member = home.members.find((m) => m.memberId === memberId)!
  return {
    sharedItems: home.sharedItems.filter((item) => item.assigneeMemberId === memberId),
    visibleItems: [{ name: '보온병', quantity: 1, weightG: 500 }],
    privateWeightG: 5000,
    uncheckedRequiredItemNames: member.hasUncheckedRequired ? ['여권'] : [],
    progress: member.progress,
    confirmed: member.confirmed,
    baggage: { noFlight: false, cabinAllowanceG: 7000, checkedAllowanceG: 15000 },
  } satisfies components['schemas']['MemberItemsResponse']
}

function expense(
  id: number,
  title: string,
  amountWon: number,
  payerMemberId: number,
  itemId: number | null = null,
) {
  return {
    id,
    title,
    amountWon,
    payerMemberId,
    shareCount: 4,
    itemId,
    registeredByMemberId: payerMemberId,
  } satisfies components['schemas']['ExpenseSummary']
}

/** 경비 · 정산 접힘(Figma 1122:9361). 네 명이 1,284,000원을 똑같이 나눈다. */
export function mockExpenses() {
  return {
    items: [
      expense(4, '숙소 3박', 880000, 1),
      expense(3, '이자카야 저녁', 260000, 3),
      expense(2, '공항철도', 120000, 2),
      expense(1, '110V 어댑터', 24000, 1, 3),
    ],
    tripAmountWon: 1284000,
    members: [
      { memberId: 1, name: '시온', left: false, withdrawn: false },
      { memberId: 2, name: '하람', left: false, withdrawn: false },
      { memberId: 3, name: '민지', left: false, withdrawn: false },
      { memberId: 4, name: '준호', left: false, withdrawn: false },
    ],
    settlement: {
      members: [
        { memberId: 1, paidWon: 904000, owedWon: 321000, balanceWon: 583000 },
        { memberId: 2, paidWon: 120000, owedWon: 321000, balanceWon: -201000 },
        { memberId: 3, paidWon: 260000, owedWon: 321000, balanceWon: -61000 },
        { memberId: 4, paidWon: 0, owedWon: 321000, balanceWon: -321000 },
      ],
      transfers: [
        { fromMemberId: 4, toMemberId: 1, amountWon: 321000 },
        { fromMemberId: 2, toMemberId: 1, amountWon: 201000 },
        { fromMemberId: 3, toMemberId: 1, amountWon: 61000 },
      ],
    },
  } satisfies components['schemas']['ExpenseListResponse']
}

/**
 * 지출 상세(Figma 1122:9880). 경비 목록의 한 줄을 네 명이 나눈 지출로 편다.
 * 보는 멤버(시온)가 방장이라 모두 고칠 수 있다. 목록에 없는 번호면 undefined.
 */
export function mockExpense(id: number) {
  const found = mockExpenses().items.find((item) => item.id === id)
  if (!found) return undefined
  const home = mockTripHome('tokyoTrip_42')
  return {
    id: found.id,
    title: found.title,
    amountWon: found.amountWon,
    payerMemberId: found.payerMemberId,
    shareMemberIds: home.members.map((member) => member.memberId),
    itemId: found.itemId,
    itemName:
      found.itemId === null
        ? null
        : (home.sharedItems.find((item) => item.id === found.itemId)?.name ?? null),
    registeredByMemberId: found.registeredByMemberId,
    canEdit: true,
    version: 0,
  } satisfies components['schemas']['ExpenseResponse']
}

const expenseNotFound = () =>
  HttpResponse.json(
    {
      code: 'EXPENSE_NOT_FOUND',
      message: '지출을 찾을 수 없어요.',
    } satisfies components['schemas']['ErrorResponse'],
    { status: 404 },
  )

/** 초대 미리보기(Figma 1122:6316)의 예시. 날짜는 홈 예시와 같다. */
export const mockInvitePreview = {
  destination: '도쿄',
  startDate: '2026-12-13',
  endDate: '2026-12-16',
  full: false,
  joinedTripId: null,
} satisfies components['schemas']['InvitePreviewResponse']

/**
 * 저장 전 반입 판정. 보조배터리는 SP3 규칙(위탁 금지, 기내·몸 조건부), 기본 목록에 있을 법한 이름은 검사 불필요,
 * 그 밖의 이름은 규칙에 없는 짐(확인 필요, 예상 무게 없음)으로 돌려준다.
 */
/**
 * 짐의 품목(openapi ItemResponse.catalogItem). 고른 품목(2301 보조배터리만 있다)이 먼저고, 없거나 null이면 이름으로 찾는다.
 * 별칭으로 찾은 짐은 표준명이 이름과 다르다('보조배터리 10000mAh' → 보조배터리).
 */
function mockCatalogItem(name: string, catalogItemId?: number | null) {
  const battery = { catalogItemId: 2301, name: '보조배터리' }
  if (catalogItemId != null) return catalogItemId === 2301 ? battery : null
  return name.trim().startsWith('보조배터리') ? battery : null
}

/** 배터리 용량(Wh). 모르면 null. */
function mockWh({
  batteryWh,
  batteryMah,
  batteryVoltage,
}: components['schemas']['ItemConditions']) {
  if (batteryWh) return batteryWh
  return batteryMah && batteryVoltage ? (batteryMah * batteryVoltage) / 1000 : null
}

/** 어디에도 실을 수 없는 짐이면 409(S25). 폭죽과 160Wh를 넘는 보조배터리다. */
function mockProhibited(name: string, conditions?: components['schemas']['ItemConditions'] | null) {
  const over = name.includes('보조배터리') && (mockWh(conditions ?? {}) ?? 0) > 160
  if (!over && !name.includes('폭죽')) return null
  return HttpResponse.json(
    {
      code: 'CARRIAGE_PROHIBITED',
      message: '비행기에 실을 수 없는 짐이에요.',
      latest: mockCarriagePreview(name, 1, conditions ?? {}).carriage,
    } satisfies components['schemas']['CarriageProhibitedResponse'],
    { status: 409 },
  )
}

/** 저장 전 확인 한 줄(S25). 보조배터리만 용량을 묻는다. */
export function mockItemValidation(row: components['schemas']['ItemValidationRow']) {
  const { clientRowId, name, quantity, conditions = {}, excludeItemId, catalogItemId } = row
  const battery = catalogItemId === 2301 || name.includes('보조배터리')
  const total = quantity + (excludeItemId === 201 ? 0 : 1)
  const { carriage, defaultLocation } = mockCarriagePreview(
    battery ? '보조배터리' : name,
    total,
    conditions,
  )
  const wh = mockWh(conditions)
  return {
    clientRowId,
    savable: !battery || wh === null || wh <= 160,
    carriage,
    findings: [],
    allowedLocations: [],
    conditionFields: battery ? ['BATTERY_WH'] : [],
    requiredFields: battery && wh === null ? ['BATTERY_WH'] : [],
    ruleVersion: battery ? 1 : null,
    defaultLocation,
  } satisfies components['schemas']['ItemValidation']
}

/**
 * `total`은 지금 입력한 수량까지 더한 내 짐의 같은 품목 수. 보조배터리는 2개를 넘으면 수량 초과다.
 * `conditions`를 넘기면 서버처럼 용량으로 판정한다: 모르면 추가 정보 필요, 100Wh까지 조건부 허용, 160Wh까지 확인 필요,
 * 넘으면 금지. 넘기지 않으면 용량을 확인한 짐으로 본다.
 */
export function mockCarriagePreview(
  name: string,
  total = 1,
  conditions?: components['schemas']['ItemConditions'],
) {
  const source = {
    sourceUrl: 'https://www.korea.kr/news/policyNewsView.do?newsId=148962298',
    effectiveDate: '2026-12-23',
  }
  const over: components['schemas']['CarriageReason'][] =
    total > 2
      ? [
          {
            code: 'QUANTITY_EXCEEDED',
            note: '1인 2개',
            ...source,
            totalQuantity: total,
            maxQuantity: 2,
          },
        ]
      : []
  const note = '1인 2개, 160Wh 이하. 100Wh 초과는 항공사 승인 필요. 기내에서 충전·사용 금지'
  const because = (code: components['schemas']['CarriageReasonCode'], text = note) => ({
    code,
    note: text,
    ...source,
    totalQuantity: null,
    maxQuantity: null,
  })
  const wh = conditions ? mockWh(conditions) : 0
  const limited: components['schemas']['CarriageVerdict'] = {
    reasons: [
      ...(wh !== null && wh > 160 ? [because('CONDITION_NOT_MET')] : []),
      ...over,
      ...(wh === null ? [because('CONDITION_REQUIRED')] : []),
      ...(wh !== null && wh > 100 && wh <= 160 ? [because('OUT_OF_SCOPE')] : []),
    ],
    result:
      over.length || (wh !== null && wh > 160)
        ? 'FORBIDDEN'
        : wh === null || wh > 100
          ? 'NEEDS_REVIEW'
          : 'LIMITED',
    note,
    ...source,
  }
  if (name.includes('보조배터리')) {
    return {
      catalogMatched: true,
      estimatedWeightG: 200,
      restricted: true,
      defaultLocation: null,
      carriage: {
        CABIN: limited,
        ON_BODY: limited,
        CHECKED: {
          result: 'FORBIDDEN',
          note: '위탁 수하물에 넣을 수 없어요',
          ...source,
          reasons: [
            {
              code: 'INVALID_LOCATION',
              note: '위탁 수하물에 넣을 수 없어요',
              ...source,
              totalQuantity: null,
              maxQuantity: null,
            },
            ...over,
          ],
        },
      },
    } satisfies components['schemas']['CarriagePreviewResponse']
  }
  if (name.includes('폭죽')) {
    const note = '폭발물이라 실을 수 없어요'
    const verdict: components['schemas']['CarriageVerdict'] = {
      result: 'FORBIDDEN',
      note,
      ...source,
      reasons: [because('PROHIBITED', note)],
    }
    return {
      catalogMatched: true,
      estimatedWeightG: 200,
      restricted: true,
      defaultLocation: null,
      carriage: { CABIN: verdict, CHECKED: verdict, ON_BODY: verdict },
    } satisfies components['schemas']['CarriagePreviewResponse']
  }
  // 홈 예시에서 예상 무게인 공용 짐(멀티탭·구급상자)은 같은 예상 무게를 준다. 서버도 같은 품목이면 같은 값이다.
  const homeEstimated: Record<string, number> = { 멀티탭: 400, 구급상자: 600 }
  const onBody = ['지갑', '여권', '신분증'].includes(name)
  const known =
    onBody ||
    name in homeEstimated ||
    ['옷', '세면', '충전기', '운동화', '카메라'].some((word) => name.includes(word))
  const verdict: components['schemas']['CarriageVerdict'] = {
    result: known ? 'NOT_REQUIRED' : 'NEEDS_REVIEW',
    note: null,
    sourceUrl: null,
    effectiveDate: null,
    reasons: known
      ? []
      : [
          {
            code: 'UNMATCHED',
            note: null,
            sourceUrl: null,
            effectiveDate: null,
            totalQuantity: null,
            maxQuantity: null,
          },
        ],
  }
  return {
    catalogMatched: known,
    estimatedWeightG: known ? (homeEstimated[name] ?? 500) : null,
    restricted: false,
    defaultLocation: onBody ? 'ON_BODY' : 'CHECKED',
    carriage: { CABIN: verdict, CHECKED: verdict, ON_BODY: verdict },
  } satisfies components['schemas']['CarriagePreviewResponse']
}

export const demo: components['schemas']['TripHomeResponse'] = mockTripHome('autoTrip_271')
demo.members.forEach((m) => (m.confirmed = true))
export const handlers = [
  http.get('*/api/trips/:tripId/me/favorite-candidates', () =>
    HttpResponse.json({
      pending: false,
      manualAvailable: false,
      items: [],
    } satisfies components['schemas']['FavoriteCandidatesResponse']),
  ),
  http.post(
    '*/api/trips/:tripId/me/favorite-review',
    () => new HttpResponse(null, { status: 204 }),
  ),
  http.get('*/api/me', () => HttpResponse.json(mockMe)),
  http.delete('*/api/me', () => new HttpResponse(null, { status: 204 })),
  http.post('*/api/trips/:tripId/items/scan-confirm', async ({ request }) => {
    const { rows } = (await request.json()) as components['schemas']['ScanConfirmRequest']
    return HttpResponse.json({
      rows: rows.map(({ clientRowId, action, itemId }) => ({
        clientRowId,
        result: action === 'CHECK' ? 'CHECKED' : 'CREATED',
        itemId: itemId ?? 300,
        findings: [],
      })),
      confirmationCleared: false,
      confirmed: false,
    } satisfies components['schemas']['ScanConfirmResponse'])
  }),
  http.post('*/api/trips/:tripId/items/recognize', () =>
    HttpResponse.json({
      analysisId: '12345678-1234-4234-8234-123456789abc',
      unavailableReason: null,
      rows: [
        { name: '옷', quantity: 1, uncertain: false, candidates: [{ itemId: 202, version: 0 }] },
        { name: '양말', quantity: null, uncertain: true, candidates: [] },
      ],
    } satisfies components['schemas']['PhotoAnalysisResponse']),
  ),
  http.get('*/api/me/ai-preferences', () => HttpResponse.json(aiPreferences)),
  http.patch('*/api/me/ai-preferences', async ({ request }) => {
    const { channel, enabled } =
      (await request.json()) as components['schemas']['UpdateAiPreferencesRequest']
    aiPreferences = {
      ...aiPreferences,
      ...(channel === 'TEXT' ? { textEnabled: enabled } : { photoAcknowledged: enabled }),
    }
    return HttpResponse.json(aiPreferences)
  }),
  http.get('*/api/me/trips', () => HttpResponse.json(mockMyTrips)),
  http.post('*/api/auth/logout', () => new HttpResponse(null, { status: 204 })),
  // 이름 입력: 이미 참여한 사람은 홈 예시의 앞 세 명.
  http.get('*/api/invites/:token/members', () =>
    HttpResponse.json({
      memberNames: ['시온', '하람', '민지'],
      full: false,
      joinedTripId: null,
    } satisfies components['schemas']['InviteMembersResponse']),
  ),
  // 참여: 언제나 공개 ID tokyoTrip_42 방에 참여한 것처럼 돌려준다. 그 홈은 위 GET이 그린다.
  http.post('*/api/invites/:token/join', () => {
    initialItemsPending = true
    return HttpResponse.json(
      {
        tripId: 'tokyoTrip_42',
        memberId: 5,
        betaCohort: 'REAL',
      } satisfies components['schemas']['JoinTripResponse'],
      { status: 201 },
    )
  }),
  // 초대 미리보기: 토큰 'full'은 인원 마감, 'closed'는 열 수 없는 링크, 그 밖에는 기본 예시.
  http.get('*/api/invites/:token', ({ params }) => {
    if (params.token === 'closed') {
      return HttpResponse.json(
        {
          code: 'INVITE_NOT_FOUND',
          message: '열 수 없는 초대 링크예요. 방장에게 새 링크를 요청하세요.',
        } satisfies components['schemas']['ErrorResponse'],
        { status: 404 },
      )
    }
    return HttpResponse.json({ ...mockInvitePreview, full: params.token === 'full' })
  }),
  // 처음 짐 고르기(AI·T): 6월 오키나와의 추천을 돌려준다. 목적지가 '느림'이면 3초 뒤에, '실패'면 추천을
  // 못 만들고(다시 불러오기도 실패), '없는곳'이면 여행지를 알아보지 못하고, '추천없음'이면
  // 알아봤지만 맞는 추천 짐이 없다. 화면 상태를 개발 서버에서 보려고 둔다.
  http.post('*/api/packing-suggestions', async ({ request }) => {
    const { destination } =
      (await request.json()) as components['schemas']['PackingSuggestionRequest']
    await delay(destination === '느림' ? 3000 : undefined)
    const defaults = mockPackingSuggestion.items.filter((i) => !i.recommended)
    if (destination === '실패')
      return HttpResponse.json({ status: 'FAILED' as const, items: defaults })
    if (destination === '없는곳')
      return HttpResponse.json({ status: 'NONE' as const, items: defaults })
    if (destination === '추천없음')
      return HttpResponse.json({ status: 'READY' as const, items: defaults })
    return HttpResponse.json(mockPackingSuggestion)
  }),
  // 여행방 만들기: 언제나 공개 ID tokyoTrip_42 방을 만든 것처럼 돌려준다. 그 홈은 아래 GET이 그린다.
  http.post('*/api/trips', () => {
    initialItemsPending = true
    return HttpResponse.json(
      { tripId: 'tokyoTrip_42' } satisfies components['schemas']['CreateTripResponse'],
      {
        status: 201,
      },
    )
  }),
  http.get('*/api/trips/:tripId/me/initial-items', () =>
    HttpResponse.json(
      initialItemsPending
        ? mockInitialItems
        : ({ pending: false, items: [] } satisfies components['schemas']['InitialItemsResponse']),
    ),
  ),
  http.post('*/api/trips/:tripId/me/item-recommendations', () =>
    HttpResponse.json({ items: [] } satisfies components['schemas']['ItemRecommendationsResponse']),
  ),
  http.post('*/api/trips/:tripId/me/initial-items', () => {
    initialItemsPending = false
    return new HttpResponse(null, { status: 204 })
  }),
  http.post('*/api/trips/:tripId/distribution/preview', () => {
    const name = demo.me.memberId === 1 ? '멀티탭을' : '구급상자를'
    const bag = { cabinTotalG: 5000, checkedTotalG: 9000, cabinOverG: 0, checkedOverG: 0 }
    return HttpResponse.json({
      status: 'OPTIMAL',
      previewId: crypto.randomUUID(),
      expiresAt: new Date(Date.now() + 900000).toISOString(),
      assignments: [
        { itemId: 1, memberId: 1, location: 'CABIN' },
        { itemId: 2, memberId: 2, location: 'CHECKED' },
      ],
      totals: [1, 2, 3, 4].map((memberId) => {
        const cabin = memberId === 1 ? 400 : 0
        const checked = memberId === 2 ? 600 : 0
        return {
          memberId,
          beforeG: 14000,
          afterG: 14000 + cabin + checked,
          bagBefore: bag,
          bagAfter: { ...bag, cabinTotalG: 5000 + cabin, checkedTotalG: 9000 + checked },
        }
      }),
      overG: { before: 0, after: 0 },
      blockers: [],
      excluded: [],
      myWarnings: [name + ' 확인해 주세요.'],
    } satisfies components['schemas']['DistributionPreview'])
  }),
  http.post('*/api/trips/:tripId/distribution/apply', async ({ request, params }) => {
    const { previewId } =
      (await request.json()) as components['schemas']['ApplyDistributionRequest']
    const error = { code: 'INVALID_INPUT', message: '요청을 확인해 주세요.' }
    if (!previewId || !request.headers.get('Idempotency-Key'))
      return HttpResponse.json(error, { status: 400 })
    if (params.tripId === demo.trip.id) {
      demo.sharedItems[0]!.assigneeMemberId = 1
      Object.assign(demo.sharedItems[1]!, { assigneeMemberId: 2, location: 'CHECKED' })
    }
    return HttpResponse.json({
      previewId,
      appliedItemIds: [1, 2],
    } satisfies components['schemas']['ApplyDistributionResponse'])
  }),
  http.get('*/api/trips/autoTrip_271', () => HttpResponse.json(demo)),
  http.get('*/api/trips/:tripId', ({ params }) =>
    HttpResponse.json(mockTripHome(String(params.tripId))),
  ),
  http.put('*/api/trips/:tripId', () => new HttpResponse(null, { status: 204 })),
  // 초대 링크: 개발 서버의 미리보기 주소로 돌려준다.
  http.get('*/api/trips/:tripId/invite', () =>
    HttpResponse.json({
      inviteUrl: `${location.origin}/invites/abc123`,
    } satisfies components['schemas']['InviteResponse']),
  ),
  http.post('*/api/trips/:tripId/visits', () => new HttpResponse(null, { status: 204 })),
  http.get('*/api/trips/autoTrip_271/me/items', () => {
    const me = mockMyItems()
    if (demo.sharedItems[0]!.assigneeMemberId)
      me.items.push(myItem(1, 'SHARED', '멀티탭', 400, 'CABIN', false, false))
    return HttpResponse.json({ ...me, confirmedAt: '2026-12-23T00:00:00Z' })
  }),
  http.get('*/api/trips/:tripId/me/items', () => HttpResponse.json(mockMyItems())),
  http.get('*/api/trips/:tripId/expenses', () => HttpResponse.json(mockExpenses())),
  // 지출 등록: 보낸 값으로 만든 지출을 돌려준다. 목록은 그대로다.
  http.post<{ tripId: string }, components['schemas']['CreateExpenseRequest']>(
    '*/api/trips/:tripId/expenses',
    async ({ request }) => {
      const { title, amountWon, payerMemberId, shareMemberIds, itemId } = await request.json()
      return HttpResponse.json(
        {
          id: 100,
          title,
          amountWon,
          payerMemberId,
          shareMemberIds,
          itemId: itemId ?? null,
          itemName: null,
          registeredByMemberId: mockTripHome('tokyoTrip_42').me.memberId,
          canEdit: true,
          version: 0,
        } satisfies components['schemas']['ExpenseResponse'],
        { status: 201 },
      )
    },
  ),
  http.post<{ tripId: string }, components['schemas']['ItemAnalysesRequest']>(
    '*/api/trips/:tripId/item-analyses',
    async ({ request }) => {
      const { rows } = await request.json()
      await delay()
      return HttpResponse.json({
        rows: rows.map(({ clientRowId, name, quantity, excludeItemId }) => ({
          ...mockItemAnalysis(name, aiPreferences.textEnabled === true),
          ...(name.trim() === '배터리' && {
            cautionItem: { catalogItemId: 2301, name: '보조배터리', unitWeightG: 200 },
            availability: mockCarriagePreview(
              '보조배터리',
              quantity + (excludeItemId === 201 ? 0 : 1),
              {},
            ).carriage,
          }),
          clientRowId,
        })),
      } satisfies components['schemas']['ItemAnalysesResponse'])
    },
  ),
  // 내 짐 예시에 보조배터리(201)가 하나 있다. 그 짐을 고칠 때는 뺀다.
  http.get('*/api/trips/:tripId/me/carriage-preview', ({ request }) => {
    const query = new URL(request.url).searchParams
    const mine = query.get('excludeItemId') === '201' ? 0 : 1
    return HttpResponse.json(
      mockCarriagePreview(query.get('name') ?? '', mine + Number(query.get('quantity') ?? 1), {}),
    )
  }),
  http.post('*/api/trips/:tripId/item-validations', async ({ request }) => {
    const { rows } = (await request.json()) as components['schemas']['ItemValidationsRequest']
    return HttpResponse.json({
      rows: rows.map(mockItemValidation),
    } satisfies components['schemas']['ItemValidationsResponse'])
  }),
  // 지출 상세·수정·삭제: 목록의 지출만 있다. 고치면 보낸 값을 더하고 version을 올린다. 목록은 그대로다.
  http.get('*/api/trips/:tripId/expenses/:expenseId', ({ params }) => {
    const found = mockExpense(Number(params.expenseId))
    return found ? HttpResponse.json(found) : expenseNotFound()
  }),
  http.patch<{ tripId: string; expenseId: string }, components['schemas']['UpdateExpenseRequest']>(
    '*/api/trips/:tripId/expenses/:expenseId',
    async ({ params, request }) => {
      const found = mockExpense(Number(params.expenseId))
      if (!found) return expenseNotFound()
      const { version, ...fields } = await request.json()
      return HttpResponse.json({
        ...found,
        ...fields,
        version: version + 1,
      } satisfies components['schemas']['ExpenseResponse'])
    },
  ),
  http.delete('*/api/trips/:tripId/expenses/:expenseId', ({ params }) =>
    mockExpense(Number(params.expenseId))
      ? new HttpResponse(null, { status: 204 })
      : expenseNotFound(),
  ),
  // 방장 넘기기·방 나가기: 받은 것처럼 돌려준다. 홈 예시는 그대로다.
  http.put<{ tripId: string }, components['schemas']['TransferHostRequest']>(
    '*/api/trips/:tripId/host',
    () => new HttpResponse(null, { status: 204 }),
  ),
  http.post<{ tripId: string }, components['schemas']['LeaveTripRequest']>(
    '*/api/trips/:tripId/me/leave',
    () => new HttpResponse(null, { status: 204 }),
  ),
  // 이름 고치기: 보낸 이름으로 고친 것처럼 돌려준다. 홈 예시는 그대로다.
  http.patch<{ tripId: string; memberId: string }, components['schemas']['RenameMemberRequest']>(
    '*/api/trips/:tripId/members/:memberId',
    async ({ params, request }) =>
      HttpResponse.json({
        memberId: Number(params.memberId),
        name: (await request.json()).name,
      } satisfies components['schemas']['MemberNameResponse']),
  ),
  http.delete(
    '*/api/trips/:tripId/members/:memberId',
    () => new HttpResponse(null, { status: 204 }),
  ),
  // 다른 멤버의 짐: 홈의 멤버가 아니면(나간 멤버 등) 404 NOT_FOUND(log 12/11 '다른 멤버의 짐 · 없는 멤버').
  http.get('*/api/trips/:tripId/members/:memberId/items', ({ params }) => {
    const tripId = String(params.tripId)
    const memberId = Number(params.memberId)
    if (!mockTripHome(tripId).members.some((m) => m.memberId === memberId)) {
      return HttpResponse.json(
        {
          code: 'NOT_FOUND',
          message: '요청 주소를 다시 확인해 주세요.',
        } satisfies components['schemas']['ErrorResponse'],
        { status: 404 },
      )
    }
    return HttpResponse.json(mockMemberItems(tripId, memberId))
  }),
  // 목록 확정·확정 취소. 가짜 응답은 저장하지 않아 다시 부른 내 짐은 그대로 '확정 전'이다.
  http.post('*/api/trips/:tripId/me/confirmation', () =>
    HttpResponse.json({
      confirmedAt: '2026-12-13T09:00:00Z',
    } satisfies components['schemas']['ConfirmationResponse']),
  ),
  http.delete('*/api/trips/:tripId/me/confirmation', () => new HttpResponse(null, { status: 204 })),
  // 짐 만들기: 보낸 칸으로 새 짐을 돌려준다. 품목은 고른 품목, 없으면 이름으로 찾은 품목이다. 가짜 응답은 저장하지 않아 목록은 그대로다.
  http.post<{ tripId: string }, components['schemas']['CreateItemRequest']>(
    '*/api/trips/:tripId/items',
    async ({ request }) => {
      const body = await request.json()
      const base = mockMyItems().items.find(({ item }) => item.category === body.category)!.item
      const blocked = mockProhibited(body.name, body.conditions)
      if (blocked) return blocked
      return HttpResponse.json(
        {
          ...base,
          id: 900,
          name: body.name,
          quantity: body.quantity ?? 1,
          // 무게를 비우면 서버처럼 예상 무게를 채운다.
          weightG: body.weightG ?? base.weightG,
          weightEstimated: body.weightG === undefined,
          location: body.location ?? 'CHECKED',
          // 담당자를 고르지 않은 공용 짐은 미정이다.
          assigneeMemberId: body.assigneeMemberId ?? null,
          // 개인 짐은 보낸 공개 여부, 보내지 않으면 비공개다.
          visible: body.category === 'PERSONAL' ? (body.visible ?? false) : null,
          checked: false,
          version: 0,
          catalogItem: mockCatalogItem(body.name, body.catalogItemId),
          conditions: body.conditions ?? null,
          findings: [],
        } satisfies components['schemas']['SavedItemResponse'],
        { status: 201 },
      )
    },
  ),
  // 짐 고치기: 필수 짐의 개인별 값만 바꾸면 version을 유지한다. 가짜 응답은 저장하지 않아 목록은 그대로다.
  // 공용 짐의 담당자가 바뀌면 체크를 풀고 위치를 새 담당자의 기본값(지금은 위탁)으로 둔다.
  http.patch<{ tripId: string; itemId: string }, components['schemas']['UpdateItemRequest']>(
    '*/api/trips/:tripId/items/:itemId',
    async ({ params, request }) => {
      const found = findMockItem(params.tripId, params.itemId)
      if (!found) return itemNotFound()
      const { version, catalogItemId, ...changes } = await request.json()
      if (changes.category !== undefined && changes.category !== found.category) {
        return HttpResponse.json(
          {
            code: 'INVALID_INPUT',
            message:
              changes.category === null
                ? '입력한 내용을 다시 확인해 주세요.'
                : changes.category === 'SHARED' || found.category === 'SHARED'
                  ? '공용 짐은 분류를 바꿀 수 없어요.'
                  : '짐을 추가한 뒤에는 분류를 바꿀 수 없어요.',
          } satisfies components['schemas']['ErrorResponse'],
          { status: 400 },
        )
      }
      const ownValuesOnly =
        found.category === 'REQUIRED' &&
        (changes.name === undefined || changes.name.trim() === found.name)
      const reassigned =
        changes.assigneeMemberId !== undefined &&
        changes.assigneeMemberId !== found.assigneeMemberId
      const blocked = mockProhibited(
        changes.name ?? found.name,
        changes.conditions ?? found.conditions,
      )
      if (blocked) return blocked
      // 고른 품목을 보내면 그 품목, 이름을 바꾸거나 null이면 이름으로 찾은 품목, 둘 다 없으면 지금 품목이다.
      const catalogItem =
        catalogItemId !== undefined || changes.name !== undefined
          ? mockCatalogItem(changes.name ?? found.name, catalogItemId)
          : found.catalogItem
      // 품목을 비우면 옛 품목의 예상 무게와 조건도 비운다(#712).
      const cleared = catalogItemId === null && !catalogItem && !!found.catalogItem
      return HttpResponse.json({
        ...found,
        ...(cleared && found.weightEstimated && { weightG: null, weightEstimated: false }),
        ...changes,
        ...(reassigned && { checked: false, location: 'CHECKED' }),
        catalogItem,
        conditions: changes.conditions ?? (cleared ? null : found.conditions),
        findings: [],
        version: ownValuesOnly ? version : version + 1,
      } satisfies components['schemas']['SavedItemResponse'])
    },
  ),
  // 담당자 정하기: 담당자를 바꾸고 체크를 풀고 위치를 새 담당자의 기본값(지금은 위탁)으로 두고
  // version을 올린다. 가짜 응답은 저장하지 않아 홈은 그대로다.
  http.post<{ tripId: string; itemId: string }, components['schemas']['AssignItemRequest']>(
    '*/api/trips/:tripId/items/:itemId/assignee',
    async ({ params, request }) => {
      const found = findMockItem(params.tripId, params.itemId)
      if (!found) return itemNotFound()
      const { assigneeMemberId, version } = await request.json()
      const changed = assigneeMemberId !== found.assigneeMemberId
      return HttpResponse.json({
        ...found,
        assigneeMemberId,
        ...(changed && { checked: false, location: 'CHECKED' }),
        version: version + 1,
      } satisfies Item)
    },
  ),
  // 체크: 보낸 값으로 바꿔 돌려준다. 미정인 공용 짐을 체크하면 나(1)가 가져가고, 공용 짐은 version을 올린다.
  // 가짜 응답은 저장하지 않아 목록은 그대로다.
  http.post<{ tripId: string; itemId: string }, components['schemas']['CheckItemRequest']>(
    '*/api/trips/:tripId/items/:itemId/check',
    async ({ params, request }) => {
      const found = findMockItem(params.tripId, params.itemId)
      if (!found) return itemNotFound()
      const { checked, version } = await request.json()
      const shared = found.category === 'SHARED'
      if (shared && version === undefined)
        return HttpResponse.json(
          {
            code: 'INVALID_INPUT',
            message: '입력값을 확인해 주세요.',
          } satisfies components['schemas']['ErrorResponse'],
          { status: 400 },
        )
      return HttpResponse.json({
        ...found,
        checked,
        ...(shared && checked && found.assigneeMemberId === null && { assigneeMemberId: 1 }),
        ...(shared && { version: (version ?? found.version) + 1 }),
      } satisfies Item)
    },
  ),
  // 허용량 저장: 보낸 값을 돌려준다. 항공편 없음이면 허용량은 null, 가방 무게는 없으면 0.
  http.put<{ tripId: string }, components['schemas']['UpdateBaggageRequest']>(
    '*/api/trips/:tripId/me/baggage',
    async ({ request }) => {
      const body = await request.json()
      return HttpResponse.json({
        noFlight: body.noFlight,
        cabinAllowanceG: body.noFlight ? null : (body.cabinAllowanceG ?? null),
        checkedAllowanceG: body.noFlight ? null : (body.checkedAllowanceG ?? null),
        bagWeightG: body.noFlight ? 0 : (body.bagWeightG ?? 0),
      } satisfies components['schemas']['BaggageResponse'])
    },
  ),
  http.post('*/api/feedback', () =>
    HttpResponse.json({ id: 1 } satisfies components['schemas']['FeedbackResponse'], {
      status: 201,
    }),
  ),
  http.delete('*/api/trips/:tripId/items/:itemId', ({ params }) =>
    findMockItem(String(params.tripId), String(params.itemId))
      ? new HttpResponse(null, { status: 204 })
      : itemNotFound(),
  ),
]

/** 내 짐과 홈의 공용 짐(남이 가져가거나 미정인 짐도)에서 찾는다. */
function findMockItem(tripId: string, itemId: string): Item | undefined {
  const id = Number(itemId)
  return (
    mockMyItems().items.find(({ item }) => item.id === id)?.item ??
    mockTripHome(tripId).sharedItems.find((item) => item.id === id)
  )
}

function itemNotFound() {
  return HttpResponse.json(
    {
      code: 'ITEM_NOT_FOUND',
      message: '짐을 찾을 수 없어요.',
    } satisfies components['schemas']['ErrorResponse'],
    { status: 404 },
  )
}
