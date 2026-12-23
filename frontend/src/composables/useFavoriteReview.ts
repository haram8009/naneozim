import { computed, ref, watch } from 'vue'
import { api, call, ApiError } from '@/api/client'
import type { components } from '@/api/schema'
import { useTripErrorHandler } from './useTripErrorHandler'
import { useToastStore } from '@/stores/useToastStore'

type Review = components['schemas']['FavoriteReviewRequest']

/** 계정·여행별 완료 여부, KST 종료일과 모의 방 판정은 서버에 맡긴다. */
export function useFavoriteReview(trip: () => string | undefined) {
  const handleError = useTripErrorHandler()
  const toast = useToastStore()
  const items = ref<components['schemas']['FavoriteCandidate'][]>([])
  const selected = ref(new Set<number>())
  const manualAvailable = ref(false)
  const manual = ref(false)
  const busy = ref(false)
  const failure = ref('')
  const skipFailed = ref(false)
  const retryLoad = ref(false)
  const open = computed(() => items.value.length > 0)
  let session = 0
  watch(
    trip,
    (id, _, cleanup) => {
      cleanup(() => {
        session++
      })
      items.value = []
      failure.value = ''
      busy.value = false
      manualAvailable.value = false
      retryLoad.value = false
      if (id) void load(false)
    },
    { immediate: true },
  )

  function report(error: unknown) {
    if (
      !(error instanceof ApiError) ||
      error.code === 'UNAUTHENTICATED' ||
      error.code === 'TRIP_NOT_FOUND'
    ) {
      handleError(error)
      return
    }
    if (open.value) failure.value = error.message
    else {
      retryLoad.value = true
      toast.show(error.message)
    }
  }

  async function load(direct: boolean, keep = false) {
    const tripId = trip()
    if (!tripId || busy.value) return
    const current = session
    busy.value = true
    manual.value = direct
    if (!keep) failure.value = ''
    retryLoad.value = false
    try {
      const data = await call(
        api.GET('/trips/{tripId}/me/favorite-candidates', {
          params: { path: { tripId }, query: { manual: direct } },
        }),
      )
      if (current !== session) return
      manualAvailable.value = data.manualAvailable
      items.value = (direct ? data.manualAvailable : data.pending) ? data.items : []
      selected.value = new Set(
        items.value
          .filter((item) => (keep ? selected.value.has(item.itemId) : item.tripCount >= 3))
          .map((item) => item.itemId),
      )
      if (!open.value) {
        if (keep) toast.show(failure.value)
        else if (direct) toast.show('저장할 짐이 없어요.')
        if (!direct && data.pending) {
          busy.value = false
          await submit(true)
        }
      }
    } catch (error) {
      if (current === session) report(error)
    } finally {
      if (current === session) busy.value = false
    }
  }
  async function submit(skip = false) {
    const tripId = trip()
    if (!tripId || busy.value) return
    if (skip && manual.value) {
      items.value = []
      failure.value = ''
      return
    }
    const current = session
    const body: Review = {
      action: skip ? 'SKIP' : manual.value ? 'MANUAL' : 'SAVE',
      rows: skip
        ? []
        : items.value
            .filter((item) => selected.value.has(item.itemId))
            .map(({ itemId, version }) => ({ itemId, version })),
    }
    busy.value = true
    failure.value = ''
    try {
      await call(
        api.POST('/trips/{tripId}/me/favorite-review', { params: { path: { tripId } }, body }),
      )
      if (current !== session) return
      items.value = []
      if (!skip) toast.show('자주 챙기는 짐에 저장했어요.')
    } catch (error) {
      if (current !== session) return
      skipFailed.value = skip
      report(error)
      if (error instanceof ApiError && error.code === 'INVALID_INPUT' && open.value) {
        busy.value = false
        await load(manual.value, true)
      }
    } finally {
      if (current === session) busy.value = false
    }
  }
  return {
    open,
    manual,
    manualAvailable,
    busy,
    items,
    selected,
    failure,
    skipFailed,
    retryLoad,
    load,
    submit,
  }
}
