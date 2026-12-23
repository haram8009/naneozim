import assert from 'node:assert/strict'
import { chromium } from 'playwright-core'

const room = process.argv[2]
assert.match(room ?? '', /^t[0-9]+$/, 'QA 43801 / 1 여행방 ID를 입력하세요.')
const browser = await chromium.launch({ channel: 'chrome' })
try {
  const p = await browser.newPage({
    viewport: { width: 360, height: 800 },
    baseURL: 'http://127.0.0.1:15159',
  })
  p.setDefaultTimeout(12000)
  const path = '/api/trips/' + room
  const button = (name) => p.getByRole('button', { name, exact: true })
  const name = p.getByLabel('무엇을 챙기나요?')
  const weight = p.getByLabel('무게 (1개) g')
  const sent = []
  p.on('request', (r) => {
    if (r.url().endsWith('/item-analyses')) sent.push(r.postDataJSON().rows[0].name)
  })
  const login = await p.request.get('/api/auth/kakao/login', { maxRedirects: 0 })
  const state = new URL(login.headers().location).searchParams.get('state')
  const callback = await p.request.get('/api/auth/kakao/callback', {
    params: { code: '43801', state },
    maxRedirects: 0,
  })
  assert.ok(callback.status() >= 300 && callback.status() < 400)
  const form = '/trips/' + room + '/my-items/new'
  await p.goto(form)
  await name.waitFor()
  const token = (await p.context().cookies()).find((c) => c.name === 'XSRF-TOKEN')
  const baggage = await p.request.put(path + '/me/baggage', {
    headers: { 'X-XSRF-TOKEN': decodeURIComponent(token.value) },
    data: { noFlight: false, cabinAllowanceG: 7000, checkedAllowanceG: 20000 },
  })
  assert.equal(baggage.status(), 200)
  await p.reload()
  await name.fill('   ')
  await name.press('Tab')
  assert.ok(await button('추가').isDisabled())

  // 사진용 가짜 응답은 이름 분석 형식과 달라 검증에 실패해야 한다.
  const unknown = '여행용 팩 20000mAh'
  const prefs = await (await p.request.get('/api/me/ai-preferences')).json()
  assert.equal(prefs.available.text, true)
  async function failedAnalysis(action) {
    const response = p.waitForResponse((r) => r.url().endsWith('/item-analyses'))
    await action()
    const { rows } = await (await response).json()
    assert.equal(rows[0].status, 'FAILED')
    await button('다시 시도').waitFor()
  }
  await failedAnalysis(async () => {
    await name.fill(unknown)
    await name.press('Tab')
    if (!prefs.textEnabled) {
      await button('허용하기').waitFor()
      assert.deepEqual(sent, [])
      await button('허용하기').click()
    }
  })
  assert.equal(await weight.inputValue(), '')
  await weight.fill('317')
  await failedAnalysis(() => button('다시 시도').click())
  assert.equal(await weight.inputValue(), '317')
  const created = p.waitForResponse(
    (r) => r.url().endsWith(path + '/items') && r.request().method() === 'POST',
  )
  await button('미확인으로 저장').click()
  const item = await (await created).json()
  assert.equal(item.name, unknown)
  assert.equal(item.weightG, 317)
  assert.equal(item.weightEstimated, false)

  await p.waitForURL('/trips/' + room + '/my-items')
  await p.goto(form)
  const analysis = p.waitForResponse((r) => r.url().endsWith('/item-analyses'))
  await name.fill('보조배터리')
  await name.press('Enter')
  await name.press('Tab')
  const { rows } = await (await analysis).json()
  assert.equal(rows[0].weightSource, 'CATALOG')
  await p.getByText('합계 200 g').waitFor()
  assert.equal(await weight.inputValue(), '200')
  await button('하나 늘리기').click()
  await p.getByText('합계 400 g').waitFor()
  await p.getByText('위탁 (넣을 수 없음)').waitFor()
  assert.deepEqual(sent, [unknown, unknown, '보조배터리'])
  console.log('S24 이름 자동 분석 통과')
} finally {
  await browser.close()
}
