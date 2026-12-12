import type { components } from '@/api/schema'

/**
 * Figma 경비 · 정산 펼침(1114:15433)의 정산. 여행 금액 1,284,000원을 4명이 321,000원씩 나눴다.
 * 멤버 번호는 `mockTripHome`과 같다: 시온 1, 하람 2, 민지 3, 준호 4.
 */
export const mockSettlement = {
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
} satisfies components['schemas']['Settlement']
