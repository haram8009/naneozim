/** 읽을 때 받침이 남는 숫자(영·일·삼·육·칠·팔)와 영문 글자(엘·엠·엔·알). */
const DIGITS_WITH_FINAL = new Set(['0', '1', '3', '6', '7', '8'])
const LETTERS_WITH_FINAL = new Set(['l', 'm', 'n', 'r'])

/** 이름 끝의 이모지와 괄호 속 덧붙임. 읽지 않거나 앞말에 맞추므로 조사를 고를 때 건너뛴다. '여권🛂을', '충전기(검정)를' */
const UNREAD_TAIL =
  /(?:\([^()]*\)|\p{Extended_Pictographic}|\p{Emoji_Modifier}|\u200d|\ufe0f|\s)+$/u

/** 조사를 고를 때 보는 마지막 글자. 없으면 빈 문자열이다. */
function lastLetter(word: string): string {
  return word.replace(UNREAD_TAIL, '').slice(-1)
}

function endsWithFinalConsonant(word: string): boolean {
  const last = lastLetter(word)
  const code = last.charCodeAt(0) - 0xac00
  if (code >= 0 && code < 11172) return code % 28 !== 0
  if (/\d/.test(last)) return DIGITS_WITH_FINAL.has(last)
  return LETTERS_WITH_FINAL.has(last.toLowerCase())
}

/** 짐 이름 뒤에 을/를을 붙인다. '여권을 지울까요?', '보조배터리 10000mAh를 지울까요?' */
export function withObjectParticle(word: string): string {
  return `${word}${endsWithFinalConsonant(word) ? '을' : '를'}`
}

/** 작은따옴표로 묶은 이름 뒤에 을/를을 붙인다. 조사는 따옴표가 아니라 이름에 맞춘다. "'여권'을" */
export function withQuotedObject(word: string): string {
  return `'${word}'${endsWithFinalConsonant(word) ? '을' : '를'}`
}

/** 이름 뒤에 이/가를 붙인다. '하람 님이', '탈퇴한 멤버가', '탈퇴한 멤버 1이' */
export function withSubjectParticle(word: string): string {
  return `${word}${endsWithFinalConsonant(word) ? '이' : '가'}`
}

/** 이름 뒤에 은/는을 붙인다. '보조배터리는 위탁할 수 없어요', '라이터는', '폭죽은' */
export function withTopicParticle(word: string): string {
  return `${word}${endsWithFinalConsonant(word) ? '은' : '는'}`
}

/** 이름 뒤에 이에요/예요를 붙인다. '담당자는 시온이에요.', '담당자는 민지예요.' */
export function withCopula(word: string): string {
  return `${word}${endsWithFinalConsonant(word) ? '이에요' : '예요'}`
}

/** 이름 뒤에 이라서/라서를 붙인다. '부산이라서 챙기면 좋은 짐', '오키나와라서 챙기면 좋은 짐' */
export function withReason(word: string): string {
  return `${word}${endsWithFinalConsonant(word) ? '이라서' : '라서'}`
}

/** 읽을 때 ㄹ 받침으로 끝나는 숫자(일·칠·팔)와 영문 글자(엘·알). 로/으로에서 받침이 없는 것처럼 '로'를 붙인다. */
const DIGITS_WITH_RIEUL = new Set(['1', '7', '8'])
const LETTERS_WITH_RIEUL = new Set(['l', 'r'])

function endsWithRieul(word: string): boolean {
  const last = lastLetter(word)
  const code = last.charCodeAt(0) - 0xac00
  if (code >= 0 && code < 11172) return code % 28 === 8
  if (/\d/.test(last)) return DIGITS_WITH_RIEUL.has(last)
  return LETTERS_WITH_RIEUL.has(last.toLowerCase())
}

/** 이름 뒤에 로/으로를 붙인다. ㄹ 받침은 '로'다. '보조배터리로 확인했어요', '지갑으로', '물로' */
export function withDirection(word: string): string {
  return `${word}${endsWithFinalConsonant(word) && !endsWithRieul(word) ? '으로' : '로'}`
}
