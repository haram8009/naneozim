import { trackBeta } from '@/utils/betaEvents'
import { ref, toValue, watch, type MaybeRefOrGetter } from 'vue'
import { api, call } from '@/api/client'
import type { components } from '@/api/schema'
import { useCopyLink } from '@/composables/useCopyLink'
import { useStayed } from '@/composables/useStayed'
import { useTripErrorHandler } from '@/composables/useTripErrorHandler'
import { formatTripDates } from '@/utils/format'

type Trip = Pick<components['schemas']['TripSummary'], 'destination' | 'startDate' | 'endDate'>

/**
 * 초대 링크를 공유 창으로 보내고, 공유 창이 없으면 복사한다(S2, NT04·NT05, fe_log 12/13).
 * 공유 창과 복사는 누른 순간에만 열리므로 링크는 방을 열 때 미리 받아 둔다.
 * 미리 받지 못했으면 누를 때 다시 부른다.
 */
export function useInviteShare(tripId: MaybeRefOrGetter<string>) {
  const copyLink = useCopyLink()
  const handleError = useTripErrorHandler()
  const trackStay = useStayed()
  const inviteUrl = ref<string | null>(null)
  /** 링크를 받고 공유 창을 열거나 복사하는 동안. 공유 창은 다시 열면 InvalidStateError를 던지므로 다시 누른 것은 무시한다. */
  let sharing = false

  const fetchUrl = (id: string) =>
    call(api.GET('/trips/{tripId}/invite', { params: { path: { tripId: id } } })).then(
      (res) => res.inviteUrl,
    )

  watch(
    () => toValue(tripId),
    (id, _, onCleanup) => {
      let stale = false
      onCleanup(() => (stale = true))
      inviteUrl.value = null
      // 실패는 누를 때 다시 불러 그때 알린다.
      fetchUrl(id).then(
        (url) => !stale && (inviteUrl.value = url),
        () => {},
      )
    },
    { immediate: true },
  )

  async function share(trip: Trip) {
    if (sharing) return
    sharing = true
    try {
      await send(trip)
    } finally {
      sharing = false
    }
  }

  async function send(trip: Trip) {
    let url = inviteUrl.value
    const id = toValue(tripId)
    if (url === null) {
      const stayed = trackStay()
      try {
        url = await fetchUrl(id)
      } catch (error) {
        return handleError(error, stayed())
      }
      if (id === toValue(tripId)) inviteUrl.value = url
    }
    trackBeta({ name: 'invite_share', tripId: id })
    if (typeof navigator.share === 'function') {
      const text = `${trip.destination} 여행 · ${formatTripDates(trip.startDate, trip.endDate)}`
      try {
        return await navigator.share({ text, url })
      } catch (error) {
        // 사용자가 닫은 것. 그 밖(열 수 없음 등)은 복사로 넘어간다.
        if (error instanceof DOMException && error.name === 'AbortError') return
      }
    }
    await copyLink(url)
  }

  return { share }
}
