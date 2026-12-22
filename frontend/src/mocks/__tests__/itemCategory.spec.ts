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
  const expected =
    status === 400
      ? {
          code: 'INVALID_INPUT',
          message:
            category === null
              ? '입력한 내용을 다시 확인해 주세요.'
              : '짐을 추가한 뒤에는 분류를 바꿀 수 없어요.',
        }
      : { category, quantity: 2, version: category === 'REQUIRED' ? 0 : 1 }
  expect(await response.json()).toMatchObject(expected)
})

it('NT15 필수 짐 이름을 바꾸면 version이 오른다', async () => {
  const response = await fetch('http://localhost/api/trips/tokyoTrip_42/items/101', {
    method: 'PATCH',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ version: 0, name: '새 이름' }),
  })
  expect(await response.json()).toMatchObject({ name: '새 이름', version: 1 })
})
