import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { test } from 'node:test'
import vm from 'node:vm'

// Google에 연결하지 않고 생성된 항목과 이동 대상을 기록한다.
function setup(shared = false) {
  const forms = [], tabs = {}, files = [], state = new Map()
  function item() {
    return {
      setTitle(value) { this.title = value; return this },
      setRequired(value) { this.required = value; return this },
      setChoiceValues(values) { this.values = values; return this },
      setChoices(values) { this.routes = values; return this },
      createChoice(label, target) { return { label, target } },
      setBounds() { return this },
      setLabels() { return this },
    }
  }
  function file(title) {
    files.push(title)
    const id = String(files.length)
    return { getId: () => id }
  }
  const context = {
    PropertiesService: { getScriptProperties: () => ({
      getProperty: key => state.get(key), setProperty: (key, value) => state.set(key, value),
    }) },
    LockService: { getScriptLock: () => ({ waitLock() {}, releaseLock() {} }) },
    DriveApp: { Access: { PRIVATE: 'private' }, getFileById: () => ({
      getSharingAccess: () => shared === 'domain' ? 'domain' : 'private',
      getEditors: () => shared === 'editor' ? ['extra'] : [],
      getViewers: () => shared === 'viewer' ? ['extra'] : [],
    }) },
    FormApp: { openById: id => forms.find(form => form.getId() === id), create(title, published) {
      const items = []
      const add = () => { const entry = item(); items.push(entry); return entry }
      const form = {
        ...file(title), title, published, items,
        isPublished() { return this.published },
        collectsEmail() { return this.email },
        isPublishingSummary() { return this.summary },
        setCollectEmail(value) { this.email = value; return this },
        setPublishingSummary(value) { this.summary = value; return this },
        setDescription(value) { this.description = value; return this },
        addPageBreakItem: add, addMultipleChoiceItem: add, addCheckboxItem: add,
        addScaleItem: add, addTextItem: add,
      }
      forms.push(form)
      return form
    } },
    SpreadsheetApp: { openById: id => {
      assert.equal(id, state.get('workbook'))
      return { getSheets: () => Object.keys(tabs).map(name => ({ getName: () => name })) }
    }, create(title) {
      function sheet(name) {
        tabs[name] = []
        return {
          setName(next) { tabs[next] = tabs[name]; delete tabs[name]; name = next; return this },
          appendRow(row) { tabs[name].push([...row]); return this },
          setFrozenRows() { return this },
        }
      }
      const first = sheet('default')
      return { ...file(title), getSheets: () => [first], insertSheet: sheet }
    } },
  }
  vm.runInNewContext(readFileSync(new URL('../beta-survey.gs', import.meta.url), 'utf8'), context)
  return { run: context.createBetaSurvey, verify: context.verifyBetaSurvey, forms, tabs, files,
    share: () => { shared = 'editor' }, state }
}

test('저장된 파일만 다시 확인하고 누락·중복 ID와 공유 변경을 거부한다', () => {
  const { run, verify, files, share, state } = setup()
  assert.throws(verify, /파일/)
  run()
  verify()
  verify()
  assert.equal(files.length, 3)
  const demo = state.get('demo')
  state.set('demo', state.get('real'))
  assert.throws(verify, /파일/)
  state.set('demo', demo)
  share()
  assert.throws(verify, /권한/)
})

test('생성 후 바뀐 설문 공개·이메일·요약 설정과 누락된 탭을 감지한다', () => {
  const { run, verify, forms, tabs } = setup()
  run()
  for (const form of forms) {
    for (const field of ['published', 'email', 'summary']) {
      form[field] = true
      assert.throws(verify, /설문/)
      form[field] = false
    }
  }
  delete tabs.Interview
  assert.throws(verify, /탭/)
})

test('실제·모의 설문은 비공개이고 역할과 기능에 따라 이동한다', () => {
  const { run, forms } = setup()
  run()
  assert.equal(forms.length, 2)
  for (const [i, form] of forms.entries()) {
    assert.match(form.title, i ? /모의/ : /실제/)
    assert.deepEqual([form.published, form.email, form.summary], [false, false, false])
    assert.equal(form.items[1].required, false)
    const routes = form.items.filter(entry => entry.routes)
    assert.equal(routes.length, i ? 2 : 4)
    const targets = entry => Array.from(entry.routes, choice => choice.target.title)
    assert.deepEqual(targets(routes.at(-2)), ['추천 사용 경험', '자동 분배 사용 여부'])
    assert.deepEqual(targets(routes.at(-1)), ['자동 분배 경험', '마지막 의견'])
    if (!i) {
      assert.deepEqual(targets(routes[0]), ['방장의 여행 준비', '동행자의 여행 준비'])
      assert.deepEqual([...new Set(targets(routes[1]))], ['실제 여행을 돌아봐요'])
    }
    for (const entry of routes) {
      for (const { target } of entry.routes) assert.ok(form.items.indexOf(target) > form.items.indexOf(entry))
    }
    assert.equal(form.items.some(entry => entry.title.includes('초대')), i === 0)
  }
})

test('운영표 8개 탭에 연락처나 원문 없이 중복 신고 원본 ID를 모두 보존한다', () => {
  const { run, tabs, files } = setup()
  run()
  assert.deepEqual(Object.keys(tabs), ['Dashboard','Groups','Feedback','Survey_Real','Survey_Demo','Interview','Insights','Weekly'])
  assert.doesNotMatch(JSON.stringify(tabs), /연락처|이메일|원문/)
  assert.deepEqual(tabs.Feedback.slice(1).map(row => row.slice(0, 2)), [['F21','F21'],['F22','F21']])
  assert.throws(run, /이미/)
  assert.equal(files.length, 3)
})

for (const access of ['domain', 'editor', 'viewer']) {
  test(`공유 권한(${access})이 있으면 설문과 행을 채우기 전에 중단한다`, () => {
    const { run, forms, tabs } = setup(access)
    assert.throws(run, /권한/)
    assert.ok(forms.every(form => !form.items.length))
    assert.ok(Object.values(tabs).every(rows => !rows.length))
  })
}
