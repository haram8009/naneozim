import { onScopeDispose, ref, watch, type Ref } from 'vue'
import { api, call } from '@/api/client'
import type { components } from '@/api/schema'
import { usePolling } from './usePolling'
import { useTripErrorHandler } from './useTripErrorHandler'

export type Expenses = components['schemas']['ExpenseListResponse']
type Member = components['schemas']['HomeMember']

/**
 * 경비 화면 응답(지출 목록, 여행 금액, 정산)과 방의 멤버. 불러오기 전과 처음 불러오다 실패했을 때는 null이다.
 * - 경비 응답에 이름이 없어 처음에는 홈 응답과 함께 부르고 오류는 한 번만 처리한다(useMemberItems와 같다).
 * - 보이는 동안 5초마다 경비만 다시 부른다(log '화면별 새로고침', ADR 0005). 처음 불러오기가 실패했으면 홈부터 다시 부른다.
 * - 다시 부른 경비에 홈에 없던 멤버(그 뒤 참여한 결제자나 정산 멤버)가 있으면 그 멤버마다 홈을 한 번만 다시 부른다.
 *   그래도 없으면 나간 멤버다.
 */
export function useExpenses(tripId: Ref<number>) {
  const expenses = ref<Expenses | null>(null)
  const members = ref<Member[] | null>(null)
  /** 보는 멤버. 지출 추가의 기본 결제자다. */
  const me = ref<number | null>(null)
  const handleError = useTripErrorHandler()

  const getExpenses = (trip: number) =>
    call(api.GET('/trips/{tripId}/expenses', { params: { path: { tripId: trip } } }))
  const getHome = (trip: number) =>
    call(api.GET('/trips/{tripId}', { params: { path: { tripId: trip } } }))

  /** 홈을 다시 불러 본 멤버. 같은 멤버로는 두 번 부르지 않는다. */
  let asked = new Set<number>()
  function unknownMembers(response: Expenses, known: Member[]) {
    const ids = new Set(known.map((member) => member.memberId))
    return [
      ...response.items.map((expense) => expense.payerMemberId),
      ...(response.settlement?.members ?? []).map((member) => member.memberId),
    ].filter((id) => !ids.has(id) && !asked.has(id))
  }

  // 다른 방으로 옮기면 앞 방 응답은 버리고, 겹치면 마지막으로 보낸 요청의 응답만 쓴다(#152).
  let latest = 0
  onScopeDispose(() => {
    latest += 1
  })
  /** refresh면 보이는 내용을 두고 경비만 다시 부른다. */
  async function load(trip: number, refresh = false) {
    const request = ++latest
    const current = () => request === latest && trip === tripId.value
    try {
      if (!refresh || !members.value) {
        if (!refresh) {
          expenses.value = null
          members.value = null
          asked = new Set()
        }
        const [response, home] = await Promise.all([getExpenses(trip), getHome(trip)])
        if (!current()) return
        // 함께 받은 홈에 없는 멤버는 나간 멤버라 다시 묻지 않는다.
        unknownMembers(response, home.members).forEach((id) => asked.add(id))
        expenses.value = response
        members.value = home.members
        me.value = home.me.memberId
        return
      }
      const response = await getExpenses(trip)
      if (!current()) return
      const unknown = unknownMembers(response, members.value)
      if (unknown.length > 0) {
        unknown.forEach((id) => asked.add(id))
        const home = await getHome(trip)
        if (!current()) return
        members.value = home.members
      }
      expenses.value = response
    } catch (error) {
      if (current()) handleError(error)
    }
  }

  watch(tripId, (trip) => load(trip), { immediate: true })
  usePolling(() => load(tripId.value, true))
  return { expenses, members, me, reload: () => load(tripId.value, true) }
}
