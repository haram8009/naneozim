// 저장된 번호가 바뀌지 않도록 새 그림은 끝에 추가한다.
export const tripCovers = [
  '바다 위 요트',
  '설산',
  '노을 도시',
  '숲속 캠핑',
  '열기구',
  '등대',
  '사막의 피라미드',
  '오로라',
  '풍차',
  '벚꽃과 산',
  '야자수 해변',
  '겨울 오두막',
  '밤하늘의 관람차',
  '초원 위 기차',
  '화산섬',
  '돌고래',
  '가을 숲',
  '아치 다리',
  '선인장 계곡',
  '별빛 천문대',
].map((name, index) => ({ name, id: index + 1, src: `/trip-covers/${index + 1}.svg` }))

export function tripCover(id?: number | null) {
  return tripCovers.find((cover) => cover.id === id)
}

/** 기본 야경, 캠핑, 오로라, 관람차, 천문대는 하늘이 어두워 흰 글자를 쓴다. */
export function isDarkTripCover(id?: number | null) {
  return [0, 4, 8, 13, 20].includes(tripCover(id)?.id ?? 0)
}
