import { ref, watch, type Ref } from 'vue'
import type { TripHome } from './useTripHome'

/** 방과 보는 멤버마다 따로 기억한다. 한 브라우저를 여러 계정이 써도 섞이지 않는다. */
const keyOf = (tripId: string, memberId: number) => `naneozim:lastHost:${tripId}:${memberId}`

function read(tripId: string, memberId: number): string | null {
  try {
    return localStorage.getItem(keyOf(tripId, memberId))
  } catch {
    return null
  }
}

function write(tripId: string, memberId: number, hostId: number) {
  try {
    localStorage.setItem(keyOf(tripId, memberId), String(hostId))
  } catch {
    // 저장하지 못하면 다음에 다시 비교할 뿐이다.
  }
}

/**
 * '새 방장' 태그를 달 멤버(log 12/19, api.md '새 방장 배지'). API에 없어서 방과 보는 멤버마다 마지막으로 본 방장을 브라우저에 기억한다.
 * 홈이 받은 방장이 기억한 방장과 다르면 그 방장을 돌려주고 새 방장을 기억한다. 처음 보는 방은 기억만 한다.
 * 다음에 홈을 열면 기억한 값과 같으니 다시 달지 않는다. 한 번 달면 이 화면을 보는 동안은 폴링이 와도 둔다.
 * 저장소를 쓸 수 없으면(사생활 보호 창 등) 달지 않는다.
 */
export function useNewHost(home: Ref<TripHome | null>) {
  const newHostId = ref<number | null>(null)
  let shownTripId: string | null = null
  watch(
    () => {
      const current = home.value
      const host = current?.members.find((m) => m.isHost)
      return current && host
        ? { tripId: current.trip.id, memberId: current.me.memberId, hostId: host.memberId }
        : null
    },
    (seen) => {
      if (!seen) return
      // 다른 방으로 옮기면 앞 방의 새 방장을 지운다. 옮기는 동안 홈은 잠시 null이라 방 ID를 따로 둔다.
      if (shownTripId !== seen.tripId) newHostId.value = null
      shownTripId = seen.tripId
      const remembered = read(seen.tripId, seen.memberId)
      if (remembered === String(seen.hostId)) return
      if (remembered !== null) newHostId.value = seen.hostId
      write(seen.tripId, seen.memberId, seen.hostId)
    },
    { immediate: true },
  )
  return newHostId
}
