// frontend에서 `node scripts/verify-analytics.mjs`로 실행한다. 서버를 따로 띄울 필요가 없다.
// MSW 화면과 가짜 수집 서버를 띄우고, Chrome이 PostHog 주소를 가짜 서버로만 찾게 해 실제로는 보내지 않는다(#343).
import assert from 'node:assert/strict'
import { execFileSync } from 'node:child_process'
import { mkdtempSync, readFileSync, rmSync } from 'node:fs'
import { createServer as createTlsServer } from 'node:https'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { chromium } from 'playwright-core'
import { createServer } from 'vite'
import { betaMetrics } from '../src/__tests__/betaMetrics.ts'

const PORT = Number(process.env.PORT ?? 15343)
const COLLECTOR = Number(process.env.COLLECTOR_PORT ?? 18344)
const KEY = 'phc_synthetic'
const HOST = 'us.i.posthog.com'
const ROOM = '/trips/tokyoTrip_42'
const OUTSIDE = new Set(['invite_view', 'login_start', 'login_result', 'feedback_saved'])

const dir = mkdtempSync(join(tmpdir(), 'naneozim-analytics-'))
const pem = (name) => join(dir, name)
execFileSync(
  'openssl',
  ['req', '-x509', '-newkey', 'rsa:2048', '-nodes', '-days', '1', '-subj', '/CN=' + HOST].concat([
    '-keyout',
    pem('key.pem'),
    '-out',
    pem('cert.pem'),
  ]),
  { stdio: 'ignore' },
)
const received = []
const collector = createTlsServer(
  { key: readFileSync(pem('key.pem')), cert: readFileSync(pem('cert.pem')) },
  async (req, res) => {
    let raw = ''
    for await (const chunk of req) raw += chunk
    received.push({ method: req.method, url: req.url, headers: req.headers, raw })
    res.writeHead(200, { 'Access-Control-Allow-Origin': '*' }).end('{}')
  },
)
rmSync(dir, { recursive: true })
let vite
let browser
try {
  await new Promise((resolve, reject) =>
    collector.once('error', reject).listen(COLLECTOR, '127.0.0.1', resolve),
  )
  vite = await createServer({
    mode: 'mock',
    logLevel: 'silent',
    server: { port: PORT, strictPort: true, host: '127.0.0.1', proxy: {} },
    plugins: [
      {
        name: 'synthetic-beta-key',
        configureServer: ({ middlewares }) =>
          void middlewares.use('/beta-key.txt', (_req, res) => res.end(KEY)),
      },
    ],
  })
  await vite.listen()
  browser = await chromium.launch({
    channel: 'chrome',
    args: [
      '--no-proxy-server',
      '--ignore-certificate-errors',
      `--host-resolver-rules=MAP ${HOST} 127.0.0.1:${COLLECTOR}, MAP * ~NOTFOUND, EXCLUDE 127.0.0.1`,
    ],
  })
  const context = await browser.newContext({
    baseURL: 'http://127.0.0.1:' + PORT,
    viewport: { width: 360, height: 800 },
  })
  // 보내지 않아야 할 쿠키를 미리 심어 둔다.
  await context.addCookies([
    { name: 'probe', value: 'secret', url: 'https://' + HOST, sameSite: 'None', secure: true },
  ])
  const p = await context.newPage()
  p.setDefaultTimeout(10000)
  // 가짜 여행의 출발일(12/21) 전으로 맞춰 재배정을 볼 수 있게 한다.
  await p.clock.install({ time: '2026-12-10T10:00:00+09:00' })
  let api = 0
  const outside = new Set()
  context.on('request', (r) => {
    const url = new URL(r.url())
    if (url.pathname.startsWith('/api/')) api++
    if (url.protocol.startsWith('http') && url.hostname !== '127.0.0.1') outside.add(url.hostname)
  })

  const button = (name) => p.getByRole('button', { name, exact: true })
  const sending = p.getByRole('switch', { name: '이용 기록 전송' })
  const names = () => received.map(({ raw }) => JSON.parse(raw).event)
  const quiet = () => new Promise((resolve) => setTimeout(resolve, 700))
  /** 기다리는 사건만큼만 왔는지 본다. 늦게 온 중복도 잡으려고 잠시 더 기다린다. */
  async function expectNew(from, expected) {
    for (let i = 0; i < 100 && received.length < from + expected.length; i++)
      await new Promise((resolve) => setTimeout(resolve, 100))
    await quiet()
    assert.deepEqual(names().slice(from), expected)
  }
  async function step(expected, act) {
    const from = received.length
    await act()
    await expectNew(from, expected)
  }
  const checkClothes = async () => {
    await p.goto(ROOM + '/my-items')
    await p.getByRole('checkbox', { name: '옷', exact: true }).press('Space')
  }
  const poll = () => p.clock.runFor(11000)
  const feedback = async () => {
    await p.goto('/feedback')
    await p.getByText('오류', { exact: true }).click()
    await p.getByRole('textbox').fill('비밀여권이 안 보여요')
    await button('보내기').click()
    await p.waitForURL((url) => url.pathname !== '/feedback')
  }
  async function silent(label) {
    const before = api
    await step([], async () => {
      await checkClothes()
      await p.goto(ROOM + '/expenses')
      await p.getByRole('button', { name: '지출 추가' }).waitFor()
      await feedback()
    })
    assert.ok(api > before)
    console.log(`${label}: 우리 API ${api - before}건, 분석 도구 0건`)
  }
  const chooseBattery = async () => {
    await p.goto(ROOM + '/my-items/new')
    const name = p.getByLabel('무엇을 챙기나요?')
    await name.fill('비밀배터리')
    await name.blur()
    await button('허용하기').click()
    await button('비슷한 품목 찾기').click()
    await button('이 품목으로 확인').click()
  }

  await silent('동의 전')
  await step([], async () => {
    await p.goto('/account/usage')
    await button('동의하기').click()
    await sending.waitFor()
  })

  await step(['item_checked'], async () => {
    await checkClothes()
    await poll()
  })
  await step(['match_requested', 'match_chosen'], chooseBattery)
  await step(
    ['match_requested', 'match_chosen', 'item_added', 'match_saved', 'suggestion_requested'],
    async () => {
      await chooseBattery()
      await p.clock.runFor(30000)
      await button('추가').click()
      await button('기내로 변경').click()
      await button('잘 모르겠어요').click()
      await p.waitForURL('**/my-items')
    },
  )
  await step(['item_added'], async () => {
    await p.goto(ROOM + '/shared-items/new')
    await p.getByLabel('무엇을 가져가나요?').fill('비밀소품')
    await button('공용 짐 추가').click()
    await p.waitForURL('**' + ROOM)
  })
  await step(['item_edited'], async () => {
    await p.goto(ROOM + '/shared-items/4')
    await p.getByLabel('무엇을 가져가나요?').fill('비밀소품')
    await button('저장하기').click()
    await p.waitForURL('**' + ROOM)
  })
  await step(['item_deleted'], async () => {
    await p.goto(ROOM + '/shared-items/4')
    await button('공용 짐 삭제').click()
    await button('지우기').click()
    await p.waitForURL('**' + ROOM)
  })
  await step(['photo_applied'], async () => {
    await p.goto(ROOM + '/my-items')
    const photo = await p.evaluate(() => document.createElement('canvas').toDataURL().split(',')[1])
    await button('사진으로 확인').click()
    await button('허용하기').click()
    await p.locator('input[aria-label="갤러리"]').setInputFiles({
      name: '비밀사진.png',
      mimeType: 'image/png',
      buffer: Buffer.from(photo, 'base64'),
    })
    await button('이 사진으로 짐 확인하기').click()
    await button('1종만 반영하기').click()
    await p.getByText('체크 완료').first().waitFor()
  })
  await step(['distribution_ready', 'distribution_preview'], async () => {
    await p.goto('/trips/autoTrip_271')
    await button('자동 분배하기').click()
    await button('이대로 나누기').waitFor()
    await poll()
  })
  await step(['distribution_applied'], async () => {
    await button('이대로 나누기').click()
    await button('여행방으로 돌아가기').click()
    await poll()
  })
  await step(['reassigned'], async () => {
    await p.getByRole('button', { name: '멀티탭 가져갈 사람 바꾸기, 지금 나' }).click()
    await p.getByRole('dialog').locator('label', { hasText: '하람' }).click()
    await button('확인').click()
    await p.getByRole('dialog').waitFor({ state: 'hidden' })
  })
  await step(['settlement_view'], async () => {
    await p.goto(ROOM + '/expenses')
    await poll()
  })
  await step(['feedback_saved'], feedback)
  await step(['invite_view', 'join_saved', 'suggestion_shown'], async () => {
    await p.goto('/invites/secretToken')
    await p.getByText('도쿄').first().waitFor()
    await p.goto('/invites/secretToken/name')
    await p.getByRole('textbox').fill('비밀이름')
    await button('참여 완료').click()
    await p.waitForURL('**' + ROOM)
  })

  for (const label of ['철회', '로그아웃']) {
    await p.goto('/account/usage')
    await button('동의하기').or(sending).waitFor()
    if (!(await sending.isVisible())) await button('동의하기').click()
    await sending.waitFor()
    if (label === '철회') {
      await sending.click()
      await button('동의하기').waitFor()
    } else {
      await p.goto('/account')
      await button('로그아웃').click()
      await p.waitForURL((url) => url.pathname !== '/account')
    }
    await silent(label + ' 뒤')
  }

  // 두 탭에서 따로 동의한 뒤 한 탭에서 로그인을 끝낸다(#686). 저장소와 알림은 Chrome의 것을 그대로 쓴다.
  const single = received.length
  let tabRequests = 0
  async function agreeTab(target) {
    const tab = await target.newPage()
    tab.setDefaultTimeout(15000)
    tab.sent = 0
    tab.on('request', (r) => {
      if (new URL(r.url()).hostname !== HOST) return
      tab.sent++
      tabRequests++
    })
    await tab.goto('/account/usage')
    await tab.getByRole('button', { name: '동의하기', exact: true }).click()
    await tab.getByRole('switch', { name: '이용 기록 전송' }).waitFor()
    // 저장이 막히면 새로고침할 때 동의가 사라지므로 화면 안에서 옮긴다.
    await tab.evaluate(async (path) => {
      const { default: router } = await import('/src/router/index.ts')
      await router.push(path)
    }, ROOM + '/my-items')
    return tab
  }
  /** 이 탭에서 옷을 체크해 저장하고 분석 요청이 정한 수만 나가는지 본다. */
  async function tabSends(tab, count, label) {
    const before = tab.sent
    const saved = tab.waitForResponse((r) => r.url().endsWith('/check') && r.ok())
    await tab.getByRole('checkbox', { name: '옷', exact: true }).press('Space')
    await saved
    await quiet()
    assert.equal(tab.sent - before, count, label)
  }
  async function logOut(tab) {
    await tab.goto('/account')
    await tab.getByRole('button', { name: '로그아웃', exact: true }).click()
    await tab.waitForURL((url) => url.pathname !== '/account')
  }
  async function withdraw(tab) {
    await tab.goto('/account/withdraw')
    await tab.getByText('되돌릴 수 없다는 것을 확인했어요').click()
    await tab.getByRole('button', { name: '탈퇴하기', exact: true }).click()
    await tab.getByText('탈퇴했어요').first().waitFor()
  }
  const lifecycle = (state) => async (tab) => {
    const cdp = await tab.context().newCDPSession(tab)
    await cdp.send('Page.setWebLifecycleState', { state })
  }
  /** 분석이 쓰는 값만 막는다. 모두 막으면 가짜 응답(MSW)도 뜨지 않는다. */
  const blockStorage = () => {
    for (const name of ['getItem', 'setItem', 'removeItem']) {
      const original = Storage.prototype[name]
      Storage.prototype[name] = function (key, ...rest) {
        if (key.startsWith('beta-')) throw new DOMException('막힘', 'SecurityError')
        return original.call(this, key, ...rest)
      }
    }
  }
  await Promise.all(
    [
      { label: '로그아웃' },
      { label: '탈퇴', end: withdraw },
      { label: '멈춘 탭', leave: lifecycle('frozen'), comeBack: lifecycle('active') },
      {
        label: '다른 주소에 갔다가 돌아온 탭',
        leave: (tab) => tab.goto('about:blank'),
        comeBack: (tab) => tab.goBack(),
      },
      { label: '저장이 막힌 브라우저', init: blockStorage },
    ].map(async ({ label, end = logOut, init, leave, comeBack }) => {
      const target = await browser.newContext({ baseURL: 'http://127.0.0.1:' + PORT })
      if (init) await target.addInitScript(init)
      const mine = await agreeTab(target)
      const other = await agreeTab(target)
      await tabSends(other, 1, label + ': 로그아웃 전')
      await leave?.(other)
      await end(mine)
      await comeBack?.(other)
      await tabSends(other, 0, label + ': 다른 탭')
      await tabSends(await agreeTab(target), 1, label + ': 새로 동의한 탭')
      await tabSends(other, 0, label + ': 새 동의 뒤 다른 탭')
      await target.close()
      console.log(`두 탭 · ${label}: 다른 탭 0건, 새로 동의한 탭 1건`)
    }),
  )
  assert.equal(received.length - single, tabRequests)

  assert.deepEqual([...outside], [HOST])
  const sent = received.slice(0, single).map(({ raw }) => JSON.parse(raw))
  assert.equal(new Set(sent.map((e) => e.properties.distinct_id)).size, 1)
  for (const { method, url, headers, raw } of received) {
    assert.deepEqual([method, url], ['POST', '/i/v0/e/'])
    // MSW 워커가 요청을 다시 보내며 Referer에 사이트 주소만 붙인다. 경로는 없어야 하고, 운영에는 워커가 없다.
    assert.equal(headers.cookie, undefined)
    assert.ok([undefined, `http://127.0.0.1:${PORT}/`].includes(headers.referer))
    const all = decodeURIComponent(raw + JSON.stringify(headers))
    assert.doesNotMatch(all, /비밀|secret|tokyoTrip|autoTrip|시온|하람|옷|\/trips|\/invites/)
    const { api_key, event, properties, ...rest } = JSON.parse(raw)
    const { durationSeconds, checkedCount, distinct_id, betaCohort, ...common } = properties
    assert.deepEqual([api_key, rest], [KEY, {}])
    assert.deepEqual(common, { version: 'dev', $ip: null, $process_person_profile: false })
    // 가짜 응답의 방은 모두 실제 방이다. 방과 관계없는 사건에는 분류가 없다(#707).
    assert.equal(betaCohort, OUTSIDE.has(event) ? undefined : 'REAL', event)
    assert.match(distinct_id, /^[a-f0-9-]{36}$/)
    assert.equal(durationSeconds !== undefined, event === 'item_added')
    assert.equal(checkedCount !== undefined, event === 'photo_applied')
  }
  const { averageSeconds, ...rates } = betaMetrics(sent, 'REAL')
  // 두 건 중 하나만 30초를 더 썼다. 화면을 다루는 실제 시간이 조금 더해진다.
  assert.ok(averageSeconds >= 15 && averageSeconds < 30, String(averageSeconds))
  assert.deepEqual(rates, {
    candidateSaveRate: 50,
    checkedPerPhoto: 1,
    editedPer100: 50,
    deletedPer100: 50,
  })
  const counts = {}
  for (const name of names().slice(0, single)) counts[name] = (counts[name] ?? 0) + 1
  console.log('사건별 건수', counts)
  console.log('집계', { averageSeconds, ...rates })
  console.log('보낸 헤더', Object.keys(received[0].headers).join(', '))
  console.log('이용 분석 송신 확인 통과')
} finally {
  await browser?.close()
  await vite?.close()
  collector.close()
}
