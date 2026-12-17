import adapter from '@/assets/icons/adapter.svg'
import aid from '@/assets/icons/aid.svg'
import bag from '@/assets/icons/bag.svg'
import dryer from '@/assets/icons/dryer.svg'
import passport from '@/assets/icons/passport.svg'
import plug from '@/assets/icons/plug.svg'
import soap from '@/assets/icons/soap.svg'
import umbrella from '@/assets/icons/umbrella.svg'
import wifi from '@/assets/icons/wifi.svg'

export type ItemIconKey =
  'passport' | 'adapter' | 'wifi' | 'dryer' | 'umbrella' | 'soap' | 'aid' | 'plug' | 'bag'

/**
 * 짐 이름에 든 낱말로 고르는 아이콘(log 12/17 '다른 멤버의 짐 아이콘'). 위에서부터 처음 맞는 줄을 쓴다.
 * 겹치는 낱말은 좁은 쪽을 위에 둔다('변환플러그'는 plug보다 adapter, '마스크팩'은 aid보다 soap).
 * 낱말은 이름과 같은 방식으로 공백 없이 영문 소문자로 쓴다. 아이콘을 늘릴 때는 이 표와 SVG만 더한다.
 */
const RULES: [ItemIconKey, string[]][] = [
  ['passport', ['여권', '비자', 'passport', 'visa']],
  [
    'adapter',
    ['어댑터', '아답터', '돼지코', '변환플러그', '변환기', '멀티플러그', '110v', '220v', 'adapter'],
  ],
  [
    'wifi',
    ['와이파이', '에그', '유심', '이심', '로밍', '공유기', '라우터', 'esim', 'usim', 'sim', 'wifi'],
  ],
  [
    'dryer',
    ['드라이기', '드라이어', '헤어드라이', '고데기', '매직기', '헤어롤', '다리미', 'dryer', 'iron'],
  ],
  ['umbrella', ['우산', '양산', '우비', '비옷', '우의', '레인코트', 'umbrella', 'raincoat']],
  [
    'soap',
    [
      '세면',
      '비누',
      '샴푸',
      '린스',
      '컨디셔너',
      '트리트먼트',
      '바디워시',
      '바디로션',
      '클렌징',
      '클렌저',
      '세안',
      '치약',
      '칫솔',
      '치실',
      '가글',
      '수건',
      '타월',
      '타올',
      '면도',
      '쉐이빙',
      '로션',
      '스킨',
      '토너',
      '크림',
      '선크림',
      '썬크림',
      '자외선차단',
      '선스틱',
      '화장품',
      '마스크팩',
      '샤워',
      '헤어밴드',
      '렌즈세척',
      '물티슈',
      '티슈',
      'shampoo',
      'soap',
      'towel',
      'toothbrush',
      'toothpaste',
    ],
  ],
  [
    'aid',
    [
      '구급',
      '상비약',
      '비상약',
      '감기약',
      '멀미약',
      '소화제',
      '진통제',
      '해열제',
      '두통약',
      '지사제',
      '알약',
      '약통',
      '반창고',
      '대일밴드',
      '밴드에이드',
      '소독',
      '파스',
      '연고',
      '마스크',
      '체온계',
      '영양제',
      '비타민',
      '모기기피제',
      '벌레퇴치',
      '손소독제',
      'medicine',
      'firstaid',
      'pill',
    ],
  ],
  [
    'plug',
    [
      '멀티탭',
      '멀티콘센트',
      '콘센트',
      '연장선',
      '전원선',
      '충전기',
      '충전선',
      '케이블',
      '보조배터리',
      '배터리',
      '파워뱅크',
      '플러그',
      'usb',
      'charger',
      'cable',
      'powerbank',
      'battery',
    ],
  ],
]

/** 서버가 품목을 찾을 때처럼 이름을 맞춘다(NFC, 공백 없음, 영문 소문자). */
function normalize(name: string) {
  return name.normalize('NFC').replace(/\s+/g, '').toLowerCase()
}

/** 짐 이름에 맞는 아이콘. 맞는 낱말이 없으면 가방이다. */
export function itemIconKey(name: string): ItemIconKey {
  const key = normalize(name)
  if (key === '') return 'bag'
  return RULES.find(([, words]) => words.some((word) => key.includes(word)))?.[0] ?? 'bag'
}

const SOURCES: Record<ItemIconKey, string> = {
  passport,
  adapter,
  wifi,
  dryer,
  umbrella,
  soap,
  aid,
  plug,
  bag,
}

/** 짐 이름에 맞는 아이콘 SVG 주소(AppIcon의 src). */
export function itemIcon(name: string): string {
  return SOURCES[itemIconKey(name)]
}
