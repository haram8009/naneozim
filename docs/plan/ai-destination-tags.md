# 미리 만든 여행지 태그 (검토용)

AI·T 작업표 [T07](ai-packing-wbs.md) 산출물 · 여행지: [미리 만들 여행지](ai-destinations.md) · 태그 기준: [설계 7장](ai-packing.md#7-여행지-맞춤-초기-짐-추천) · 검토: 작업표 T08 · 적재 SQL: [destination_profile.sql](../../backend/seed/destination_profile.sql)

실시간 추천과 같은 지시문으로 만들었다. 이 문서와 SQL은 `backend/seed/destination-tags.json`에서 만든다. 태그를 고칠 때는 JSON의 그 칸을 고치고 다시 만든다. 만드는 법은 [backend/seed/README.md](../../backend/seed/README.md).

| 항목 | 값 |
|---|---|
| 모델 | gpt-5.4-nano |
| 만든 날 | 2026-12-21 |
| 태그 버전 | 1 |
| 성공한 칸 | 360 / 360 |
| 이번 실행 | 호출 360번, 실패 0번, 14분 5초 |

빈 칸은 그 갈래에 고른 태그가 없다는 뜻이다. '모르는 곳'은 known=false, '실패'와 '만들지 않음'은 SQL에 넣지 않은 칸이다.

## 1. 제주 · 국내

별칭 키: 제주, 제주도, 제주시, 서귀포, jeju

| 월 | 날씨 | 환경 | 활동 |
|---:|---|---|---|
| 1 | COLD, RAINY | | |
| 2 | COLD | | |
| 3 | | | WALKING |
| 4 | | | WATER, WALKING, DRIVE |
| 5 | STRONG_SUN | MOSQUITO | WATER, WALKING |
| 6 | HOT, RAINY | MOSQUITO | WATER, WALKING |
| 7 | HOT, RAINY | MOSQUITO | WATER, WALKING |
| 8 | HOT, RAINY | MOSQUITO | WATER |
| 9 | HOT, RAINY | MOSQUITO | |
| 10 | HOT | | WATER, WALKING, DRIVE |
| 11 | | | WATER, WALKING |
| 12 | COLD | | |

## 2. 부산 · 국내

별칭 키: 부산, 해운대, busan

| 월 | 날씨 | 환경 | 활동 |
|---:|---|---|---|
| 1 | COLD, TEMP_GAP | DUST | WALKING, DRIVE |
| 2 | COLD, DRY | DRESS_CODE | WALKING |
| 3 | TEMP_GAP | | |
| 4 | | | WATER, WALKING |
| 5 | STRONG_SUN | | WATER, WALKING |
| 6 | HOT, RAINY, TEMP_GAP | MOSQUITO | WATER, WALKING |
| 7 | HOT, RAINY, STRONG_SUN | MOSQUITO | WATER |
| 8 | HOT, RAINY | MOSQUITO | WATER, WALKING |
| 9 | HOT, RAINY | MOSQUITO | |
| 10 | DRY | | |
| 11 | | | WALKING |
| 12 | COLD | | |

## 3. 강릉 · 국내

별칭 키: 강릉, 강원도강릉, gangneung

| 월 | 날씨 | 환경 | 활동 |
|---:|---|---|---|
| 1 | COLD | | |
| 2 | COLD | | |
| 3 | RAINY | | |
| 4 | | | WALKING, SHOPPING |
| 5 | | | WATER, WALKING, DRIVE |
| 6 | RAINY | MOSQUITO | WATER, WALKING, DRIVE |
| 7 | HOT, RAINY | MOSQUITO | WATER |
| 8 | HOT, RAINY, STRONG_SUN | MOSQUITO | WATER |
| 9 | RAINY, TEMP_GAP | | |
| 10 | | | WATER, WALKING, DRIVE |
| 11 | | | WALKING, DRIVE |
| 12 | COLD | | WATER, WALKING |

## 4. 경주 · 국내

별칭 키: 경주, gyeongju

| 월 | 날씨 | 환경 | 활동 |
|---:|---|---|---|
| 1 | COLD | | |
| 2 | COLD, RAINY | | |
| 3 | TEMP_GAP | | |
| 4 | | DRESS_CODE | WALKING, SHOPPING |
| 5 | | | WALKING, SHOPPING |
| 6 | HOT, RAINY | MOSQUITO, DRESS_CODE | |
| 7 | HOT, RAINY, STRONG_SUN | MOSQUITO | WATER, WALKING |
| 8 | HOT, RAINY | MOSQUITO | WATER, DRIVE |
| 9 | HOT, RAINY, TEMP_GAP | MOSQUITO | |
| 10 | TEMP_GAP | | HIKING, WALKING, SHOPPING, DRIVE |
| 11 | COLD, RAINY, TEMP_GAP | | |
| 12 | COLD, TEMP_GAP | DUST | WALKING |

## 5. 여수 · 국내

별칭 키: 여수, yeosu

| 월 | 날씨 | 환경 | 활동 |
|---:|---|---|---|
| 1 | COLD | | |
| 2 | | | WATER |
| 3 | | | WATER, WALKING, DRIVE |
| 4 | | | WATER, WALKING |
| 5 | | | WATER, WALKING |
| 6 | HOT, RAINY | MOSQUITO | WATER |
| 7 | HOT, RAINY | MOSQUITO | WATER |
| 8 | HOT | MOSQUITO, DRESS_CODE | WATER |
| 9 | HOT, RAINY | MOSQUITO | WATER, WALKING |
| 10 | | | WATER |
| 11 | | | WATER |
| 12 | COLD, RAINY | | |

## 6. 도쿄 · 국제

별칭 키: 도쿄, 동경, tokyo

| 월 | 날씨 | 환경 | 활동 |
|---:|---|---|---|
| 1 | COLD, DRY | | |
| 2 | COLD, TEMP_GAP, STRONG_SUN | | |
| 3 | DRY | MOSQUITO, TAP_WATER | WALKING, SHOPPING |
| 4 | STRONG_SUN | MOSQUITO | WALKING, SHOPPING |
| 5 | STRONG_SUN | | WALKING, SHOPPING |
| 6 | HOT, RAINY | MOSQUITO | WATER |
| 7 | HOT, RAINY, STRONG_SUN | MOSQUITO, TAP_WATER | |
| 8 | HOT, RAINY, STRONG_SUN | MOSQUITO | WALKING |
| 9 | HOT, RAINY, STRONG_SUN | MOSQUITO | |
| 10 | | | WALKING, SHOPPING |
| 11 | STRONG_SUN, DRY | | WALKING, SHOPPING |
| 12 | COLD, RAINY, TEMP_GAP | | |

## 7. 오사카 · 국제

별칭 키: 오사카, 간사이, osaka, kansai

| 월 | 날씨 | 환경 | 활동 |
|---:|---|---|---|
| 1 | COLD, RAINY, TEMP_GAP | | |
| 2 | COLD, TEMP_GAP, STRONG_SUN | | |
| 3 | TEMP_GAP, STRONG_SUN | | |
| 4 | | | WATER, WALKING, SHOPPING, DRIVE |
| 5 | HOT, STRONG_SUN | MOSQUITO | WALKING, SHOPPING |
| 6 | HOT, RAINY | MOSQUITO, DUST | |
| 7 | HOT, RAINY, STRONG_SUN | MOSQUITO | WATER, WALKING, SHOPPING |
| 8 | HOT, RAINY, STRONG_SUN | MOSQUITO | |
| 9 | HOT, RAINY | MOSQUITO, TAP_WATER | WALKING, SHOPPING |
| 10 | STRONG_SUN | | WATER, WALKING, SHOPPING |
| 11 | DRY | | WALKING, SHOPPING |
| 12 | COLD, TEMP_GAP | | |

## 8. 교토 · 국제

별칭 키: 교토, kyoto

| 월 | 날씨 | 환경 | 활동 |
|---:|---|---|---|
| 1 | COLD, TEMP_GAP, STRONG_SUN | | WALKING |
| 2 | COLD | | |
| 3 | STRONG_SUN | | WALKING, SHOPPING |
| 4 | | | WALKING, SHOPPING |
| 5 | | | WATER, WALKING, SHOPPING |
| 6 | HOT, RAINY, TEMP_GAP | MOSQUITO | |
| 7 | HOT, RAINY, STRONG_SUN | MOSQUITO | WATER |
| 8 | HOT, RAINY, STRONG_SUN | MOSQUITO | WATER |
| 9 | HOT, RAINY | MOSQUITO | |
| 10 | | | WALKING, SHOPPING |
| 11 | COLD | | |
| 12 | COLD | | |

## 9. 후쿠오카 · 국제

별칭 키: 후쿠오카, 하카타, fukuoka, hakata

| 월 | 날씨 | 환경 | 활동 |
|---:|---|---|---|
| 1 | COLD, RAINY | | |
| 2 | COLD, RAINY | | WALKING, SHOPPING |
| 3 | | | WALKING |
| 4 | | | WALKING, SHOPPING, DRIVE |
| 5 | | MOSQUITO | WATER, WALKING, SHOPPING |
| 6 | RAINY | MOSQUITO | WATER, WALKING, SHOPPING |
| 7 | HOT, RAINY, STRONG_SUN | MOSQUITO | WATER |
| 8 | HOT, RAINY, STRONG_SUN | MOSQUITO | WATER |
| 9 | HOT, RAINY | MOSQUITO, TAP_WATER | WALKING, SHOPPING |
| 10 | | | WALKING |
| 11 | RAINY | | WALKING, SHOPPING |
| 12 | COLD, RAINY | | WATER |

## 10. 삿포로 · 국제

별칭 키: 삿포로, 홋카이도, sapporo, hokkaido

| 월 | 날씨 | 환경 | 활동 |
|---:|---|---|---|
| 1 | COLD | | SNOW_SPORT |
| 2 | COLD | | WATER, SNOW_SPORT |
| 3 | COLD | | |
| 4 | | | |
| 5 | DRY | | |
| 6 | RAINY | | WATER |
| 7 | RAINY | | WALKING, SHOPPING |
| 8 | TEMP_GAP | | |
| 9 | | | WALKING, SHOPPING, DRIVE |
| 10 | COLD | | WALKING |
| 11 | COLD | | |
| 12 | COLD | | SNOW_SPORT |

## 11. 오키나와 · 국제

별칭 키: 오키나와, 나하, okinawa, naha

| 월 | 날씨 | 환경 | 활동 |
|---:|---|---|---|
| 1 | COLD, STRONG_SUN, DRY | | WATER, WALKING |
| 2 | COLD, RAINY, STRONG_SUN | | WATER |
| 3 | STRONG_SUN | | WATER |
| 4 | HOT, STRONG_SUN | | WATER, WALKING |
| 5 | HOT | | WATER |
| 6 | HOT, RAINY | MOSQUITO | WATER |
| 7 | HOT, RAINY, STRONG_SUN | MOSQUITO | WATER |
| 8 | HOT, RAINY, STRONG_SUN | MOSQUITO | WATER |
| 9 | HOT, RAINY | MOSQUITO | WATER |
| 10 | HOT, RAINY | MOSQUITO | WATER |
| 11 | | | WATER, WALKING |
| 12 | DRY | | WATER, WALKING, SHOPPING |

## 12. 나고야 · 국제

별칭 키: 나고야, nagoya

| 월 | 날씨 | 환경 | 활동 |
|---:|---|---|---|
| 1 | COLD, TEMP_GAP | | |
| 2 | COLD, STRONG_SUN | | WALKING, SHOPPING |
| 3 | | | WALKING, SHOPPING |
| 4 | | DUST | WALKING, SHOPPING, DRIVE |
| 5 | RAINY | MOSQUITO | |
| 6 | HOT, RAINY, TEMP_GAP | MOSQUITO | |
| 7 | HOT, RAINY | MOSQUITO | WATER |
| 8 | HOT, RAINY, STRONG_SUN | MOSQUITO, DUST | |
| 9 | HOT, RAINY | MOSQUITO | WATER |
| 10 | | | WALKING, SHOPPING, DRIVE |
| 11 | | | WALKING, SHOPPING |
| 12 | COLD, DRY | | WALKING |

## 13. 마쓰야마 · 국제

별칭 키: 마쓰야마, 마츠야마, matsuyama

| 월 | 날씨 | 환경 | 활동 |
|---:|---|---|---|
| 1 | COLD | | |
| 2 | COLD | | WALKING |
| 3 | | | WALKING, SHOPPING |
| 4 | | | WALKING |
| 5 | | | WALKING |
| 6 | HOT, RAINY | | |
| 7 | HOT, RAINY | MOSQUITO | WATER |
| 8 | HOT, RAINY, STRONG_SUN | MOSQUITO | WATER |
| 9 | HOT, RAINY | | |
| 10 | | | |
| 11 | | | WALKING |
| 12 | COLD, TEMP_GAP | | |

## 14. 다낭 · 국제

별칭 키: 다낭, danang

| 월 | 날씨 | 환경 | 활동 |
|---:|---|---|---|
| 1 | HOT, RAINY | MOSQUITO | WATER |
| 2 | STRONG_SUN, DRY | | WATER |
| 3 | STRONG_SUN | MOSQUITO | WATER |
| 4 | HOT | MOSQUITO, TAP_WATER | WATER |
| 5 | HOT, RAINY, STRONG_SUN | MOSQUITO, LONG_FLIGHT | WATER |
| 6 | HOT, RAINY | MOSQUITO, DRESS_CODE | WATER |
| 7 | HOT, RAINY, STRONG_SUN | MOSQUITO | WATER |
| 8 | HOT, RAINY, STRONG_SUN | MOSQUITO | WATER |
| 9 | HOT, RAINY | MOSQUITO, DUST | WATER |
| 10 | HOT, RAINY | | |
| 11 | HOT, RAINY, STRONG_SUN | MOSQUITO | WATER, WALKING |
| 12 | HOT, RAINY | MOSQUITO | WATER |

## 15. 나트랑 · 국제

별칭 키: 나트랑, 나짱, 냐짱, nhatrang

| 월 | 날씨 | 환경 | 활동 |
|---:|---|---|---|
| 1 | STRONG_SUN | MOSQUITO | WATER |
| 2 | HOT | MOSQUITO | WATER |
| 3 | HOT, RAINY | MOSQUITO | WATER |
| 4 | HOT, RAINY | MOSQUITO | WATER |
| 5 | HOT | MOSQUITO | WATER |
| 6 | HOT, RAINY, STRONG_SUN | MOSQUITO | WATER |
| 7 | HOT, RAINY | MOSQUITO | WATER |
| 8 | HOT, RAINY | MOSQUITO | WATER |
| 9 | HOT, RAINY | MOSQUITO | WATER, DRIVE |
| 10 | RAINY, STRONG_SUN | MOSQUITO | WATER |
| 11 | | | WATER |
| 12 | HOT, RAINY | | WATER |

## 16. 푸꾸옥 · 국제

별칭 키: 푸꾸옥, 푸꾸억, 푸코크, phuquoc

| 월 | 날씨 | 환경 | 활동 |
|---:|---|---|---|
| 1 | HOT | MOSQUITO | WATER |
| 2 | HOT | MOSQUITO | WATER |
| 3 | HOT, RAINY, STRONG_SUN | MOSQUITO | WATER |
| 4 | HOT | MOSQUITO | WATER, DRIVE |
| 5 | HOT, RAINY | MOSQUITO | WATER |
| 6 | HOT, RAINY | MOSQUITO | WATER |
| 7 | HOT, RAINY | MOSQUITO | WATER |
| 8 | HOT, RAINY, STRONG_SUN | MOSQUITO | WATER |
| 9 | HOT, RAINY | MOSQUITO | WATER |
| 10 | HOT, RAINY | MOSQUITO | WATER |
| 11 | HOT, RAINY | MOSQUITO | WATER |
| 12 | HOT | MOSQUITO, TAP_WATER | WATER |

## 17. 하노이 · 국제

별칭 키: 하노이, hanoi

| 월 | 날씨 | 환경 | 활동 |
|---:|---|---|---|
| 1 | COLD, DRY | MOSQUITO, DUST | |
| 2 | TEMP_GAP, DRY | | |
| 3 | RAINY, STRONG_SUN | MOSQUITO | |
| 4 | HOT | | |
| 5 | HOT, RAINY | | |
| 6 | HOT, RAINY | MOSQUITO, DUST | |
| 7 | HOT, RAINY | MOSQUITO, DUST | |
| 8 | HOT, RAINY | MOSQUITO | |
| 9 | HOT, RAINY | MOSQUITO | |
| 10 | DRY | | WATER, WALKING, SHOPPING |
| 11 | DRY | LONG_FLIGHT | WATER, WALKING, SHOPPING |
| 12 | DRY | LONG_FLIGHT | |

## 18. 방콕 · 국제

별칭 키: 방콕, bangkok

| 월 | 날씨 | 환경 | 활동 |
|---:|---|---|---|
| 1 | STRONG_SUN, DRY | | |
| 2 | STRONG_SUN, DRY | MOSQUITO | |
| 3 | HOT, RAINY | | |
| 4 | HOT, STRONG_SUN | MOSQUITO | WATER |
| 5 | HOT, RAINY, STRONG_SUN | MOSQUITO | WATER |
| 6 | HOT, RAINY | | |
| 7 | HOT, RAINY, STRONG_SUN | MOSQUITO, DRESS_CODE | |
| 8 | HOT, RAINY, STRONG_SUN | MOSQUITO, TAP_WATER | |
| 9 | HOT, RAINY | MOSQUITO, TAP_WATER | |
| 10 | HOT, RAINY | MOSQUITO | |
| 11 | HOT, RAINY, STRONG_SUN | MOSQUITO | WATER |
| 12 | STRONG_SUN, DRY | MOSQUITO, TAP_WATER | WATER, SHOPPING |

## 19. 푸껫 · 국제

별칭 키: 푸껫, 푸켓, phuket

| 월 | 날씨 | 환경 | 활동 |
|---:|---|---|---|
| 1 | STRONG_SUN, DRY | MOSQUITO | WATER |
| 2 | HOT, RAINY, STRONG_SUN | MOSQUITO | WATER |
| 3 | HOT | MOSQUITO | WATER |
| 4 | HOT | | WATER |
| 5 | HOT, RAINY, STRONG_SUN | MOSQUITO | WATER |
| 6 | HOT, RAINY, STRONG_SUN | MOSQUITO | WATER |
| 7 | HOT, RAINY, STRONG_SUN | MOSQUITO | WATER |
| 8 | HOT, RAINY, STRONG_SUN | MOSQUITO, LONG_FLIGHT | WATER |
| 9 | RAINY, STRONG_SUN | MOSQUITO | WATER |
| 10 | HOT | MOSQUITO | WATER |
| 11 | RAINY | MOSQUITO | WATER |
| 12 | COLD | | |

## 20. 세부 · 국제

별칭 키: 세부, 막탄, cebu, mactan

| 월 | 날씨 | 환경 | 활동 |
|---:|---|---|---|
| 1 | | | WATER |
| 2 | STRONG_SUN | | WATER |
| 3 | HOT | MOSQUITO | WATER |
| 4 | HOT | | WATER |
| 5 | HOT, RAINY | MOSQUITO | WATER |
| 6 | HOT, RAINY | MOSQUITO | WATER |
| 7 | HOT, RAINY, STRONG_SUN | MOSQUITO | WATER |
| 8 | HOT, RAINY, STRONG_SUN | MOSQUITO | WATER |
| 9 | RAINY | MOSQUITO | WATER, WALKING |
| 10 | STRONG_SUN | | WATER |
| 11 | HOT, RAINY, STRONG_SUN | MOSQUITO | WATER |
| 12 | DRY | MOSQUITO | WATER, WALKING |

## 21. 보라카이 · 국제

별칭 키: 보라카이, boracay

| 월 | 날씨 | 환경 | 활동 |
|---:|---|---|---|
| 1 | HOT | MOSQUITO | WATER |
| 2 | STRONG_SUN | | WATER |
| 3 | HOT | MOSQUITO | WATER |
| 4 | HOT, STRONG_SUN | MOSQUITO | WATER |
| 5 | HOT | MOSQUITO | WATER |
| 6 | HOT, RAINY | MOSQUITO, TAP_WATER | WATER |
| 7 | HOT, RAINY | MOSQUITO | WATER |
| 8 | HOT, RAINY, STRONG_SUN | MOSQUITO | WATER |
| 9 | HOT, RAINY | MOSQUITO, LONG_FLIGHT | WATER |
| 10 | HOT, RAINY, STRONG_SUN | MOSQUITO | WATER |
| 11 | HOT, STRONG_SUN | | WATER |
| 12 | RAINY | MOSQUITO | WATER |

## 22. 발리 · 국제

별칭 키: 발리, 덴파사르, 꾸따, 우붓, bali, denpasar

| 월 | 날씨 | 환경 | 활동 |
|---:|---|---|---|
| 1 | HOT, RAINY, STRONG_SUN | MOSQUITO | WATER |
| 2 | HOT, STRONG_SUN | MOSQUITO | WATER |
| 3 | HOT, RAINY, STRONG_SUN | MOSQUITO | WATER |
| 4 | HOT, RAINY, STRONG_SUN | MOSQUITO | WATER |
| 5 | HOT, RAINY, STRONG_SUN | MOSQUITO | WATER, WALKING |
| 6 | HOT, RAINY, STRONG_SUN | MOSQUITO | WATER |
| 7 | HOT, RAINY, STRONG_SUN | MOSQUITO | WATER |
| 8 | HOT, RAINY, STRONG_SUN | MOSQUITO | WATER |
| 9 | HOT, RAINY | MOSQUITO | WATER |
| 10 | HOT, RAINY, STRONG_SUN | MOSQUITO | WATER |
| 11 | HOT, RAINY, STRONG_SUN | MOSQUITO | WATER |
| 12 | HOT, RAINY, STRONG_SUN | MOSQUITO | WATER, WALKING |

## 23. 코타키나발루 · 국제

별칭 키: 코타키나발루, 코타, kotakinabalu

| 월 | 날씨 | 환경 | 활동 |
|---:|---|---|---|
| 1 | HOT, RAINY | MOSQUITO | WATER, DRIVE |
| 2 | STRONG_SUN | MOSQUITO | WATER |
| 3 | HOT, RAINY | MOSQUITO, TAP_WATER | WATER |
| 4 | RAINY | MOSQUITO | WATER |
| 5 | | MOSQUITO | WATER |
| 6 | RAINY | MOSQUITO | WATER |
| 7 | HOT, RAINY | MOSQUITO | WATER, DRIVE |
| 8 | HOT, RAINY | MOSQUITO | WATER |
| 9 | HOT, RAINY | MOSQUITO | WATER |
| 10 | HOT, RAINY | MOSQUITO | WATER |
| 11 | RAINY | MOSQUITO | WATER |
| 12 | HOT, RAINY | MOSQUITO | WATER |

## 24. 싱가포르 · 국제

별칭 키: 싱가포르, 싱가폴, singapore

| 월 | 날씨 | 환경 | 활동 |
|---:|---|---|---|
| 1 | | | WALKING, SHOPPING |
| 2 | HOT, RAINY | MOSQUITO | |
| 3 | HOT, RAINY | MOSQUITO, TAP_WATER | WATER, WALKING, SHOPPING |
| 4 | HOT, STRONG_SUN | MOSQUITO, DRESS_CODE | |
| 5 | HOT, RAINY, STRONG_SUN | MOSQUITO | WATER |
| 6 | HOT, RAINY | MOSQUITO | |
| 7 | HOT, RAINY, STRONG_SUN | MOSQUITO, TAP_WATER | WATER |
| 8 | HOT, RAINY, STRONG_SUN | MOSQUITO | WATER, SHOPPING |
| 9 | HOT, RAINY | | |
| 10 | HOT, RAINY, STRONG_SUN | MOSQUITO | WATER |
| 11 | HOT, RAINY | TAP_WATER | WALKING, SHOPPING |
| 12 | HOT, STRONG_SUN | | |

## 25. 타이베이 · 국제

별칭 키: 타이베이, 타이페이, 대만, taipei, taiwan

| 월 | 날씨 | 환경 | 활동 |
|---:|---|---|---|
| 1 | | DRESS_CODE | WALKING, SHOPPING |
| 2 | RAINY, TEMP_GAP | DRESS_CODE | |
| 3 | | | WALKING, SHOPPING |
| 4 | | | WALKING, SHOPPING |
| 5 | HOT, RAINY | MOSQUITO, TAP_WATER | |
| 6 | HOT, RAINY, STRONG_SUN | MOSQUITO, TAP_WATER | WALKING, SHOPPING |
| 7 | HOT, RAINY, STRONG_SUN | MOSQUITO | |
| 8 | HOT, RAINY, STRONG_SUN | MOSQUITO | WATER |
| 9 | RAINY | MOSQUITO | |
| 10 | DRY | | WALKING, SHOPPING |
| 11 | | | WALKING, SHOPPING, DRIVE |
| 12 | COLD, RAINY, TEMP_GAP | MOSQUITO | |

## 26. 홍콩 · 국제

별칭 키: 홍콩, hongkong

| 월 | 날씨 | 환경 | 활동 |
|---:|---|---|---|
| 1 | COLD, RAINY, TEMP_GAP, STRONG_SUN | MOSQUITO | |
| 2 | DRY | | WATER, WALKING, SHOPPING |
| 3 | | TAP_WATER | WALKING, SHOPPING, THEME_PARK |
| 4 | | | WATER, WALKING, SHOPPING, THEME_PARK |
| 5 | HOT, RAINY, STRONG_SUN | MOSQUITO | WATER |
| 6 | HOT, RAINY | MOSQUITO | |
| 7 | HOT, RAINY | MOSQUITO | |
| 8 | HOT, RAINY, STRONG_SUN | MOSQUITO | WATER |
| 9 | HOT, RAINY, TEMP_GAP | MOSQUITO | |
| 10 | | | WALKING, SHOPPING |
| 11 | DRY | MOSQUITO | WATER, WALKING, SHOPPING |
| 12 | COLD, RAINY | TAP_WATER, DRESS_CODE | |

## 27. 상하이 · 국제

별칭 키: 상하이, 상해, shanghai

| 월 | 날씨 | 환경 | 활동 |
|---:|---|---|---|
| 1 | COLD | | |
| 2 | COLD, DRY | | |
| 3 | TEMP_GAP | | |
| 4 | | MOSQUITO | WALKING, SHOPPING |
| 5 | | | WALKING, SHOPPING |
| 6 | HOT, RAINY, TEMP_GAP, STRONG_SUN | MOSQUITO | |
| 7 | HOT, RAINY | MOSQUITO | |
| 8 | HOT, RAINY, STRONG_SUN | MOSQUITO | WATER |
| 9 | RAINY | MOSQUITO | |
| 10 | | DRESS_CODE | WALKING, SHOPPING |
| 11 | COLD | | |
| 12 | COLD, DRY | | |

## 28. 칭다오 · 국제

별칭 키: 칭다오, 청도, qingdao

| 월 | 날씨 | 환경 | 활동 |
|---:|---|---|---|
| 1 | DRY | DRESS_CODE | |
| 2 | COLD, RAINY | | |
| 3 | DRY | DUST | |
| 4 | | | WATER |
| 5 | | MOSQUITO | WATER, WALKING |
| 6 | HOT, RAINY | MOSQUITO | WATER, WALKING |
| 7 | HOT, RAINY, STRONG_SUN | MOSQUITO | WATER |
| 8 | HOT, RAINY, STRONG_SUN | MOSQUITO | WATER |
| 9 | RAINY, STRONG_SUN | MOSQUITO | |
| 10 | | MOSQUITO | WATER, WALKING, SHOPPING |
| 11 | | | WALKING, SHOPPING |
| 12 | COLD, RAINY, TEMP_GAP | | |

## 29. 괌 · 국제

별칭 키: 괌, guam

| 월 | 날씨 | 환경 | 활동 |
|---:|---|---|---|
| 1 | HOT, STRONG_SUN | MOSQUITO | WATER |
| 2 | HOT, STRONG_SUN | | WATER |
| 3 | HOT, STRONG_SUN | MOSQUITO | WATER |
| 4 | HOT, STRONG_SUN | | WATER |
| 5 | HOT, RAINY | MOSQUITO | WATER |
| 6 | HOT, RAINY, STRONG_SUN | MOSQUITO | WATER |
| 7 | HOT, RAINY, STRONG_SUN | MOSQUITO | WATER |
| 8 | HOT, RAINY, STRONG_SUN | MOSQUITO, DRESS_CODE | WATER |
| 9 | HOT, RAINY | MOSQUITO | WATER |
| 10 | HOT, RAINY, STRONG_SUN | MOSQUITO | WATER |
| 11 | HOT | MOSQUITO | WATER |
| 12 | HOT, STRONG_SUN | MOSQUITO | WATER |

## 30. 사이판 · 국제

별칭 키: 사이판, saipan

| 월 | 날씨 | 환경 | 활동 |
|---:|---|---|---|
| 1 | HOT, STRONG_SUN | MOSQUITO | WATER |
| 2 | STRONG_SUN | MOSQUITO | WATER |
| 3 | HOT | MOSQUITO | WATER |
| 4 | HOT, STRONG_SUN | MOSQUITO | WATER |
| 5 | HOT, STRONG_SUN | MOSQUITO | WATER |
| 6 | HOT, RAINY | MOSQUITO | WATER |
| 7 | HOT, RAINY, STRONG_SUN | MOSQUITO | WATER |
| 8 | HOT, RAINY | MOSQUITO, LONG_FLIGHT | WATER |
| 9 | HOT, RAINY | MOSQUITO | WATER |
| 10 | HOT | MOSQUITO | WATER |
| 11 | HOT, RAINY | | WATER |
| 12 | HOT, RAINY | MOSQUITO | WATER |
