import assert from 'node:assert/strict'
import { chromium } from 'playwright-core'

const room = process.argv[2]
assert.match(room ?? '', /^t[0-9]+$/, 'QA 45901 / 1 여행방 ID를 입력하세요.')
const browser = await chromium.launch({ channel: 'chrome' })
try {
  const p = await browser.newPage({
    viewport: { width: 360, height: 800 },
    baseURL: 'http://127.0.0.1:15159',
  })
  p.setDefaultTimeout(16000)
  const button = (name) => p.getByRole('button', { name, exact: true })
  const dialog = p.getByRole('dialog')
  const path = '/api/trips/' + room
  let sent = 0
  p.on('request', (r) => {
    if (r.url().endsWith('/items/recognize')) sent++
  })
  const login = await p.request.get('/api/auth/kakao/login', { maxRedirects: 0 })
  const state = new URL(login.headers().location).searchParams.get('state')
  const callback = await p.request.get('/api/auth/kakao/callback', {
    params: { code: '45901', state },
    maxRedirects: 0,
  })

  assert.ok(callback.status() >= 300 && callback.status() < 400)
  await p.goto('/trips/' + room + '/my-items')
  const photo = await p.evaluate(() => {
    const c = document.createElement('canvas')
    c.width = 120
    c.height = 90
    const ctx = c.getContext('2d')
    ctx.fillStyle = 'green'
    ctx.fillRect(15, 15, 40, 50)
    return c.toDataURL().split(',')[1]
  })

  async function analyze() {
    const before = sent
    await button('사진으로 확인').click()
    await p
      .locator('input[aria-label="갤러리"]')
      .setInputFiles({
        name: 'fake.png',
        mimeType: 'image/png',
        buffer: Buffer.from(photo, 'base64'),
      })
    await button('이 사진 분석하기').waitFor()
    assert.equal(sent, before)
    await button('이 사진 분석하기').click()
    await button('보관 위치 선택').waitFor()
    assert.equal(sent, before + 1)

    await dialog.getByText('수량을 입력해 주세요.').waitFor()
    assert.deepEqual(
      await dialog
        .getByLabel('인식 이름')
        .evaluateAll((inputs) => inputs.map((input) => input.value)),
      ['충전기', '안경', '수건', '카메라'],
    )
    await dialog.getByRole('button', { name: '삭제', exact: true }).nth(1).click()
  }

  async function applyRows(expected, cleared) {
    const applied = p.waitForResponse((r) => r.url().endsWith('/items/scan-confirm'))
    await button(expected.length + '건 적용').click()
    const result = await (await applied).json()
    assert.deepEqual(
      result.rows.map((row) => row.result),
      expected,
    )
    assert.equal(result.confirmationCleared, cleared)
    assert.equal(result.confirmed, !cleared)
    await p.getByText('적용 결과', { exact: true }).waitFor()
    await dialog.getByRole('button', { name: '완료', exact: true }).click()
    await p.reload()
    await button('사진으로 확인').waitFor()
  }

  // 수건도 제외하고 기존 짐만 체크하면 확정을 유지한다.
  await analyze()
  await dialog.getByRole('button', { name: '삭제', exact: true }).nth(1).click()
  await applyRows(['CHECKED'], false)

  await analyze()
  await button('보관 위치 선택').click()
  await p.getByLabel('전체 보관 위치').selectOption('CHECKED')
  await p.getByLabel('수건 보관 위치').selectOption('CABIN')

  await applyRows(['ALREADY_CHECKED', 'CREATED'], true)
  const mine = await (await p.request.get(path + '/me/items')).json()
  assert.equal(mine.confirmedAt, null)
  assert.equal(mine.items.length, 3)
  for (const [name, checked, quantity] of [
    ['충전기', true, 1],
    ['안경', false, 1],
    ['수건', true, 2],
  ]) {
    const item = mine.items.find((o) => o.item.name === name).item
    assert.equal(item.checked, checked)
    assert.equal(item.quantity, quantity)
    assert.equal(item.location, 'CABIN')
  }

  console.log('S31 사진 확인 통과')
} finally {
  await browser.close()
}
