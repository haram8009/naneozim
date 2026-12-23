/** 라우터를 거치지 않고 주소를 새로 연다. 앱이 처음부터 다시 뜬다. */
export function openPage(href: string) {
  window.location.assign(href)
}
