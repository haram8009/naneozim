import { http, HttpResponse } from 'msw'
import type { components } from '../api/schema'

type Item = components['schemas']['ItemResponse']

export const mockMe = { lastTripId: null } satisfies components['schemas']['MeResponse']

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
  }
}

/** 홈의 멤버 카드 하나. 시온(1)이 방장이다. */
function homeMember(
  memberId: number,
  name: string,
  [checkedCount, totalCount]: [number, number],
  bagRemainingPercent: number,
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
export function mockTripHome(tripId: number) {
  return {
    trip: {
      id: tripId,
      destination: '도쿄',
      route: 'INTERNATIONAL',
      startDate: '2026-12-13',
      endDate: '2026-12-16',
      dDay: 3,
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

export const handlers = [
  http.get('*/api/me', () => HttpResponse.json(mockMe)),
  http.get('*/api/trips/:tripId', ({ params }) =>
    HttpResponse.json(mockTripHome(Number(params.tripId))),
  ),
]
