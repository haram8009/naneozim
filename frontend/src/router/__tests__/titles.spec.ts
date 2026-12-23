import { describe, expect, it } from 'vitest'
import { createMemoryHistory } from 'vue-router'
import { createAppRouter } from '@/router'

describe('탭 제목', () => {
  it.each([
    ['/trips/new', '새 여행방 · 나눠, 짐!'],
    ['/trips/tokyoTrip_42', '여행방 · 나눠, 짐!'],
    ['/trips/tokyoTrip_42/my-items', '내 짐 · 나눠, 짐!'],
    ['/trips/tokyoTrip_42/expenses', '경비 · 나눠, 짐!'],
    ['/trips/tokyoTrip_42/my-info', '내 정보 · 나눠, 짐!'],
    ['/trips/tokyoTrip_42/my-items/new', '짐 추가 · 나눠, 짐!'],
    ['/trips/tokyoTrip_42/my-items/baggage', '수하물 허용량 · 나눠, 짐!'],
    ['/trips/tokyoTrip_42/my-items/3', '짐 수정 · 나눠, 짐!'],
    ['/trips/tokyoTrip_42/shared-items/new', '공용 짐 추가 · 나눠, 짐!'],
    ['/trips/tokyoTrip_42/shared-items/3', '공용 짐 수정 · 나눠, 짐!'],
    ['/invites/abc', '여행방 초대 · 나눠, 짐!'],
    ['/invites/abc/name', '이름 입력 · 나눠, 짐!'],
    ['/privacy', '개인정보 처리방침 · 나눠, 짐!'],
    ['/account/ai', 'AI 전송 설정 · 나눠, 짐!'],
    ['/trips/tokyoTrip_42/menu/account/ai', 'AI 전송 설정 · 나눠, 짐!'],
    ['/account/usage', '이용 분석 설정 · 나눠, 짐!'],
    ['/trips/tokyoTrip_42/menu/account/usage', '이용 분석 설정 · 나눠, 짐!'],
    ['/trips/tokyoTrip_42/menu/guide', '서비스 안내 · 나눠, 짐!'],
    ['/trips/tokyoTrip_42/menu/guide/intro', '나너짐 소개 · 나눠, 짐!'],
    ['/trips/tokyoTrip_42/menu/guide/install', '홈 화면에 추가 · 나눠, 짐!'],
    ['/feedback', '의견 보내기 · 나눠, 짐!'],
  ])('%s로 가면 탭 제목이 "%s"이다', async (path, title) => {
    const router = createAppRouter(createMemoryHistory())
    await router.push(path)

    expect(document.title).toBe(title)
  })

  it('화면 이름이 없는 곳(남의 짐을 불러오기 전)은 서비스 이름만 단다', async () => {
    const router = createAppRouter(createMemoryHistory())
    await router.push('/privacy')
    await router.push('/trips/tokyoTrip_42/members/2')

    expect(document.title).toBe('나눠, 짐!')
  })
})
