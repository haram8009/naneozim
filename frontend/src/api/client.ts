import createClient, { type Middleware } from 'openapi-fetch'
import type { components, paths } from './schema'

type ErrorCode = components['schemas']['ErrorCode']
type ItemConflictLatest = NonNullable<components['schemas']['ItemConflictResponse']['latest']>
type ConfirmIssue = components['schemas']['ConfirmIssue']
/** 오류 본문. 409는 operation마다 `latest`의 타입이 다르다(`ItemConflictResponse` 등). */
type ErrorResponse = components['schemas']['ErrorResponse'] & { latest?: unknown }

const RETRY_MESSAGE = '잠시 후 다시 시도해 주세요.'
const SAFE_METHODS = new Set(['GET', 'HEAD', 'OPTIONS'])

/** 서버 오류 응답. 분기는 `code`로만 하고 `message`는 그대로 보여 준다. */
export class ApiError extends Error {
  constructor(
    readonly status: number,
    readonly code: ErrorCode,
    message: string,
    readonly latest?: unknown,
  ) {
    super(message)
    this.name = 'ApiError'
  }
}

/**
 * 앱의 답을 받지 못해 서버가 처리했는지 알 수 없는 오류. 0은 연결이 끊긴 것, 502 이상은 앱이 아니라 중간 서버의 답이다.
 */
export function isAnswerLost({ status }: ApiError): boolean {
  return status === 0 || status >= 502
}

function readCookie(name: string): string | null {
  const entry = document.cookie.split('; ').find((part) => part.startsWith(`${name}=`))
  return entry ? decodeURIComponent(entry.slice(name.length + 1)) : null
}

const csrf: Middleware = {
  onRequest({ request }) {
    if (SAFE_METHODS.has(request.method)) return
    const token = readCookie('XSRF-TOKEN')
    if (token) request.headers.set('X-XSRF-TOKEN', token)
  },
}

function isErrorResponse(body: unknown): body is ErrorResponse {
  return (
    typeof body === 'object' &&
    body !== null &&
    typeof (body as ErrorResponse).code === 'string' &&
    typeof (body as ErrorResponse).message === 'string'
  )
}

export const api = createClient<paths>({
  baseUrl: `${window.location.origin}/api`,
  credentials: 'same-origin',
  // 요청할 때의 fetch를 쓴다. 테스트의 MSW가 바꾼 fetch도 이렇게 해야 잡힌다.
  fetch: (request) => globalThis.fetch(request),
})
api.use(csrf)

/** openapi-fetch 결과에서 본문을 꺼낸다. 실패하면 `ApiError`를 던진다. */
export async function call<T>(
  request: Promise<{ data?: T; error?: unknown; response: Response }>,
): Promise<T> {
  let result: Awaited<typeof request>
  try {
    result = await request
  } catch {
    throw new ApiError(0, 'INTERNAL_ERROR', RETRY_MESSAGE)
  }
  const { data, error, response } = result
  if (response.ok) return data as T
  if (isErrorResponse(error)) {
    throw new ApiError(response.status, error.code, error.message, error.latest ?? undefined)
  }
  throw new ApiError(response.status, 'INTERNAL_ERROR', RETRY_MESSAGE)
}

/**
 * 짐 버전 충돌(409 `ITEM_VERSION_CONFLICT`)의 최신 짐. 아니면 null.
 * `latest`는 operation마다 모양이 달라 unknown으로 받으므로 짐 충돌의 타입으로 좁히는 곳을 여기 하나로 둔다.
 * 여행의 짐에만 쓴다. 같은 코드인 자주 챙기는 짐 수정은 FavoriteItemConflictResponse를 쓴다.
 */
export function itemConflictLatest(error: unknown): ItemConflictLatest | null {
  if (!(error instanceof ApiError) || error.code !== 'ITEM_VERSION_CONFLICT') return null
  return (error.latest as ItemConflictLatest | undefined) ?? null
}

/** 어디에도 실을 수 없어 저장이 막혔을 때(409 `CARRIAGE_PROHIBITED`)의 위치별 판정. 아니면 null. */
export function carriageProhibitedLatest(
  error: unknown,
): components['schemas']['CarriageByLocation'] | null {
  if (!(error instanceof ApiError) || error.code !== 'CARRIAGE_PROHIBITED') return null
  return (error.latest as components['schemas']['CarriageByLocation'] | undefined) ?? null
}

/**
 * 확정이 막혔을 때(409 `CONFIRMATION_BLOCKED`) 막은 짐들. 아니면 빈 목록.
 * 이 code는 명세의 `ConfirmationBlockedResponse`(내 짐 확정)에만 오고 그때 `latest`는 ConfirmIssue 목록이다.
 */
export function confirmationBlockers(error: unknown): ConfirmIssue[] {
  if (!(error instanceof ApiError) || error.code !== 'CONFIRMATION_BLOCKED') return []
  return (error.latest as ConfirmIssue[] | undefined) ?? []
}

/** 카카오 로그인으로 보내는 주소. 로그인 뒤 `redirect`(같은 사이트의 경로)로 돌아온다. */
export function loginUrl(redirect: string): string {
  const path = '/auth/kakao/login' satisfies keyof paths
  const query = { redirect } satisfies NonNullable<paths[typeof path]['get']['parameters']['query']>
  return `/api${path}?${new URLSearchParams(query)}`
}
