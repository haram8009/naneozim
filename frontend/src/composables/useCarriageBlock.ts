import { ref } from 'vue'
import { carriageProhibitedLatest } from '@/api/client'
import type { components } from '@/api/schema'
import { LOCATIONS, type Location } from '@/utils/carriage'

type Schemas = components['schemas']

export interface CarriageBlock {
  name: string
  /** 이미 저장된 짐을 고치던 중인지 */
  saved: boolean
  location: Location
  verdict: Schemas['CarriageVerdict']
}

/**
 * 어디에도 실을 수 없다고 서버가 저장을 막았을 때(409 `CARRIAGE_PROHIBITED`)의 시트(S25, #443).
 * 막을지는 서버만 정한다. 화면의 판정은 허용량을 정했는지, 누가 챙기는지를 모른다.
 */
export function useCarriageBlock({ saved }: { saved: boolean }) {
  const block = ref<CarriageBlock | null>(null)

  /** 막힌 오류면 시트를 열고 true. 위치별 판정이 없으면 보통 오류로 다루게 false를 준다. */
  function showBlock(error: unknown, item: { name: string; location: Location | null }) {
    const carriage = carriageProhibitedLatest(error)
    if (!carriage) return false
    // 고른 위치와 관계없이 용량을 고쳐 풀 수 있는 사유를 먼저 알린다. 위탁은 용량이 아니라 위치만 사유로 준다.
    const fixable = LOCATIONS.find((value) =>
      carriage[value].reasons.some(({ code }) => code === 'CONDITION_NOT_MET'),
    )
    const location = fixable ?? item.location ?? 'CABIN'
    block.value = { name: item.name.trim(), saved, location, verdict: carriage[location] }
    return true
  }
  const closeBlock = () => (block.value = null)
  return { block, showBlock, closeBlock }
}
