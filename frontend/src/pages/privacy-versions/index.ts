import { defineAsyncComponent } from 'vue'

/**
 * 이전 처리방침(#502). 처리방침을 바꿀 때 시행일이 달라지면, 바꾸기 전 문안을 이 폴더에 그대로 옮기고 맨 앞에 더한다.
 * `applied`는 적용한 기간이다.
 */
export const oldPrivacyVersions = [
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
