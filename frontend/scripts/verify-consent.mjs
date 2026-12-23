// backend/README.md의 packing-scenarios를 새로 띄우고 frontend에서 실행한다.
// node scripts/verify-consent.mjs <QA 44701 / 1 여행방 ID>
import assert from 'node:assert/strict'
import { chromium } from 'playwright-core'

const room = process.argv[2]
assert.match(room ?? '', /^t[0-9]+$/, 'QA 44701 / 1 여행방 ID를 입력하세요.')
const browser = await chromium.launch({ channel: 'chrome' })
try {
  const p = await browser.newPage({
    viewport: { width: 360, height: 800 },
    baseURL: 'http://127.0.0.1:15159',
  })
  p.setDefaultTimeout(12000)
  const button = (name) => p.getByRole('button', { name, exact: true })
  const mine = '/trips/' + room + '/my-items'
  const preferences = '/api/me/ai-preferences'
  const calls = []
  p.on('request', (r) => {
    if (/\/(item-analyses|items\/recognize)$/.test(r.url())) calls.push(r.url())
  })
  const login = await p.request.get('/api/auth/kakao/login', { maxRedirects: 0 })
  const state = new URL(login.headers().location).searchParams.get('state')
  await p.request.get('/api/auth/kakao/callback', {
    params: { code: '44701', state },
    maxRedirects: 0,
  })

  async function verify(text, photo) {
    const response = await p.request.get(preferences)
    assert.equal(response.status(), 200)
    const { textEnabled, photoAcknowledged, available } = await response.json()
    assert.deepEqual(available, { text: true, photo: true })
    assert.deepEqual([textEnabled, photoAcknowledged], [text, photo])
  }
  async function change(control, text, photo) {
    await control.waitFor()
    const [saved] = await Promise.all([
      p.waitForResponse((r) => r.url().endsWith(preferences) && r.request().method() === 'PATCH'),
      control.click(),
    ])
    assert.equal(saved.status(), 200)
    await verify(text, photo)
  }
  await verify(null, null)
  await p.goto(mine + '/new')
  const name = p.getByLabel('무엇을 챙기나요?')
  await name.fill('합성여행소품')
  await name.blur()
  await change(button('허용 안 함'), false, null)
  await button('직접 등록하기').waitFor()

  await p.goto(mine)
  await button('사진으로 확인').click()
  await p.getByText(/카메라 권한이 없으면/).waitFor()
  async function choose(label) {
    const [chooser] = await Promise.all([p.waitForEvent('filechooser'), button(label).click()])
    return chooser
  }
  const camera = await choose('사진 촬영')
  assert.equal(await camera.element().getAttribute('capture'), 'environment')
  await camera.setFiles({ name: 'bad.gif', mimeType: 'image/gif', buffer: Buffer.from('gif') })
  await p.getByText(/JPEG 또는 PNG/).waitFor()
  const photo = await p.evaluate(() => document.createElement('canvas').toDataURL().split(',')[1])
  await (
    await choose('갤러리에서 선택')
  ).setFiles({
    name: 'fake.png',
    mimeType: 'image/png',
    buffer: Buffer.from(photo, 'base64'),
  })
  await change(button('사진 보내기 허용'), false, true)
  await button('이 사진 분석하기').waitFor()
  await button('취소').click()
  await p.getByRole('dialog').waitFor({ state: 'hidden' })
  assert.deepEqual(calls, [])

  await p.goto('/account/ai')
  await change(p.getByRole('switch', { name: '물품명 자동 분석' }), true, true)
  await change(p.getByRole('switch', { name: '사진으로 짐 확인' }), true, false)
  await p.reload()
  await p.getByRole('switch', { name: '물품명 자동 분석', checked: true }).waitFor()
  await p.getByRole('switch', { name: '사진으로 짐 확인', checked: false }).waitFor()
  if (process.env.S23_SCREENSHOT) await p.screenshot({ path: process.env.S23_SCREENSHOT })
  console.log('S23 채널별 전송 설정 확인 통과')
} finally {
  await browser.close()
}
