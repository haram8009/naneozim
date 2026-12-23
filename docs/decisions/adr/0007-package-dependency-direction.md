# 백엔드 패키지는 한 방향으로만 의존하고, 여러 패키지를 묶는 흐름은 맨 위에 둔다

12/18 API를 그려 보니 패키지끼리 서로를 부르는 곳이 셋 나왔다. 여행방 만들기와 참여는 trip·member·invite·item을 한꺼번에 만들고, item은 trip(노선)과 member(담당자)를 본다. 지출 등록은 짐을 확인하고, 짐 삭제와 '새로 사야 해요' 변경은 구매 지출이 있는지 본다. 홈·내 짐·다른 멤버의 짐은 여섯 패키지를 읽어 보는 사람 기준으로 조립한다([ADR 0004](0004-viewer-scoped-responses.md)). 그대로 두면 순환 의존이 생기고, 조립 코드가 여기저기 흩어진다.

그래서 다음처럼 정한다.

- 패키지를 넘는 엔티티 참조는 ID로만 한다. JPA 연관관계는 패키지 안에서만 쓴다.
- 의존은 아래 방향으로만 한다: `withdrawal` → `onboarding`·`view` → `recommendation` → `settlement` → `expense` → `carriage` → `favorite` → `item` → `baggage` → `invite` → `member` → `trip` → `reference`. `auth`는 `member`만 본다.
- 여행방 만들기와 참여는 맨 위 `onboarding`의 서비스가 아래 패키지를 차례로 불러 한 트랜잭션에서 처리한다.
- item이 구매 지출이 있는지 알아야 하는 곳은 item에 인터페이스(포트)를 두고 expense가 구현한다.
- 회원 탈퇴는 `onboarding` 위의 `withdrawal`이 맡는다(#470). 나가기 규칙(`onboarding`의 `TripLeave`)과 카카오 연결 해제(`auth`)를 부르고, 여러 패키지의 개인 기록은 `retention`처럼 SQL로 한 트랜잭션에서 지운다. 아무도 `withdrawal`을 부르지 않는다.
- 보는 사람 기준 응답 조립기는 `view`에 모은다.

## Considered Options

- **같은 트랜잭션 안의 Spring 이벤트:** 아래 패키지가 이벤트를 내고 위 패키지가 받아 순환을 끊는다. 결합은 느슨하지만 호출 순서가 코드에 드러나지 않아, 두 명이 2주 안에 만들고 디버깅하기에 불리하다.
- **패키지 규칙 없이 서로 직접 호출:** 처음에는 빠르지만 순환이 생기면 테스트와 분리가 어려워진다.

## Consequences

- 패키지 목록에 `onboarding`, `view`, `withdrawal`이 더해진다([tech-stack](../../plan/tech-stack.md)).
- 의존 방향은 ArchUnit 같은 테스트로 지키게 할 수 있다(선택).
