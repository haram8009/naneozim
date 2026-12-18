// 초대 링크(/invites/{token})의 링크 미리보기 카드에 목적지와 날짜를 채운다(#218, log 12/18).
// 프론트 컨테이너 Nginx의 njs 모듈이다(nginx.conf). 미리보기 봇은 JavaScript를 실행하지 않아 Vue가 아닌 여기서 채운다.
// 로그인 없이 열리는 GET /api/invites/{token}의 목적지·날짜만 쓴다. 실패하면 index.html 그대로(기본 카드)다.
import fs from 'fs'

const INDEX_HTML = '/usr/share/nginx/html/index.html'
const PREVIEW_API = 'http://backend:8080/api/invites/'
const DESCRIPTION = '나눠, 짐!에서 함께 짐을 준비해요'

function escapeHtml(text) {
  return text
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#39;')
}

// src/utils/format.ts의 formatTripDates와 같은 형식('12월 3일 – 6일'). 공유 창 문구와 맞춘다.
// njs 기본 엔진은 구조 분해를 읽지 못해 인덱스로 꺼낸다
function formatTripDates(startDate, endDate) {
  const start = startDate.split('-').map(Number)
  const end = endDate.split('-').map(Number)
  const from = `${start[1]}월 ${start[2]}일`
  if (startDate === endDate) return from
  const to = start[1] === end[1] ? `${end[2]}일` : `${end[1]}월 ${end[2]}일`
  return `${from} – ${to}`
}

function setMeta(html, property, content) {
  const tag = new RegExp(`(<meta property="${property}" content=")[^"]*(" />)`)
  // 바꿀 글에 $가 있어도 그대로 넣도록 함수로 넘긴다
  return html.replace(tag, (_, before, after) => before + escapeHtml(content) + after)
}

function fill(html, preview) {
  const title = `${preview.destination} 여행 · ${formatTripDates(preview.startDate, preview.endDate)}`
  return setMeta(setMeta(html, 'og:title', title), 'og:description', DESCRIPTION)
}

async function page(r) {
  let html = fs.readFileSync(INDEX_HTML, 'utf8')
  try {
    // 1초 안에 답이 없으면 기본 카드다(nginx.conf의 js_fetch_timeout)
    const res = await ngx.fetch(PREVIEW_API + r.variables.invite_token)
    if (res.status === 200) {
      // njs 기본 엔진은 인자 안의 await를 읽지 못해 따로 받는다
      const preview = await res.json()
      html = fill(html, preview)
    }
  } catch (e) {
    r.warn(`초대 미리보기를 받지 못해 기본 카드를 보낸다: ${e}`)
  }
  // js_content가 돌려준 본문에는 sub_filter가 걸리지 않아 이미지 주소 자리도 여기서 채운다(location /와 같은 값)
  html = html.split('__ORIGIN__').join(`${r.variables.origin_proto}://${r.variables.host}`)
  r.headersOut['Content-Type'] = 'text/html; charset=utf-8'
  r.headersOut['Cache-Control'] = 'no-cache'
  r.return(200, html)
}

export default { fill, page }
