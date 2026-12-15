import { toValue, watchEffect, type MaybeRefOrGetter } from 'vue'

/** 탭 제목 끝의 서비스 이름. index.html의 제목·링크 미리보기 카드와 같다(log 12/14). */
export const SERVICE_NAME = '나눠, 짐!'

/** '<화면 이름> · 나눠, 짐!'. 화면 이름이 없으면 서비스 이름만(log 12/15 '탭 제목'). */
export function pageTitle(name?: string) {
  return name ? `${name} · ${SERVICE_NAME}` : SERVICE_NAME
}

/**
 * 불러온 값으로 정하는 탭 제목(남의 짐의 '하람님의 짐' 등). 값이 바뀌면 따라 바꾼다.
 * 고정 제목은 라우트 `meta.title`에 두고, 화면을 떠나면 라우터가 다음 화면 제목으로 바꾼다.
 */
export function useDocumentTitle(name: MaybeRefOrGetter<string | undefined>) {
  watchEffect(() => {
    const current = toValue(name)
    if (current) document.title = pageTitle(current)
  })
}
