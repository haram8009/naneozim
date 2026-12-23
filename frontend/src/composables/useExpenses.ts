import { onScopeDispose, ref, watch, type Ref } from 'vue'
import { api, call } from '@/api/client'
import type { components } from '@/api/schema'
import { rememberRoom } from '@/utils/betaEvents'
import { usePolling } from './usePolling'
import { useTripErrorHandler } from './useTripErrorHandler'
import { useTripOffline } from './useTripOffline'

export type Expenses = components['schemas']['ExpenseListResponse']
type Member = components['schemas']['ExpenseMember']

/**
 * 경비 화면 응답(지출 목록, 여행 금액, 정산)과 이름을 찾을 멤버. 불러오기 전과 처음 불러오다 실패했을 때는 null이다.
 * - 멤버는 경비 응답의 `members`다. 나간 멤버도 `left`로 들어 있어 '나감'을 단다(S22, log 12/19 '나간 멤버 이름').
 * - 보는 멤버(`me`)만 홈 응답에 있어 처음에 함께 부르고 오류는 한 번만 처리한다.
 * - 보이는 동안 5초마다 경비만 다시 부른다(log '화면별 새로고침', ADR 0005). 처음 불러오기가 실패했으면 홈부터 다시 부른다.
 */
export function useExpenses(tripId: Ref<string>) {
  const expenses = ref<Expenses | null>(null)
  const members = ref<Member[] | null>(null)
  /** 보는 멤버. 지출 추가의 기본 결제자다. */
  const me = ref<number | null>(null)
  const handleError = useTripErrorHandler()
  const showOffline = useTripOffline()

  const getExpenses = (trip: string) =>
    call(api.GET('/trips/{tripId}/expenses', { params: { path: { tripId: trip } } }))
  const getHome = (trip: string) =>
    call(api.GET('/trips/{tripId}', { params: { path: { tripId: trip } } }))

  // 다른 방으로 옮기면 앞 방 응답은 버리고, 겹치면 마지막으로 보낸 요청의 응답만 쓴다(#152).
  let latest = 0
  onScopeDispose(() => {
    latest += 1
  })
  /** refresh면 보이는 내용을 두고 경비만 다시 부른다. */
  async function load(trip: string, refresh = false) {
    const request = ++latest
    const current = () => request === latest && trip === tripId.value
    try {
      if (!refresh || me.value === null) {
        if (!refresh) {
          expenses.value = null
          members.value = null
          me.value = null
        }
        const [response, home] = await Promise.all([getExpenses(trip), getHome(trip)])
        rememberRoom(trip, home.trip.betaCohort)
        if (!current()) return
        expenses.value = response
        members.value = response.members
        me.value = home.me.memberId
        return
      }
      const response = await getExpenses(trip)
      if (!current()) return
      expenses.value = response
      members.value = response.members
    } catch (error) {
      if (!current()) return
      if (expenses.value === null && showOffline(error)) return
      handleError(error)
    }
  }

  watch(tripId, (trip) => load(trip), { immediate: true })
  usePolling(() => load(tripId.value, true))
  return { expenses, members, me, reload: () => load(tripId.value, true) }
}
