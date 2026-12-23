// 독립 Google Apps Script 프로젝트에서 실행한다. 공유·게시·응답 연결은 하지 않는다.
function createBetaSurvey() {
  const lock = LockService.getScriptLock()
  lock.waitLock(10000)
  try {
    const state = PropertiesService.getScriptProperties()
    if (state.getProperty('surveyStarted')) throw Error('이미 시작한 프로젝트입니다. 기존 파일을 확인하세요.')
    state.setProperty('surveyStarted', 'yes')
    function privateFile(key, resource) {
      state.setProperty(key, resource.getId())
      checkPrivateFile(resource.getId())
      return resource
    }

    const book = privateFile('workbook', SpreadsheetApp.create('[합성 검증] 나너짐 베타 운영표'))
    const headers = {
      Dashboard: ['기준일', '구분', '그룹 수', '신고 수', '대표 건수', 'P0 건수', '설문 수'],
      Groups: ['그룹 코드', '구분', '회차', '동행자 수', '직접 행동 수', '방장 부담', '판정'],
      Feedback: ['의견 ID', '대표 ID', '분류', '검토 요약', '심각도 제안', '상태', '담당', '버전', '승인 이슈 링크'],
      Survey_Real: ['그룹 코드(선택)', '역할', '이해', '탐색', '편의', '재사용', '검토 요약'],
      Survey_Demo: ['그룹 코드(선택)', '역할', '이해', '탐색', '편의', '재사용', '검토 요약'],
      Interview: ['사례 코드', '참여 유형', '검토 요약', '정리일'],
      Insights: ['대표 ID', '근거', '개선 가설', '검증 결과'],
      Weekly: ['주차', '구분', '완료', '미해결', '다음 검증'],
    }
    Object.entries(headers).forEach(([name, row], index) => {
      const tab = index ? book.insertSheet(name) : book.getSheets()[0].setName(name)
      tab.appendRow(row).setFrozenRows(1)
      if (name === 'Feedback') {
        tab.appendRow(['F21', 'F21', 'BUG', '공용 목록에서 다른 사람의 비공개 짐이 보임', 'P0', '검토 전'])
        tab.appendRow(['F22', 'F21', 'BUG', '공용 목록에 동행자 비공개 짐 노출', 'P0', '중복'])
      }
    })
    buildSurvey(privateFile('real', FormApp.create('[검증] 나너짐 실제팀', false)), true)
    buildSurvey(privateFile('demo', FormApp.create('[검증] 나너짐 모의팀', false)), false)
  } finally {
    lock.releaseLock()
  }
}

function checkPrivateFile(id) {
  const file = DriveApp.getFileById(id)
  if (file.getSharingAccess() !== DriveApp.Access.PRIVATE ||
      file.getEditors().length || file.getViewers().length) {
    throw Error('공유 권한을 확인하세요. 소유자 전용 파일이 필요합니다.')
  }
}

// 생성 후 추가 운영자를 지정하기 전에 실행한다. 응답과 셀 값은 읽지 않는다.
function verifyBetaSurvey() {
  const state = PropertiesService.getScriptProperties()
  const ids = ['workbook', 'real', 'demo'].map(key => state.getProperty(key))
  if (ids.some(id => !id) || new Set(ids).size !== 3) throw Error('파일 ID 세 개를 확인하세요.')
  ids.forEach(checkPrivateFile)
  const tabs = SpreadsheetApp.openById(ids[0]).getSheets().map(sheet => sheet.getName())
  const expected = ['Dashboard', 'Groups', 'Feedback', 'Survey_Real', 'Survey_Demo', 'Interview', 'Insights', 'Weekly']
  if (tabs.length !== expected.length || !expected.every(name => tabs.includes(name))) {
    throw Error('운영표 탭 8개의 이름을 확인하세요.')
  }
  for (const id of ids.slice(1)) {
    const form = FormApp.openById(id)
    if (form.isPublished() || form.collectsEmail() || form.isPublishingSummary()) {
      throw Error('설문 게시, 이메일 수집, 응답 요약 공개를 모두 꺼 주세요.')
    }
  }
  console.log('파일 3개 공유 권한, 운영표 탭 8개, 설문 2개 공개·수집 설정 확인 완료')
}

function buildSurvey(form, real) {
  form.setCollectEmail(false).setPublishingSummary(false)
    .setDescription('개인 짐 이름, 금액, 연락처는 적지 마세요. 그룹 코드를 쓰면 그룹별로 함께 분석해요.')
  const page = title => form.addPageBreakItem().setTitle(title)
  const text = title => form.addTextItem().setTitle(title).setRequired(false)
  const single = title => form.addMultipleChoiceItem().setTitle(title).setRequired(true)
  const scale = title => form.addScaleItem().setTitle(title).setBounds(1, 5)
    .setLabels('전혀 그렇지 않아요', '매우 그래요').setRequired(true)
  function branch(question, yes, no) {
    question.setChoices([question.createChoice('예', yes), question.createChoice('아니요', no)])
  }

  const role = single('어떤 역할로 참여했나요?')
  text('그룹 코드 (선택)')
  scale('처음 사용법을 이해하기 쉬웠나요?')
  scale('원하는 기능을 찾기 쉬웠나요?')
  scale('전체적으로 편했나요?')
  form.addCheckboxItem().setTitle('사용한 기능을 모두 골라 주세요. 없으면 없음만 골라 주세요.')
    .setChoiceValues(['추천', '품목 찾기', '직접 분배', '자동 분배', '수하물', '경비·정산', '없음']).setRequired(true)

  if (real) {
    const host = page('방장의 여행 준비')
    for (const title of ['초대한 인원은 몇 명인가요?', '참여한 동행자는 몇 명인가요?',
      '직접 짐을 추가·수정하거나 맡거나 체크한 동행자는 몇 명인가요?']) text(title)
    const burden = single('준비 부담이 어떻게 달라졌나요?')
    const member = page('동행자의 여행 준비')
    text('원하지 않은 배정이 있었나요? 수정할 수 있었나요?')
    const common = page('실제 여행을 돌아봐요')
    role.setChoices([role.createChoice('방장', host), role.createChoice('동행자', member)])
    burden.setChoices(['감소', '동일', '증가', '판단 어려움'].map(label => burden.createChoice(label, common)))
    text('이전에는 어떻게 준비했나요?')
    text('단톡방에서 다시 확인한 일이 있었나요?')
    text('빠뜨리거나 중복된 짐이 있었나요?')
  } else {
    role.setChoiceValues(['방장', '동행자'])
    page('모의 여행을 돌아봐요')
    text('완료하지 못한 과제는 무엇인가요?')
    text('어느 단계에서 도움을 받았나요?')
    text('이해하기 어려운 용어가 있었나요?')
  }
  const usedRecommendation = single('추천을 사용했나요?')
  const recommendation = page('추천 사용 경험')
  for (const title of ['추천을 보고 새로 챙긴 짐이 있었나요?', '끝까지 유지했나요?']) {
    single(title).setChoiceValues(['예', '아니요', '기억나지 않음'])
  }
  const allocation = page('자동 분배 사용 여부')
  branch(usedRecommendation, recommendation, allocation)
  const tried = single('자동 분배를 찾거나 사용해 보셨나요?')
  const detail = page('자동 분배 경험')
  single('자동 분배를 어디까지 사용했나요?')
    .setChoiceValues(['찾지 못함', '실행 조건에 막힘', '미리보기만', '그대로 적용', '적용 후 변경'])
  text('그렇게 한 이유는 무엇인가요?')
  const closing = page('마지막 의견')
  branch(tried, detail, closing)
  text('가장 유용했던 기능은 무엇인가요?')
  text('먼저 개선할 한 가지는 무엇인가요?')
  text('오류를 겪었나요?')
  scale('다음 여행에서 다시 쓰고 싶나요?')
}
