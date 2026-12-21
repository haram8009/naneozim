/** 읽을 때 받침이 남는 숫자(영·일·삼·육·칠·팔)와 영문 글자(엘·엠·엔·알). */
const DIGITS_WITH_FINAL = new Set(['0', '1', '3', '6', '7', '8'])
const LETTERS_WITH_FINAL = new Set(['l', 'm', 'n', 'r'])

function endsWithFinalConsonant(word: string): boolean {
  const trimmed = word.trim()
  const last = trimmed.charAt(trimmed.length - 1)
  const code = last.charCodeAt(0) - 0xac00
  if (code >= 0 && code < 11172) return code % 28 !== 0
  if (/\d/.test(last)) return DIGITS_WITH_FINAL.has(last)
  return LETTERS_WITH_FINAL.has(last.toLowerCase())
}

/** 짐 이름 뒤에 을/를을 붙인다. '여권을 지울까요?', '보조배터리 10000mAh를 지울까요?' */
export function withObjectParticle(word: string): string {
  return `${word}${endsWithFinalConsonant(word) ? '을' : '를'}`
}

/** 이름 뒤에 이에요/예요를 붙인다. '담당자는 시온이에요.', '담당자는 민지예요.' */
export function withCopula(word: string): string {
  return `${word}${endsWithFinalConsonant(word) ? '이에요' : '예요'}`
}

/** 이름 뒤에 이라서/라서를 붙인다. '부산이라서 챙기면 좋은 짐', '오키나와라서 챙기면 좋은 짐' */
export function withReason(word: string): string {
  return `${word}${endsWithFinalConsonant(word) ? '이라서' : '라서'}`
}
