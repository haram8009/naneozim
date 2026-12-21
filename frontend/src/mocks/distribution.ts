/**
 * 분담판 자동 분배(#271 D02)의 시나리오와 기준 답안. 계산 규칙은 docs/plan/ai-integrated-wbs.md 2장,
 * 예시는 docs/product/ai-distribution-proposal.md다. 설명: docs/plan/ai-distribution-scenarios.md.
 *
 * 분배 API 계약(D01)이 명세에 들어오기 전이라 입력과 답을 API 모양과 떼어 둔다. D01이 정해지면 이 데이터로
 * handlers.ts의 미리보기 응답을 만들고, 이 파일의 타입은 계산 입력을 적는 데만 쓴다.
 * 멤버 번호는 mockTripHome과 같다: 시온 1, 하람 2. 무게는 g 정수다.
 */

export type Location = 'CABIN' | 'CHECKED'

export type ScenarioMember = {
  id: number
  name: string
  /** 짐 목록을 확정했는지 */
  confirmed: boolean
  /** 항공편이 없으면 null. 지금 무게는 가방·개인·필수·이미 맡은 공용 짐을 한 번씩 더한 값 */
  flight: {
    cabinAllowanceG: number
    checkedAllowanceG: number
    cabinG: number
    checkedG: number
  } | null
  /** 모두 항공편이 없을 때 고르게 나누는 기준. 가방과 몸에 지닌 짐까지 더한 값 */
  totalG: number
}

export type ScenarioItem = {
  id: number
  name: string
  /** 개당 무게. 비어 있으면 계산하지 않는다 */
  weightG: number | null
  quantity: number
  /** 이미 정한 담당자는 고정한다 */
  assigneeId: number | null
  /** 반입 규칙상 놓을 수 있는 위치 */
  locations: Location[]
  /** 한 멤버가 가질 수 있는 같은 품목 수(반입 규칙). 기존 개인 짐과 합쳐 센다 */
  maxPerMember?: number
  /** 멤버마다 이미 가진 같은 품목 수(서버 내부에서만 합산) */
  ownedCount?: Record<number, number>
  /** 반입 규칙이 미확인이라 자동 적용에서 뺀다 */
  ruleUnconfirmed?: true
}

export type Answer = {
  /** 계산을 시작할 수 없는 이유(D04 진입 조건) */
  blockers: (
    | { code: 'NOT_ALL_CONFIRMED'; memberIds: number[] }
    | { code: 'NOTHING_TO_ASSIGN' }
    | { code: 'WEIGHT_MISSING'; itemIds: number[] }
  )[]
  /** 위치는 항공편이 없으면 null(기본 위치) */
  assignments: { itemId: number; memberId: number; location: Location | null }[]
  /** 자동 적용에서 뺀 짐. 본인에게만 이유를 보인다 */
  excluded: { itemId: number; reason: 'RULE_UNCONFIRMED' | 'NO_CANDIDATE' }[]
  /** 항공편 있는 멤버의 위치별 초과 합. before는 이미 있는 초과 */
  overG?: { before: number; after: number }
}

export type Scenario = {
  id: string
  title: string
  members: ScenarioMember[]
  items: ScenarioItem[]
  expected: Answer
  /** C01만: 분배 제안 1장의 네 조합 표 */
  combos?: { tripodTo: number; towelTo: number; overG: number }[]
}

const KG15 = 15000
const KG7 = 7000

function member(
  id: 1 | 2,
  flight: ScenarioMember['flight'],
  rest: Partial<Pick<ScenarioMember, 'confirmed' | 'totalG'>> = {},
): ScenarioMember {
  return {
    id,
    name: id === 1 ? '시온' : '하람',
    confirmed: rest.confirmed ?? true,
    flight,
    totalG: rest.totalG ?? (flight ? flight.cabinG + flight.checkedG : 0),
  }
}

const flight = (cabinG: number, checkedG: number, checkedAllowanceG = KG15) => ({
  cabinAllowanceG: KG7,
  checkedAllowanceG,
  cabinG,
  checkedG,
})

/** 분배 제안 1장: 위탁 한도 15kg, 시온 13.2kg·하람 14kg, 삼각대·수건은 위탁만 후보 */
const sion = () => member(1, flight(5000, 13200))
const haram = () => member(2, flight(5000, 14000))
const tripod = (assigneeId: number | null = null): ScenarioItem => ({
  id: 101,
  name: '삼각대',
  weightG: 1500,
  quantity: 1,
  assigneeId,
  locations: ['CHECKED'],
})
const towel = (weightG: number | null = 800): ScenarioItem => ({
  id: 102,
  name: '공용 수건',
  weightG,
  quantity: 1,
  assigneeId: null,
  locations: ['CHECKED'],
})

export const distributionScenarios: Scenario[] = [
  {
    id: 'C01',
    title: '시온·하람 네 조합 중 초과 없는 안',
    members: [sion(), haram()],
    items: [tripod(), towel()],
    // 삼각대 → 시온 14.7kg, 수건 → 하람 14.8kg. 다른 세 조합은 0.5·0.5·1.3kg 초과
    expected: {
      blockers: [],
      assignments: [
        { itemId: 101, memberId: 1, location: 'CHECKED' },
        { itemId: 102, memberId: 2, location: 'CHECKED' },
      ],
      excluded: [],
      overG: { before: 0, after: 0 },
    },
    combos: [
      { tripodTo: 1, towelTo: 2, overG: 0 },
      { tripodTo: 2, towelTo: 1, overG: 500 },
      { tripodTo: 1, towelTo: 1, overG: 500 },
      { tripodTo: 2, towelTo: 2, overG: 1300 },
    ],
  },
  {
    id: 'C02',
    title: '하람이 이미 맡은 삼각대는 고정, 이미 있는 초과는 그대로',
    // 삼각대는 하람 담당이라 하람 위탁에 이미 들어 있다(14 + 1.5 = 15.5kg)
    members: [sion(), member(2, flight(5000, 15500))],
    items: [tripod(2), towel()],
    // 수건 → 시온 14kg. 하람의 0.5kg 초과는 기존 초과이고 새 초과는 없다
    expected: {
      blockers: [],
      assignments: [{ itemId: 102, memberId: 1, location: 'CHECKED' }],
      excluded: [],
      overG: { before: 500, after: 500 },
    },
  },
  {
    id: 'C03',
    title: '하람이 짐 목록을 확정하지 않음',
    members: [sion(), member(2, flight(5000, 14000), { confirmed: false })],
    items: [tripod(), towel()],
    expected: {
      blockers: [{ code: 'NOT_ALL_CONFIRMED', memberIds: [2] }],
      assignments: [],
      excluded: [],
    },
  },
  {
    id: 'C04',
    title: '미정 공용 짐의 무게가 비어 있음',
    members: [sion(), haram()],
    items: [tripod(), towel(null)],
    expected: {
      blockers: [{ code: 'WEIGHT_MISSING', itemIds: [102] }],
      assignments: [],
      excluded: [],
    },
  },
  {
    id: 'C05',
    title: '미정 공용 짐이 없음',
    members: [sion(), member(2, flight(5000, 15500))],
    items: [tripod(2), { ...towel(), assigneeId: 1 }],
    expected: { blockers: [{ code: 'NOTHING_TO_ASSIGN' }], assignments: [], excluded: [] },
  },
  {
    id: 'C06',
    title: '기내와 위탁을 섞어야 초과가 없음',
    // 남은 자리: 시온 기내 1kg·위탁 0.5kg, 하람 기내 0.2kg·위탁 1.5kg
    members: [member(1, flight(6000, 14500)), member(2, flight(6800, 13500))],
    items: [
      {
        id: 103,
        name: '보드게임',
        weightG: 900,
        quantity: 1,
        assigneeId: null,
        locations: ['CABIN', 'CHECKED'],
      },
      {
        id: 104,
        name: '돗자리',
        weightG: 1200,
        quantity: 1,
        assigneeId: null,
        locations: ['CABIN', 'CHECKED'],
      },
    ],
    // 돗자리 1.2kg는 하람 위탁에만 들어가고, 그러면 보드게임 0.9kg는 시온 기내에만 들어간다
    expected: {
      blockers: [],
      assignments: [
        { itemId: 103, memberId: 1, location: 'CABIN' },
        { itemId: 104, memberId: 2, location: 'CHECKED' },
      ],
      excluded: [],
      overG: { before: 0, after: 0 },
    },
  },
  {
    id: 'C07',
    title: '반입 규칙이 미확인인 손소독제는 자동 적용에서 뺌',
    members: [sion(), haram()],
    items: [
      towel(),
      {
        id: 105,
        name: '손소독제',
        weightG: 60,
        quantity: 1,
        assigneeId: null,
        locations: ['CABIN', 'CHECKED'],
        ruleUnconfirmed: true,
      },
    ],
    // 수건은 둘 다 초과 없이 들어간다. 남은 자리 합의 최솟값이 큰 쪽(시온 3kg·하람 3kg)을 고른다
    expected: {
      blockers: [],
      assignments: [{ itemId: 102, memberId: 1, location: 'CHECKED' }],
      excluded: [{ itemId: 105, reason: 'RULE_UNCONFIRMED' }],
      overG: { before: 0, after: 0 },
    },
  },
  {
    id: 'C08',
    title: '시온이 보조배터리 2개를 이미 가져 공용 보조배터리는 하람에게',
    members: [sion(), haram()],
    items: [
      {
        id: 106,
        name: '보조배터리',
        weightG: 200,
        quantity: 1,
        assigneeId: null,
        locations: ['CABIN'],
        maxPerMember: 2,
        ownedCount: { 1: 2 },
      },
    ],
    // 한도가 없으면 남은 자리가 많은 시온에게 갔을 것이다. 위탁은 금지라 기내만 후보
    expected: {
      blockers: [],
      assignments: [{ itemId: 106, memberId: 2, location: 'CABIN' }],
      excluded: [],
      overG: { before: 0, after: 0 },
    },
  },
  {
    id: 'C09',
    title: '둘 다 보조배터리 2개를 가져 맡을 사람이 없음',
    members: [sion(), haram()],
    items: [
      {
        id: 106,
        name: '보조배터리',
        weightG: 200,
        quantity: 1,
        assigneeId: null,
        locations: ['CABIN'],
        maxPerMember: 2,
        ownedCount: { 1: 2, 2: 2 },
      },
    ],
    // 반입 가능한 후보가 없으면 그 짐을 표시하고 일괄 적용을 보류한다(분배 제안 3장 2)
    expected: {
      blockers: [],
      assignments: [],
      excluded: [{ itemId: 106, reason: 'NO_CANDIDATE' }],
    },
  },
  {
    id: 'C10',
    title: '둘 다 항공편이 없어 전체 무게를 고르게',
    members: [member(1, null, { totalG: 8000 }), member(2, null, { totalG: 9000 })],
    items: [tripod(), towel()],
    // 삼각대 → 시온 9.5kg, 수건 → 하람 9.8kg로 차이 0.3kg가 가장 작다
    expected: {
      blockers: [],
      assignments: [
        { itemId: 101, memberId: 1, location: null },
        { itemId: 102, memberId: 2, location: null },
      ],
      excluded: [],
      overG: { before: 0, after: 0 },
    },
  },
]
