import type { components } from '@/api/schema'

export type FeedbackCategory = components['schemas']['FeedbackCategory']

/** 화면에 보이는 순서(Figma 의견 보내기 1414:31421). */
export const FEEDBACK_CATEGORIES: { value: FeedbackCategory; label: string }[] = [
  { value: 'BUG', label: '오류' },
  { value: 'INCONVENIENCE', label: '불편' },
  { value: 'SUGGESTION', label: '제안' },
  { value: 'PRAISE', label: '좋았던 점' },
]
export const FEEDBACK_MAX_LENGTH = 1000

/** 보낸 앱 버전. 배포 이미지는 커밋 SHA(frontend/Dockerfile의 APP_VERSION), 그 밖에는 dev. */
export const APP_VERSION: string = import.meta.env.VITE_APP_VERSION || 'dev'

/** 보내기 전까지 이 탭에 두는 의견. `sent`는 마지막으로 보내 본 내용과 그때의 멱등키다. */
export interface FeedbackDraft {
  category: FeedbackCategory | null
  text: string
  screen: string
  sent: { key: string; category: FeedbackCategory; text: string } | null
}

const DRAFT_KEY = 'naneozim:feedback-draft'

export function readFeedbackDraft(): FeedbackDraft | null {
  try {
    const draft: Partial<FeedbackDraft> | null = JSON.parse(
      window.sessionStorage.getItem(DRAFT_KEY) ?? 'null',
    )
    if (typeof draft?.text !== 'string' || typeof draft.screen !== 'string') return null
    const category = FEEDBACK_CATEGORIES.find((c) => c.value === draft.category)?.value ?? null
    const sent = typeof draft.sent?.key === 'string' ? draft.sent : null
    return { category, text: draft.text, screen: draft.screen, sent }
  } catch {
    return null
  }
}

export function storeFeedbackDraft(draft: FeedbackDraft | null) {
  try {
    if (draft) window.sessionStorage.setItem(DRAFT_KEY, JSON.stringify(draft))
    else window.sessionStorage.removeItem(DRAFT_KEY)
  } catch {
    // 브라우저가 탭 저장소를 막아도 의견은 보낼 수 있다.
  }
}
