import { defineAsyncComponent, type Component } from 'vue'

/**
 * 이전 처리방침(#502). 처리방침을 바꿀 때 시행일이 달라지면, 바꾸기 전 문안을 이 폴더에 그대로 옮기고 맨 앞에 더한다.
 * `applied`는 적용한 기간이고, 하루를 다 채우지 않았으면 `period`에 따로 적는다.
 */
export const oldPrivacyVersions: {
  version: string
  applied: string
  period?: string
  body: Component
}[] = [
  {
    version: '2026-12-24-2',
    applied: '2026년 12월 24일 다시 고친 뒤',
    period: '2026년 12월 24일에 문안을 다시 고친 때부터 새 처리방침을 시행하기 전까지예요.',
    body: defineAsyncComponent(() => import('./PrivacyVersion20261224Again.vue')),
  },
  {
    version: '2026-12-24',
    applied: '2026년 12월 24일 고치기 전',
    period: '2026년 12월 24일에 문안을 고치기 전까지예요.',
    body: defineAsyncComponent(() => import('./PrivacyVersion20261224.vue')),
  },
  {
    version: '2026-12-23',
    applied: '2026년 12월 23일',
    body: defineAsyncComponent(() => import('./PrivacyVersion20261223.vue')),
  },
  {
    version: '2026-12-22',
    applied: '2026년 12월 22일',
    body: defineAsyncComponent(() => import('./PrivacyVersion20261222.vue')),
  },
]
