import type { components } from '@/api/schema'

/** 지출 금액 범위(S11). 1원부터 1억 원까지의 정수. */
export const MIN_AMOUNT_WON = 1
export const MAX_AMOUNT_WON = 100_000_000
/** 지출 항목은 앞뒤 공백을 지운 1~20자(log 12/04). */
export const MAX_TITLE_LENGTH = 20

/** 지출 추가·상세 폼의 값. 지출 등록 요청에서 구매 지출 필드를 빼고, 금액은 아직 넣지 않았으면 null. */
export type ExpenseDraft = Omit<
  components['schemas']['CreateExpenseRequest'],
  'amountWon' | 'itemId' | 'itemVersion'
> & { amountWon: number | null }

const won = new Intl.NumberFormat('ko-KR')

/** 금액을 세 자리 쉼표로. '1,284,000' */
export function formatWon(amount: number): string {
  return won.format(amount)
}

/**
 * 나눌 사람 제목 옆 요약(log 12/07 '경비 문구 통일').
 * 'N명, 1명당 N원'에 나누어떨어지지 않으면 '(남는 N원은 결제자)'. 남는 원은 결제자가 부담한다(S13).
 * 금액이 없으면 모두 고른 때 'N명 전원', 일부만 고르면 'N명'.
 */
export function shareSummary(
  amountWon: number | null,
  shareCount: number,
  payerName: string,
  memberCount = shareCount,
): string {
  if (!amountWon || shareCount === 0) {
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
