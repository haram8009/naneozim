import assert from 'node:assert/strict'
import { chromium } from 'playwright-core'

const room = process.argv[2]
const mode = process.argv[3]
assert.ok(mode === undefined || mode === '--review', '검토만 하려면 --review를 사용하세요.')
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
    await p.locator('input[aria-label="갤러리"]').setInputFiles({
      name: 'fake.png',
      mimeType: 'image/png',
      buffer: Buffer.from(photo, 'base64'),
    })
    await button('이 사진으로 짐 확인하기').waitFor()
    assert.equal(sent, before)
    const preview = await dialog.getByAltText('분석할 사진').getAttribute('src')
    const response = p.waitForResponse((r) => r.url().endsWith(path + '/items/recognize'))
    await button('이 사진으로 짐 확인하기').click()
    const { rows } = await (await response).json()
    assert.deepEqual(
      rows.map((row) => row.candidates.length),
      [1, 1, 0, 0],
    )
    assert.deepEqual(
      rows.map((row) => row.quantity),
      [1, 1, 2, null],
    )
    await dialog.getByText('총 4종을 찾았어요').waitFor()
    assert.ok(preview.startsWith('blob:'))
    assert.equal(
      await p.evaluate(
        (url) =>
          fetch(url).then(
            () => true,
            () => false,
          ),
        preview,
      ),
      false,
    )
    assert.equal(sent, before + 1)

    for (const name of ['충전기', '안경', '수건', '카메라']) {
      await dialog.getByText(name, { exact: true }).waitFor()
    }
    await dialog.getByText('수량 확인', { exact: true }).waitFor()
    await button('안경 삭제').click()
  }

  async function applyRows(expected, cleared) {
    const applied = p.waitForResponse((r) => r.url().endsWith('/items/scan-confirm'))
    await button(expected.length === 1 ? '1종만 반영하기' : '2건 적용').click()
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

  async function reviewOnly() {
    const read = async () => (await p.request.get(path + '/me/items')).json()
    const original = await read()
    await button('사진으로 확인').waitFor()
    await p.getByText('가방별', { exact: true }).click()
    await button('사진으로 확인').click()
    await dialog.getByText(/카메라 권한/).waitFor()
    const camera = p.locator('input[aria-label="사진 촬영"]')
    assert.equal(await camera.getAttribute('capture'), 'environment')
    await p.context().grantPermissions(['camera'])
    await camera.dispatchEvent('cancel')
    await dialog.waitFor({ state: 'hidden' })
    await p.getByText('종류별', { exact: true }).click()
    await button('사진으로 확인').click()
    await camera.setInputFiles({
      name: 'bad.txt',
      mimeType: 'text/plain',
      buffer: Buffer.from('bad'),
    })
    await dialog.getByText(/JPEG 또는 PNG/).waitFor()
    await camera.setInputFiles({
      name: 'fake.png',
      mimeType: 'image/png',
      buffer: Buffer.from(photo, 'base64'),
    })
    await button('이 사진으로 짐 확인하기').waitFor()
    assert.equal(sent, 0)

    // 실패와 빈 결과만 브라우저에서 대체한다. 다음 분석은 실제 서버에 보낸다.
    for (const [reason, message] of [
      ['TIMEOUT', /사진을 분석하지 못했어요/],
      [null, /짐을 찾지 못했어요/],
    ]) {
      await p.route(
        '**/items/recognize',
        (route) =>
          route.fulfill({ json: { analysisId: null, rows: [], unavailableReason: reason } }),
        { times: 1 },
      )
      await button(reason ? '이 사진으로 짐 확인하기' : '다시 시도').click()
      await p.getByRole('alert').getByText(message).waitFor()
    }
    await p.keyboard.press('Escape')
    await button('닫기').click()
    await analyze()
    assert.equal(await dialog.getByRole('checkbox').count(), 0)
    await dialog.getByText('확인하지 않은 1종은 제외돼요').waitFor()
    await button('충전기 수정').click()
    await button('하나 늘리기').click()
    await button('수정 완료').click()
    await dialog.getByText('확인하지 않은 2종은 제외돼요').waitFor()
    await dialog.getByText('충전기 · 등록 1개').waitFor()
    await button('정보 입력').first().click()
    await button('1개 모두 체크').click()
    await button('충전기 수정').click()
    await button('하나 줄이기').click()
    await button('수정 완료').click()

    await button('수건 수정').click()
    await button('하나 줄이기').click()
    await p.getByLabel('인식 이름').fill('충전기')
    await button('수정 완료').click()
    await dialog.getByText('확인하지 않은 3종은 제외돼요').waitFor()
    await button('정보 입력').first().click()
    await p.getByRole('checkbox', { name: /충전기/ }).check()
    await button('수정 완료').click()
    await dialog.getByText('확인하지 않은 2종은 제외돼요').waitFor()
    await button('1종만 반영하기').waitFor()
    await button('닫기').click()
    await dialog.waitFor({ state: 'hidden' })
    assert.deepEqual(await read(), original)
    console.log('S30 사진 검토 통과')
  }

  if (mode === '--review') {
    await reviewOnly()
  } else {
    // 수건도 제외하고 기존 짐만 체크하면 확정을 유지한다.
    await analyze()
    await button('수건 삭제').click()
    await applyRows(['CHECKED'], false)

    await analyze()
    await button('1종만 반영하기').click()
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
  }
} finally {
  await browser.close()
}
