/**
 * 모의 시작 경로(`/beta/demo`)로 들어왔는지(#339, log 12/22 '여행방 실제·모의 분류').
 * 카카오 로그인을 다녀와도 남도록 탭 저장소에 둔다. 로그인을 취소하거나 실패해도 남기고, 방을 만들면 지운다.
 * 다시 시도한 모의 방이 실제 방 집계에 섞이지 않게 하려는 것이다. 흐름을 떠날 때 지울지는 결정 대기다(open.md).
 * 다른 탭이나 일반 주소로 처음 연 탭은 모의가 아니다.
 */
const DEMO_KEY = 'naneozim:beta-demo'

export function startDemo() {
  try {
    window.sessionStorage.setItem(DEMO_KEY, '1')
  } catch {
    // 탭 저장소를 막은 브라우저에서는 일반 방으로 만든다.
  }
}

export function inDemo(): boolean {
  try {
    return window.sessionStorage.getItem(DEMO_KEY) === '1'
  } catch {
    return false
  }
}

export function endDemo() {
  try {
    window.sessionStorage.removeItem(DEMO_KEY)
  } catch {
    // 지울 수 없으면 처음부터 저장되지 않았다.
  }
}
