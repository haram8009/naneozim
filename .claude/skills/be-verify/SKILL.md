---
name: be-verify
description: naneozim 백엔드 변경을 테스트와 실제 서버 요청으로 확인하고 증거를 남긴다. 이슈의 정상·오류 경우(400/401/403/404/409)를 curl로 부른다. /be-issue의 ④ 단계이고 따로도 쓴다.
---

# be-verify: 실제로 확인

**`verification-before-completion` 스킬을 불러 그 규칙대로 진행한다.** 확인하지 않은 것을 "된다"고 쓰지 않는다. 앱 띄우는 방법이 막히면 `run` 스킬을 쓴다.

## 1. 테스트

```bash
./gradlew check
```

실패하면 여기서 멈추고 `be-tdd`로 돌아간다.

## 2. 서버 띄우기

로컬 실행 방법은 [backend/README.md](../../../backend/README.md)를 따른다(DB, 환경 변수). 백그라운드로 띄우고 준비될 때까지 기다린다.

## 3. 요청

이슈에서 구현한 operation마다 curl로 부른다. 로그인이 필요한 요청은 README의 테스트 세션 방법을 쓴다.

- 정상 경우 1개 이상
- 이슈와 api.md의 오류 경우마다 1개: 입력 오류 400, 비로그인 401, 권한 없음 403, 비멤버·남의 짐 404, 충돌 409(`latest` 포함)
- 응답 본문이 명세의 모양인지(`code`, `message`, `latest`)

## 4. 정리

서버를 끈다. 증거를 표로 남긴다. 이 표는 `be-pr`의 '확인한 방법'에 들어간다.

```
| 요청 | 기대 | 실제 |
|---|---|---|
| POST /api/trips/1/items (빈 이름) | 400 INVALID_INPUT | 400 INVALID_INPUT |
```

## 끝난 기준

- `./gradlew check` 통과 결과가 있다.
- 구현한 operation마다 정상·오류 경우의 실제 응답이 표에 있다.
- 기대와 다른 줄이 없다. 있으면 `be-tdd`로 돌아갔다.
