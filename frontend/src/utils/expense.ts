/** 지출 금액 범위(S11). 1원부터 1억 원까지의 정수. */
export const MIN_AMOUNT_WON = 1
export const MAX_AMOUNT_WON = 100_000_000
/** 지출 항목은 앞뒤 공백을 지운 1~20자(log 12/04). */
export const MAX_TITLE_LENGTH = 20

/** 지출 추가·상세 폼의 값. 금액은 아직 넣지 않았으면 null. */
export interface ExpenseDraft {
  amountWon: number | null
  title: string
  payerMemberId: number
  shareMemberIds: number[]
}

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

/** 금액 칸의 글자에서 숫자만 남긴다. 음수 기호와 소수점은 받지 않는다(NT40). */
export function amountFromInput(text: string): number | null {
  const digits = text.replace(/\D/g, '')
  return digits ? Number(digits) : null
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
  const title = draft.title.trim()
  return (
    draft.amountWon !== null &&
    amountError(draft.amountWon) === null &&
    title.length >= 1 &&
    title.length <= MAX_TITLE_LENGTH &&
    draft.shareMemberIds.length > 0
  )
}
