import { afterEach, describe, expect, it, vi } from 'vitest'
import { effectScope, nextTick, ref, type EffectScope } from 'vue'
import { flushPromises } from '@vue/test-utils'
import { http, HttpResponse } from 'msw'
import { mockCarriagePreview } from '@/mocks/handlers'
import { server } from '@/mocks/server'
import { deferred } from '@/__tests__/deferred'
import { emptyItemForm, type ItemFormValue } from '@/utils/itemForm'
import { useItemFormCarriage } from '../useCarriagePreview'

const handleError = vi.fn<(error: unknown) => void>()
vi.mock('../useTripErrorHandler', () => ({ useTripErrorHandler: () => handleError }))

let scope: EffectScope | undefined
afterEach(() => {
  scope?.stop()
  handleError.mockClear()
})

/** 미리보기에 간 이름을 모으고, `hold`의 이름은 `release()`를 부를 때까지 응답을 미룬다. */
function previews(hold: string) {
  const names: string[] = []
  const gate = deferred()
  server.use(
    http.get('*/api/trips/:tripId/me/carriage-preview', async ({ request }) => {
      const name = new URL(request.url).searchParams.get('name') ?? ''
      names.push(name)
      if (name === hold) await gate.promise
      return HttpResponse.json(mockCarriagePreview(name))
    }),
  )
  return { names, release: gate.resolve }
}

function start(initial: Partial<ItemFormValue>) {
  const form = ref<ItemFormValue>({ ...emptyItemForm(), ...initial })
  scope = effectScope()
  const carriage = scope.run(() => useItemFormCarriage(ref('okinawaTrip_7'), form))!
  return { form, ...carriage }
}

/** 늦은 응답이 화면에 닿을 만큼 기다린다. 다음 미리보기 타이머(300ms)보다 짧다. */
async function settle() {
  await new Promise((resolve) => setTimeout(resolve, 50))
  await flushPromises()
}

describe('useItemFormCarriage · 늦은 미리보기', () => {
  it('후보를 고른 뒤 잘 모르겠어요로 확인하면 고른 품목의 늦은 미리보기를 버린다', async () => {
    const { names, release } = previews('보조배터리')
    const { form, choose, nameCheck, notice } = start({ name: '배터리', location: 'CHECKED' })
    await vi.waitFor(() => expect(nameCheck.value).toBe('unmatched'))

    choose({ catalogItemId: 2301, name: '보조배터리' }, false)
    await vi.waitFor(() => expect(names).toContain('보조배터리'))
    choose(null, false)
    // 화면처럼 바뀐 요청 내용이 반영된 뒤에 앞 응답이 도착한다.
    await nextTick()
    release()
    await settle()

    // 보조배터리로 채운 예상 무게나 위탁 금지가 '배터리'에 붙지 않는다(issue #374).
    expect(form.value.weightKg).toBe('')
    expect(notice.value?.kind).not.toBe('blocked')
    expect(nameCheck.value).toBe('unmatched')

    await vi.waitFor(() => expect(names[names.length - 1]).toBe('배터리'))
    await settle()
    expect(form.value.weightKg).toBe('')
    expect(nameCheck.value).toBe('unmatched')
  })

  it('요청 중에 이름을 사전에 있는 이름으로 고치면 앞 이름의 판정을 버린다', async () => {
    const { names, release } = previews('배터리')
    const { form, nameCheck } = start({ name: '배터리', location: 'CHECKED' })
    await vi.waitFor(() => expect(names).toEqual(['배터리']))

    form.value.name = '보조배터리'
    await nextTick()
    release()
    await settle()
    expect(nameCheck.value).toBeNull()

    await vi.waitFor(() => expect(form.value.weightKg).toBe('0.2'))
    expect(nameCheck.value).toBeNull()
  })
})
