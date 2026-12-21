import { expect, it } from 'vitest'

it.each([
  ['동일 분류', 201, 'PERSONAL', 200],
  ['동일 분류', 101, 'REQUIRED', 200],
  ['NT15b', 201, 'REQUIRED', 400],
  ['NT15a', 101, 'PERSONAL', 400],
  ['잘못된 분류', 201, null, 400],
] as const)('%s · 짐 %i 수정에 분류 %s 전송 시 %i를 돌려준다', async (_, id, category, status) => {
  const response = await fetch(`http://localhost/api/trips/tokyoTrip_42/items/${id}`, {
    method: 'PATCH',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ version: 0, category, quantity: 2 }),
  })
  expect(response.status).toBe(status)
  expect(await response.json()).toMatchObject(
    status === 400 ? { code: 'INVALID_INPUT' } : { category, quantity: 2 },
  )
})
