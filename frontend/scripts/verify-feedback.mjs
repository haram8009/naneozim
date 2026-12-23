import assert from 'node:assert/strict'
import { chromium } from 'playwright-core'

// backend/README.md의 packing-scenarios 서버와 Vite를 띄운 뒤 실행한다.
const browser = await chromium.launch({ channel: 'chrome' })
try {
  const page = await browser.newPage({
    baseURL: 'http://127.0.0.1:15159',
    viewport: { width: 360, height: 800 },
  })
  page.setDefaultTimeout(15000)
  const login = await page.request.get('/api/auth/kakao/login', { maxRedirects: 0 })
  const state = new URL(login.headers().location).searchParams.get('state')
  assert.ok(state)
  await page.request.get('/api/auth/kakao/callback', {
    params: { code: '34001', state },
    maxRedirects: 0,
  })

  const attempts = []
  const message = '합성 테스트 의견'
  const field = page.getByRole('textbox')
  const button = (name) => page.getByRole('button', { name, exact: true })
  await page.route('**/api/feedback', async (route) => {
    const req = route.request()
    const response = await route.fetch({ maxRedirects: 0 })
    attempts.push({
      key: req.headers()['idempotency-key'],
      body: req.postDataJSON(),
      status: response.status(),
      id: (await response.json()).id,
    })
    // 서버가 저장한 뒤 첫 응답만 끊는다. 두 번째 요청도 실제 서버에 보낸다.
    if (attempts.length === 1) await route.abort('failed')
    else await route.fulfill({ response })
  })
  await page.goto('/feedback?source=synthetic-private-marker')
  await page.getByText('오류', { exact: true }).click()
  await field.fill(message)
  await button('보내기').click()
  await button('다시 보내기').waitFor()
  assert.equal(await field.inputValue(), message)
  assert.equal(attempts.length, 1)
  await page.reload()
  await field.waitFor()
  assert.equal(await field.inputValue(), message)
  await button('보내기').click()
  await page.waitForURL((url) => url.pathname !== '/feedback')
  assert.equal(attempts.length, 2)
  const [first, retry] = attempts
  assert.ok(first.key)
  assert.equal(first.status, 201)
  assert.ok(first.id > 0)
  assert.ok(first.body.version)
  assert.deepEqual(first.body, {
    category: 'BUG',
    text: message,
    screen: 'feedback',
    version: first.body.version,
  })
  assert.deepEqual(retry, { ...first, status: 200 })
  await page.goto('/feedback')
  await field.waitFor()
  assert.equal(await field.inputValue(), '')
  assert.ok(await button('보내기').isDisabled())
  console.log('의견 응답 유실 후 재전송 및 초안 초기화 통과')
} finally {
  await browser.close()
}
