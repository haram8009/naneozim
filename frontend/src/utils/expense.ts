import { ApiError } from '@/api/client'
import type { components } from '@/api/schema'
import { withObjectParticle } from './josa'
import { formatWon } from './settlement'

type Expense = components['schemas']['ExpenseResponse']
type ExpenseConflictLatest = NonNullable<components['schemas']['ExpenseConflictResponse']['latest']>

/** 지출 금액 범위(S11). 1원부터 1억 원까지의 정수. */
export const MIN_AMOUNT_WON = 1
export const MAX_AMOUNT_WON = 100_000_000
/** 지출 항목은 앞뒤 공백을 지운 1~20자(log 12/04). */
export const MAX_TITLE_LENGTH = 20

/** 지출 등록·수정에 싣는 금액·항목·결제자·나눌 사람. 구매 지출 필드는 뺀다. */
export type ExpenseFields = Omit<
  components['schemas']['CreateExpenseRequest'],
  'itemId' | 'itemVersion'
>

/** 지출 추가·상세 폼의 값. 금액은 아직 넣지 않았으면 null. */
export type ExpenseDraft = Omit<ExpenseFields, 'amountWon'> & { amountWon: number | null }

/**
 * 나눌 사람 제목 옆 요약(log 12/07 '경비 문구 통일').
 * 'N명, 1명당 N원'에 나누어떨어지지 않으면 '(남는 N원은 결제자)'. 남는 원은 결제자가 부담한다(S13).
 * 금액이 없거나 범위 밖이면 모두 고른 때 'N명 전원', 일부만 고르면 'N명'(Figma 금액 오류 1122:9632).
 */
export function shareSummary(
  amountWon: number | null,
  shareCount: number,
  payerName: string,
  memberCount = shareCount,
): string {
  if (amountWon === null || amountError(amountWon) !== null || shareCount === 0) {
    return shareCount === memberCount ? `${shareCount}명 전원` : `${shareCount}명`
  }
  const each = Math.floor(amountWon / shareCount)
  const left = amountWon - each * shareCount
  const summary = `${shareCount}명, 1명당 ${formatWon(each)}원`
  return left > 0 ? `${summary} (남는 ${formatWon(left)}원은 ${payerName})` : summary
}

/**
 * 금액 칸의 글자를 원 정수로 바꾼다. 쉼표와 공백은 뺀다. 비어 있으면 null.
 * 음수 기호·소수점처럼 다른 글자가 있으면 다른 금액으로 바꾸지 않고 undefined로 거부한다(NT40).
 */
export function amountFromInput(text: string): number | null | undefined {
  const digits = text.replace(/[\s,]/g, '')
  if (!digits) return null
  return /^\d+$/.test(digits) ? Number(digits) : undefined
}

/** 금액 칸 아래 오류(Figma 지출 추가 · 금액 오류 1122:9632). 아직 넣지 않았으면 없다. */
export function amountError(amountWon: number | null): string | null {
  if (amountWon === null) return null
  return amountWon < MIN_AMOUNT_WON || amountWon > MAX_AMOUNT_WON
    ? '1원부터 1억 원까지 입력해 주세요'
    : null
}

/** 보낼 수 있는 폼인지. 금액 범위, 항목 1~20자, 나눌 사람 1명 이상(S11). */
export function isDraftValid(draft: ExpenseDraft): boolean {
  // 서버처럼 문자(코드 포인트)로 센다(ExpenseRules.title).
  const title = [...draft.title.trim()]
  return (
    draft.amountWon !== null &&
    amountError(draft.amountWon) === null &&
    title.length >= 1 &&
    title.length <= MAX_TITLE_LENGTH &&
    draft.shareMemberIds.length > 0
  )
}

/** 보낼 값. 보낼 수 없는 폼이면 null이고, 항목은 앞뒤 공백을 지운다(명세 title 1~20자). */
export function expenseFields(draft: ExpenseDraft): ExpenseFields | null {
  if (draft.amountWon === null || !isDraftValid(draft)) return null
  return { ...draft, amountWon: draft.amountWon, title: draft.title.trim() }
}

/**
 * 지출 등록의 멱등키(UUID v4). `crypto.randomUUID`는 https와 localhost에서만 있어,
 * http로 연 주소(같은 망의 휴대폰 등)에서는 `getRandomValues`로 만든다.
 */
export function newIdempotencyKey(): string {
  if (typeof crypto.randomUUID === 'function') return crypto.randomUUID()
  const bytes = crypto.getRandomValues(new Uint8Array(16))
  bytes[6] = (bytes[6]! & 0x0f) | 0x40
  bytes[8] = (bytes[8]! & 0x3f) | 0x80
  const hex = [...bytes].map((b) => b.toString(16).padStart(2, '0')).join('')
  return `${hex.slice(0, 8)}-${hex.slice(8, 12)}-${hex.slice(12, 16)}-${hex.slice(16, 20)}-${hex.slice(20)}`
}

/** 지출 상세 폼의 처음 값. */
export function expenseDraft(expense: Expense): ExpenseDraft {
  const { amountWon, title, payerMemberId, shareMemberIds } = expense
  return { amountWon, title, payerMemberId, shareMemberIds }
}

/** 받침이 있으면 '은', 없으면 '는'. 받침 판정은 을/를과 같다(josa.ts). */
function withTopicParticle(word: string): string {
  return withObjectParticle(word).endsWith('을') ? `${word}은` : `${word}는`
}

/**
 * 지출 삭제 확인 본문(Figma 1122:9781). 구매 지출이면 짐이 '새로 사야 해요'로 돌아간다고 붙인다(1122:10091).
 */
export function deleteExpenseBody(expense: Pick<Expense, 'title' | 'amountWon' | 'itemName'>) {
  const money = `${expense.title} ${formatWon(expense.amountWon)}원이 정산에서`
  return expense.itemName === null
    ? `${money} 빠져요.`
    : `${money} 빠지고, 공용 짐 ${withTopicParticle(expense.itemName)} 다시 '새로 사야 해요'로 돌아가요.`
}

/**
 * 지출 버전 충돌(409 `EXPENSE_VERSION_CONFLICT`)의 최신 지출. 아니면 null.
 * 이 code는 명세의 `ExpenseConflict` 응답(지출 수정)에만 오고 그때 `latest`는 지출이다.
 */
export function expenseConflictLatest(error: unknown): ExpenseConflictLatest | null {
  if (!(error instanceof ApiError) || error.code !== 'EXPENSE_VERSION_CONFLICT') return null
  return (error.latest as ExpenseConflictLatest | undefined) ?? null
}
