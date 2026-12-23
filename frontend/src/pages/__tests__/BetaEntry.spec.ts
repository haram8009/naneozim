import { afterEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory, createWebHistory, type RouterHistory } from 'vue-router'
import { http, HttpResponse } from 'msw'
import type { components } from '@/api/schema'
import App from '@/App.vue'
import { server } from '@/mocks/server'
import { createAppRouter } from '@/router'

let wrapper: VueWrapper | undefined
afterEach(() => wrapper?.unmount())

async function open(path: string, history: RouterHistory = createMemoryHistory()) {
  const router = createAppRouter(history)
  wrapper = mount(App, { global: { plugins: [createPinia(), router] }, attachTo: document.body })
  await router.push(path)
  await router.isReady()
  await flushPromises()
  return { router, w: wrapper }
}

function loggedOut() {
  server.use(
    http.get('*/api/me', () =>
      HttpResponse.json(
        {
          code: 'UNAUTHENTICATED',
          message: '로그인이 필요해요.',
        } satisfies components['schemas']['ErrorResponse'],
        { status: 401 },
      ),
    ),
  )
}

function inviteResponds(full: boolean) {
  server.use(
    http.get('*/api/invites/:token', () =>
      HttpResponse.json({
        destination: '제주',
        startDate: '2027-05-03',
        endDate: '2027-05-05',
        full,
        joinedTripId: null,
      } satisfies components['schemas']['InvitePreviewResponse']),
    ),
  )
}

function link(w: VueWrapper, text: string) {
  const found = w.findAll('a').find((a) => a.text() === text)
  if (!found) throw new Error(`'${text}' 링크가 없다`)
  return found
}

describe('베타 첫 방문', () => {
  it('소개에서 여행방 만들기를 누르면 만들기 처음 화면을 연다', async () => {
    loggedOut()
    const { router, w } = await open('/')
    expect(w.get('h1').text()).toBe('여행 짐, 누가 뭘 챙길까요?')
    expect(w.get('header').text()).toContain('BETA')
    expect(w.text()).toContain('시작하면 개인정보 처리방침에 동의하는 것으로 봐요.')
    await link(w, '여행방 만들기').trigger('click')
    await vi.waitFor(() => expect(router.currentRoute.value.fullPath).toBe('/trips/new'))
  })

  it('만들기 주소를 바로 열면 소개를 거치지 않는다', async () => {
    loggedOut()
    const { router } = await open('/trips/new')
    expect(router.currentRoute.value.fullPath).toBe('/trips/new')
  })

  it('소개 주소를 바로 열어도 참여한 방이 있으면 그 방 홈으로 간다', async () => {
    server.use(
      http.get('*/api/me', () =>
        HttpResponse.json({
          lastTripId: 'tokyoTrip_42',
        } satisfies components['schemas']['MeResponse']),
      ),
    )
    const { router } = await open('/intro')
    expect(router.currentRoute.value.fullPath).toBe('/trips/tokyoTrip_42')
  })

  it.each([false, true])('초대 링크는 소개보다 미리보기가 먼저다 (정원 마감 %s)', async (full) => {
    loggedOut()
    inviteResponds(full)
    const { router, w } = await open('/invites/abc')
    expect(router.currentRoute.value.fullPath).toBe('/invites/abc')
    expect(w.get('h1').text()).toBe('여행방에 초대받았어요')
    const agreement = '참여하면 개인정보 처리방침에 동의하는 것으로 봐요.'
    expect(w.text().includes(agreement)).toBe(!full)
    await link(w, '개인정보 처리방침').trigger('click')
    await vi.waitFor(() => expect(router.currentRoute.value.path).toBe('/privacy'))
  })

  it('열 수 없는 초대 링크에서도 개인정보 처리방침을 연다', async () => {
    server.use(
      http.get('*/api/invites/:token', () =>
        HttpResponse.json(
          {
            code: 'INVITE_NOT_FOUND',
            message: '열 수 없는 초대 링크예요. 방장에게 새 링크를 요청하세요.',
          } satisfies components['schemas']['ErrorResponse'],
          { status: 404 },
        ),
      ),
    )
    const { w } = await open('/invites/abc')
    expect(w.text()).toContain('시작하면 개인정보 처리방침에 동의하는 것으로 봐요.')
    expect(link(w, '개인정보 처리방침').attributes('href')).toBe('/privacy')
  })
})

describe('접속 오류', () => {
  it('다시 시도하면 입구가 보낼 곳을 다시 고른다', async () => {
    server.use(http.get('*/api/me', () => HttpResponse.error()))
    const { router, w } = await open('/')
    expect(w.get('h1').text()).toBe('여행방을 확인하지 못했어요')
    expect(w.get('header').text()).toBe('나너짐 BETA')
    loggedOut()
    await link(w, '다시 시도').trigger('click')
    await vi.waitFor(() => expect(router.currentRoute.value.fullPath).toBe('/intro'))
  })

  it('다시 시도가 또 실패하면 화면에 남고 서버 문구를 토스트로 띄운다', async () => {
    server.use(http.get('*/api/me', () => HttpResponse.error()))
    const { router, w } = await open('/')
    await link(w, '다시 시도').trigger('click')
    await vi.waitFor(() =>
      expect(w.get('[role="status"]').text()).toBe('잠시 후 다시 시도해 주세요.'),
    )
    expect(router.currentRoute.value.fullPath).toBe('/entry-error')
  })

  it('처리방침을 보고 뒤로 오면 오류 화면과 링크 포커스가 그대로 돌아온다', async () => {
    server.use(http.get('*/api/me', () => HttpResponse.error()))
    const { router, w } = await open('/', createWebHistory())
    await link(w, '개인정보 처리방침').trigger('click')
    await vi.waitFor(() => expect(router.currentRoute.value.path).toBe('/privacy'))
    await flushPromises()
    loggedOut()
    await w.get('[aria-label="뒤로"]').trigger('click')
    await vi.waitFor(() => {
      expect(router.currentRoute.value.path).toBe('/entry-error')
      expect(document.activeElement?.textContent?.trim()).toBe('개인정보 처리방침')
    })
  })

  it('오류 화면을 새로고침해도 입구가 다시 고른다', async () => {
    loggedOut()
    const { router } = await open('/entry-error')
    expect(router.currentRoute.value.fullPath).toBe('/intro')
  })
})

describe('NT53 개인정보 처리방침', () => {
  it('로그인하지 않아도 열리고, 채우지 않은 자리나 준비 중 문구가 없다', async () => {
    loggedOut()
    const { router, w } = await open('/privacy')
    expect(router.currentRoute.value.path).toBe('/privacy')
    expect(w.get('h1').text()).toBe('개인정보 처리방침')
    expect(w.text()).toContain('시행일: 2026년 12월 31일')
    expect(w.text()).not.toMatch(/준비 중|미정|\[(미국|국가|연락처|공개일)\]/)
  })

  it('삭제를 요청할 이메일과 회신 기한을 알린다', async () => {
    loggedOut()
    const { w } = await open('/privacy')
    const mails = w.findAll('a[href="mailto:haram8009@gmail.com"]')
    expect(mails).toHaveLength(2)
    expect(w.text()).toContain('요청받은 날부터 10일 안에 결과를 알려 드려요')
  })

  it('AI 업체, 전송 항목, 보관 기간과 거부 방법을 알린다', async () => {
    loggedOut()
    const { w } = await open('/privacy')
    const outside = w.findAll('section').find((s) => s.find('h2').text().startsWith('4.'))!
    expect(outside.findAll('h3').map((h) => h.text())).toEqual([
      'Oracle Cloud',
      'OpenAI',
      'PostHog',
    ])
    expect(outside.text()).toContain('최대 30일')
    expect(outside.text()).toContain('OpenAI OpCo, LLC')
    expect(link(w, 'privacy@openai.com').attributes('href')).toBe('mailto:privacy@openai.com')
    expect(outside.text()).toContain('‘다음’을 누르지 않으면 여행지를 보내지 않아요')
    // 전에 GMS를 거쳐 보낸 기간은 숨기지 않는다
    expect(outside.text()).toContain(
      '2026년 12월 23일부터 24일에 문안을 다시 고치기 전까지는 SSAFY GMS를 거쳐',
    )
    expect(w.text()).not.toContain('지금은 AI로 보내는 정보가 없어요')
    const ai = w.findAll('section').find((s) => s.find('h2').text().startsWith('5.'))!
    expect(ai.text()).toContain('여행지, 국내선·국제선 여부, 출발 월')
    expect(ai.text()).toContain('내 계정 → AI 전송 설정')
    expect(ai.text()).toContain('매번 전송을 확인한 사진 한 장')
    expect(ai.text()).toContain('사진을 파일로 보관하지 않아요')
    expect(w.text()).toContain('2026년 12월 23일에 AI 기능을 켰어요')
    expect(link(w, '문의 양식').attributes('href')).toBe(
      'https://www.oracle.com/kr/legal/data-privacy-inquiry-form/',
    )
  })

  it('의견을 보낼 때 저장하는 항목과 보관 기간을 알리고, 예고는 지운다', async () => {
    loggedOut()
    const { w } = await open('/privacy')
    expect(w.text()).toContain('의견의 종류와 내용, 보던 화면 이름, 앱 버전, 보낸 시각')
    expect(w.text()).toContain('의견: 첫 베타 평가를 마친 날부터 90일')
    expect(w.text()).not.toContain('12월 29일부터 바뀌어요')
    expect(w.text()).not.toContain('시행 7일 전에')
  })

  it('회원 탈퇴로 지우는 것과 남는 것을 본문에 적고 예고는 뺀다', async () => {
    loggedOut()
    const { w } = await open('/privacy')
    const section = (start: string) =>
      w.findAll('section').find((s) => s.find('h2').text().startsWith(start))
    expect(w.findAll('h2').some((h) => h.text().startsWith('12월'))).toBe(false)
    const keep = section('3.')!.text()
    expect(keep).toContain('표시 이름, 개인 짐, 필수 짐 체크, 수하물은 바로 지워요')
    expect(keep).toContain("공용 짐과 지출은 '탈퇴한 멤버'의 기록으로 방과 함께 남아요")
    expect(keep).toContain('계정 번호: 회원 탈퇴를 할 때까지')
    expect(keep).toContain('회원 탈퇴를 하면 모든 기기에서 바로 끝나요')
    expect(keep).toContain('백업을 되살렸을 때 다시 지우는 데만 써요')
    const remove = section('6.')!.text()
    expect(remove).toContain("앱의 '내 계정 → 회원 탈퇴'에서 바로 지울 수 있어요")
    expect(remove).toContain('카카오에도 나너짐과의 연결을 끊어 달라고')
    expect(remove).toContain("회원 탈퇴를 했으면 '탈퇴한 멤버'로")
    expect(remove).toContain("기록만 지웠으면 '나간 멤버'로 보여요")
  })

  it('접속 기록과 백업의 보관 기간, 남기는 이유, 카카오에 보내는 정보를 알린다', async () => {
    loggedOut()
    const { w } = await open('/privacy')
    const section = (start: string) =>
      w
        .findAll('section')
        .find((s) => s.find('h2').text().startsWith(start))!
        .text()
    expect(section('1.')).toContain('카카오계정 이메일(선택)')
    expect(section('1.')).toContain('이 번호를 카카오에 보내 나너짐과의 연결을 끊어요')
    expect(section('3.')).toContain('접속 시각과 IP 주소는 따로 나눠 3개월 보관해요')
    expect(section('3.')).toContain('통신비밀보호법 제15조의2')
    expect(section('3.')).toContain('백업을 만든 날부터 5일 안에 지워져요')
    expect(section('4.')).toContain('카카오에는')
    expect(section('6.')).toContain('다른 멤버가 정산과 여행 준비를 마치는 데 필요해서')
    expect(section('6.')).toContain('누구인지 짐작할 수 있어요')
    expect(w.text()).not.toContain('익명')
  })

  it('해결되지 않을 때 도움받을 기관을 안내한다', async () => {
    loggedOut()
    const { w } = await open('/privacy')
    expect(link(w, '개인정보 분쟁조정위원회').attributes('href')).toBe('https://www.kopico.go.kr')
    expect(link(w, '개인정보침해 신고센터').attributes('href')).toBe('https://privacy.kisa.or.kr')
    expect(w.text()).toContain('1833-6972')
    expect(w.text()).toContain('118')
  })

  it('바뀐 내용을 전후로 견주고, 이전 버전을 적용 기간과 함께 연다', async () => {
    loggedOut()
    const { router, w } = await open('/privacy', createWebHistory())
    const changes = w.findAll('section').find((s) => s.find('h2').text().startsWith('10.'))!
    expect(changes.findAll('h3').map((h) => h.text())).toEqual([
      '2026년 12월 31일부터 적용하는 내용',
      '2026년 12월 24일에 다시 바뀐 내용',
      '2026년 12월 24일에 바뀐 내용',
      '2026년 12월 23일에 바뀐 내용',
      '이전 버전',
    ])
    expect(changes.text()).toContain('바뀌기 7일 전에 알림')
    const befores = changes.findAll('dt').filter((d) => d.text() === '전')
    const afters = changes.findAll('dt').filter((d) => d.text() === '후')
    expect(befores.length).toBeGreaterThan(0)
    expect(afters).toHaveLength(befores.length)
    await link(w, '2026년 12월 23일 적용').trigger('click')
    await vi.waitFor(() => expect(router.currentRoute.value.path).toBe('/privacy/2026-12-23'))
    await vi.waitFor(() => expect(w.text()).toContain('백업을 만든 날부터 7일이 지나면 지워져요'))
    expect(w.text()).toContain('이전 처리방침이에요')
    await w.get('[aria-label="뒤로"]').trigger('click')
    await vi.waitFor(() => {
      expect(router.currentRoute.value.path).toBe('/privacy')
      expect(document.activeElement?.textContent?.trim()).toBe('2026년 12월 23일 적용')
    })
  })

  it('이용 분석은 시행일 전에 보내지 않고, 동의한 탭에서만 보낸다고 알린다', async () => {
    loggedOut()
    const { w } = await open('/privacy')
    const section = (n: string) =>
      w
        .findAll('section')
        .find((s) => s.find('h2').text().startsWith(n))!
        .text()
    expect(w.text()).toContain('시행일 전에는 이용 분석 기록을 보내지 않고')
    expect(section('1.')).toContain('동의한 탭에서만')
    expect(section('1.')).toContain('제15조 제1항 제1호')
    expect(section('3.')).toContain('이용 분석 기록: PostHog가 받은 날부터 6개월')
    expect(section('4.')).toContain('제28조의8 제1항 제1호')
    // utils/betaEvents.ts의 send가 보내는 값이다. 그쪽이 바뀌면 문안도 고친다.
    for (const sent of [
      '초대, 로그인, 여행방 만들기와 참여, 짐 추천과 품목 찾기, 짐 추가·수정·삭제·체크·확정, 담당과 자동 분배, 수하물, 지출과 정산, 의견 보내기, 사진으로 짐 확인',
      '무작위 가명 번호',
      '짐을 작성한 시간(초)',
      '사진으로 체크한 짐 수',
      '모의 테스트인지',
      '앱 버전',
    ])
      expect(section('4.')).toContain(sent)
    expect(section('4.')).toContain('1번의 정보 중 이용 분석을 뺀 모든 정보')
    expect(section('4.')).toContain('동의한 탭을 복제했다면')
    expect(section('6.')).toContain('한 사람의 기록만 골라 지우기 어려워요')
    expect(section('8.')).toContain('이용 분석에 동의하면')
  })

  it('이용 분석을 더하기 전 문안을 이전 버전으로 연다', async () => {
    loggedOut()
    const { w } = await open('/privacy/2026-12-24-2')
    await vi.waitFor(() => expect(w.text()).toContain('시행일: 2026년 12월 24일'))
    expect(w.text()).toContain('새 처리방침을 시행하기 전까지예요')
    expect(w.findAll('h3').map((h) => h.text())).toContain('OpenAI')
    expect(w.text()).not.toContain('PostHog')
  })

  it('GMS를 거치던 12월 24일 문안을 이전 버전으로 연다', async () => {
    loggedOut()
    const { w } = await open('/privacy/2026-12-24')
    await vi.waitFor(() => expect(w.text()).toContain('시행일: 2026년 12월 24일'))
    expect(w.text()).toContain('적용 기간은 2026년 12월 24일에 문안을 고치기 전까지예요')
    expect(w.findAll('h3').map((h) => h.text())).toContain('SSAFY GMS와 OpenAI')
  })

  it('이전 버전은 로그인 없이 바로 열리고, 뒤로는 지금 처리방침으로 간다', async () => {
    loggedOut()
    const { router, w } = await open('/privacy/2026-12-22')
    await vi.waitFor(() => expect(w.text()).toContain('시행일: 2026년 12월 22일'))
    expect(w.text()).toContain('12월 31일부터 바뀌어요')
    await w.get('[aria-label="뒤로"]').trigger('click')
    await vi.waitFor(() => expect(router.currentRoute.value.path).toBe('/privacy'))
  })

  it('없는 버전의 주소는 입구로 보낸다', async () => {
    loggedOut()
    const { router } = await open('/privacy/2026-01-01')
    expect(router.currentRoute.value.path).toBe('/intro')
  })

  it('바로 열었으면 뒤로가 사이트 입구로 간다', async () => {
    loggedOut()
    const { router, w } = await open('/privacy')
    await w.get('[aria-label="뒤로"]').trigger('click')
    await vi.waitFor(() => expect(router.currentRoute.value.fullPath).toBe('/intro'))
  })

  it.each(['/intro', '/invites/abc', '/trips/tokyoTrip_42/menu/guide'])(
    '%s에서 열고 뒤로 가면 원래 화면의 같은 링크로 포커스가 돌아온다',
    async (path) => {
      loggedOut()
      inviteResponds(false)
      const { router, w } = await open(path, createWebHistory())
      await vi.waitFor(() => link(w, '개인정보 처리방침'))
      await link(w, '개인정보 처리방침').trigger('click')
      await vi.waitFor(() => expect(router.currentRoute.value.path).toBe('/privacy'))
      await flushPromises()
      await w.get('[aria-label="뒤로"]').trigger('click')
      await vi.waitFor(() => {
        expect(router.currentRoute.value.path).toBe(path)
        expect(document.activeElement?.textContent?.trim()).toBe('개인정보 처리방침')
      })
    },
  )
})
