import { computed, onScopeDispose, reactive, ref, watch, type Ref } from 'vue'
import { ApiError, api, call } from '@/api/client'
import type { components } from '@/api/schema'
import { LOCATIONS, type Location } from '@/utils/carriage'
import { blocked } from '@/utils/carriageFix'
import type { ConditionField, ItemConditions } from '@/utils/itemConditions'
import { useTripErrorHandler } from './useTripErrorHandler'

type Schemas = components['schemas']

const needsInfo = ({ reasons }: Schemas['CarriageVerdict']) =>
  reasons.some(({ code }) => code === 'CONDITION_REQUIRED')

/** 모르는 값(null)은 없는 것과 같다. */
const sameConditions = (a: ItemConditions | null, b: ItemConditions | null) => {
  const known = (value: ItemConditions | null) =>
    JSON.stringify(
      Object.entries(value ?? {})
        .filter(([, v]) => v != null)
        .sort(([x], [y]) => x.localeCompare(y)),
    )
  return known(a) === known(b)
}

/**
 * 짐 추가·수정의 추가 조건(S25, #443). 미리보기는 조건을 모르므로, 추가 정보가 필요한 짐이나 조건이 있는 짐은
 * `item-validations`로 다시 확인해 그 판정(`carriage`)을 쓴다. 확인하지 못하면 묻지 않고 저장하게 둔다. 서버가 저장할 때 다시 본다.
 * 넣은 조건은 이름마다 기억한다. 이름을 바꾸면 보내지 않고 되돌리면 다시 쓴다.
 */
export function useItemConditions(
  tripId: Ref<string>,
  preview: Readonly<Ref<Schemas['CarriagePreviewResponse'] | null>>,
  previewFresh: Readonly<Ref<boolean>>,
  query: () => {
    name: string
    /** null이면 저장된 품목을 잊었다(#712). */
    catalogItemId?: number | null
    quantity: number
    excludeItemId?: number
    caution?: boolean
  },
) {
  const handleError = useTripErrorHandler()
  /** 짐 수정이 불러온 짐 */
  const saved = ref<{
    name: string
    catalogItemId?: number
    conditions: ItemConditions | null
  } | null>(null)
  /** 이 화면에서 확인한 조건 */
  const answers = reactive(new Map<string, ItemConditions>())
  /** 저장할 때 이미 물은 것. 모른다고 했거나 취소했으면 다시 묻지 않는다(EX-3-09). */
  const asked = reactive(new Map<string, ConditionField[]>())

  const name = computed(() => query().name.trim())
  /** 저장된 조건. 고른 품목이 있으면 그 품목일 때, 없으면 저장된 품목을 잊지 않고 이름이 그대로일 때만 지금 짐의 것으로 본다. */
  const kept = computed(() => {
    if (!saved.value) return null
    const { catalogItemId } = query()
    const same =
      catalogItemId === undefined
        ? saved.value.name === name.value
        : saved.value.catalogItemId === catalogItemId
    return same ? saved.value.conditions : null
  })
  const conditions = computed(() => answers.get(name.value) ?? kept.value)
  const needed = computed(() => {
    // 주의 품목은 수량이 바뀌어 분석 당시 판정을 쓸 수 없는 때에도 다시 검사한다.
    if (query().caution) return true
    const carriage = preview.value?.carriage
    if (!carriage) return false
    return conditions.value !== null || LOCATIONS.some((location) => needsInfo(carriage[location]))
  })
  const row = computed<Schemas['ItemValidationRow']>(() => {
    const { catalogItemId, quantity, excludeItemId } = query()
    return {
      clientRowId: 'form',
      name: name.value,
      quantity,
      ...(typeof catalogItemId === 'number' && { catalogItemId }),
      ...(excludeItemId !== undefined && { excludeItemId }),
      ...(conditions.value && { conditions: conditions.value }),
    }
  })
  const key = computed(() => JSON.stringify([tripId.value, row.value]))
  const identity = computed(() =>
    JSON.stringify([tripId.value, name.value, query().catalogItemId ?? null]),
  )

  const result = ref<{
    identity: string
    /** 확인할 때 보낸 조건 */
    conditions: ItemConditions | null
    validation: Schemas['ItemValidation']
  } | null>(null)
  /** 답을 받았거나 실패한 마지막 요청 */
  const settled = ref<string | null>(null)
  const failedKey = ref<string | null>(null)
  let pending: { key: string; done: Promise<void> } | null = null
  onScopeDispose(() => (pending = null))

  async function load(requested: string, of: string) {
    const sent = conditions.value
    failedKey.value = null
    try {
      const { rows } = await call(
        api.POST('/trips/{tripId}/item-validations', {
          params: { path: { tripId: tripId.value } },
          body: { rows: [row.value] },
        }),
      )
      if (pending?.key !== requested) return
      result.value = rows[0] ? { identity: of, conditions: sent, validation: rows[0] } : null
    } catch (error) {
      if (pending?.key !== requested) return
      // 앞 결과는 물을 조건을 알 수 있게 남긴다. 판정에는 쓰지 않는다(`carriage`).
      failedKey.value = requested
      // 저절로 부르는 요청이라 미리보기와 같은 오류만 알린다.
      if (
        !(error instanceof ApiError) ||
        error.code === 'UNAUTHENTICATED' ||
        error.code === 'TRIP_NOT_FOUND'
      )
        handleError(error)
    }
    settled.value = requested
    pending = null
  }
  /** 지금 입력으로 확인하지 못했는지 */
  const failed = computed(() => needed.value && failedKey.value === key.value)
  /** 확인할 것이 없거나 지금 입력으로 확인한 답이 있는지. 실패했으면 저장할 때 한 번 더 확인한다. */
  const isSettled = () => !needed.value || (settled.value === key.value && !failed.value)
  /** 지금 입력으로 확인한다. 이미 확인했으면 바로, 같은 요청이 가고 있으면 그것을 기다린다. */
  function check(): Promise<void> {
    if (isSettled()) return Promise.resolve()
    if (pending?.key !== key.value) {
      // load가 답을 받은 뒤 pending을 비교하므로, 동기로 도는 앞부분보다 먼저 채운다.
      pending = { key: key.value, done: Promise.resolve() }
      pending.done = load(key.value, identity.value)
    }
    return pending.done
  }
  watch(
    () => (needed.value && previewFresh.value ? key.value : null),
    (next) => {
      if (next !== null && next !== settled.value) void check()
    },
  )

  /** 이 짐으로 확인한 결과. 수량이나 조건을 바꿔 다시 확인하는 동안에는 앞 결과다. */
  const validation = computed(() =>
    needed.value && result.value?.identity === identity.value ? result.value.validation : null,
  )
  /** 조건까지 본 세 위치의 판정. 조건이 있는데 확인하지 못했으면 판정하지 않는다. */
  const carriage = computed(() => {
    if (validation.value && !failed.value) return validation.value.carriage
    return needed.value && conditions.value ? null : (preview.value?.carriage ?? null)
  })
  /** `carriage`가 지금 입력으로 받은 것인지 */
  const fresh = computed(() => (needed.value ? settled.value === key.value : previewFresh.value))
  /** 물을 조건 전부. 없으면 입력을 두지 않는다. */
  const fields = computed(() => validation.value?.conditionFields ?? [])

  /** 이 위치(정하지 않았으면 넣을 수 있는 모든 위치)를 정보가 없어 판정하지 못하는지 */
  function missing(location: Location | null) {
    const now = carriage.value
    if (!now || fields.value.length === 0) return false
    const open = (location ? [location] : LOCATIONS).filter((value) => !blocked(now[value]))
    return open.length > 0 && open.every((value) => needsInfo(now[value]))
  }
  /** 입력 줄에 보일 상태. 바꾼 조건의 답이 오기 전에는 앞 판정으로 '추가 정보 필요'라고 하지 않는다. */
  function status(location: Location | null) {
    if (failed.value) return 'failed'
    if (validation.value && !sameConditions(result.value!.conditions, conditions.value))
      return 'checking'
    return missing(location) ? 'missing' : null
  }
  /** 저장하기 전에 물어야 하는지. 정보가 없고 아직 묻지 않은 것이 있을 때만. */
  function unasked(location: Location | null) {
    const done = asked.get(name.value) ?? []
    return (
      missing(location) && !!validation.value?.requiredFields.some((field) => !done.includes(field))
    )
  }
  function answer(next: ItemConditions) {
    // 스프레이가 아니라고 바꾸면 용량을 비운 채 넘어올 수 있다. 그래도 필요하면 다시 묻는다.
    const sprayOnly =
      conditions.value?.aerosol === true && next.aerosol === false && next.containerMl == null
    asked.set(
      name.value,
      fields.value.filter((field) => !(sprayOnly && field === 'CONTAINER_ML')),
    )
    answers.set(name.value, next)
  }
  const decline = () => asked.set(name.value, [...fields.value])
  function forget() {
    answers.delete(name.value)
    asked.delete(name.value)
  }
  /** 짐 수정이 불러온 짐의 조건. 이 화면에서 넣은 값은 잊는다. */
  function restore(item: {
    name: string
    catalogItem: { catalogItemId: number } | null
    conditions?: ItemConditions | null
  }) {
    answers.clear()
    asked.clear()
    saved.value = {
      name: item.name,
      catalogItemId: item.catalogItem?.catalogItemId,
      conditions: item.conditions ?? null,
    }
  }
  /**
   * 저장 요청에 넣을 조건. 이 화면에서 바꾼 때만 보내고, 모두 비웠으면 `{}`를 보내 서버도 비운다.
   * 이름을 바꿔도 같은 품목이면 서버가 조건을 남기는데 화면은 그것을 모르므로, 그때는 저장된 조건과 비교하지 않는다.
   */
  const body = computed<{ conditions?: ItemConditions }>(() => {
    const mine = answers.get(name.value)
    if (!mine) return {}
    const stale = kept.value === null && !sameConditions(saved.value?.conditions ?? null, null)
    return !stale && sameConditions(mine, kept.value) ? {} : { conditions: mine }
  })

  return {
    conditions,
    carriage,
    fresh,
    fields,
    body,
    settled: isSettled,
    check,
    status,
    unasked,
    answer,
    decline,
    forget,
    restore,
  }
}
export type ItemConditionsState = ReturnType<typeof useItemConditions>
