# 여행방 주소와 API에는 DB 순번 대신 무작위 공개 ID를 쓴다

여행방 ID는 50씩 할당하는 DB 순번(`trip_seq`)이라, 주소 `/trips/37`만 보고도 누적 방 수와 두 시점 사이에 만들어진 방 수를 짐작할 수 있다. 멤버가 아니면 404라 남의 방이 열리지는 않지만([#304](../log.md)), 드러낼 이유가 없는 정보다. 그래서 `trip`에 공개 ID 칸(`public_id`)을 더하고, 주소·API 경로·응답에는 그것만 쓴다. 내부 FK와 조인은 지금처럼 `bigint` `id`다.

- **형식:** 무작위 9바이트(72비트)를 base64url로 쓴 12자(`[A-Za-z0-9_-]{12}`). 초대 토큰과 같은 인코더다. 비밀이 아니라 멤버 확인이 막으므로 초대 토큰처럼 128비트까지는 두지 않는다. 100만 방에서도 겹칠 확률은 약 1e-10이라 다시 뽑지 않고 `UNIQUE`만 건다.
- **만드는 곳:** 애플리케이션이 `Trip`을 만들 때 `SecureRandom`으로 만든다. 만든 직후 응답(`CreateTripResponse`)에 바로 내야 하므로 insert 뒤 다시 읽지 않는다. DB에도 같은 모양의 기본값(`gen_random_uuid()`의 무작위 바이트)을 두어 마이그레이션의 기존 행 채우기와 SQL로 직접 넣는 행에 쓴다.
- **바꾸는 곳:** `/trips/{tripId}/**`의 멤버 확인 인터셉터가 공개 ID로 방을 찾아 멤버인지 보고, 경로 변수를 내부 ID로 바꿔 컨트롤러에 넘긴다. 컨트롤러와 서비스는 내부 ID만 다룬다. 모양이 틀리거나 없는 공개 ID(옛 숫자 주소 포함)는 멤버가 아닌 방과 같은 404 `TRIP_NOT_FOUND`다.

## Considered Options

- **Sqids·Hashids로 순번 인코딩:** 칸을 더하지 않아도 되지만 풀 수 있는 난독화이고, 키가 바뀌면 모든 주소가 깨진다.
- **주소에서 방 ID를 빼기(세션에 지금 방):** 새로고침, 주소 공유, 내 여행에서 방 옮기기와 맞지 않는다.
- **UUID(36자):** 겹침 걱정은 없지만 주소가 길고, 72비트로 충분하다.
- **DB 기본값만으로 만들기:** 순번 ID를 배치로 받는 JPA에서 insert 뒤 공개 ID를 다시 읽어야 한다.

## Consequences

- 명세의 경로 `{tripId}`와 방 ID를 내보내는 응답 필드(`CreateTripResponse.tripId`, `JoinTripResponse.tripId`, `MeResponse.lastTripId`, `InvitePreviewResponse`·`InviteMembersResponse.joinedTripId`, `TripSummary.id`)가 string이 된다. 프론트와 함께 배포해야 하는 깨지는 변경이다.
- 실제 사용자가 거의 없을 때 바꾸므로 숫자 ID를 한동안 같이 받지 않고, 이미 퍼진 숫자 주소는 돌려보내지 않고 404다.
- 짐·지출·멤버 ID는 여전히 서비스 전체 순번이다. 방 안에서만 쓰이고 방 ID와 함께 찾으므로 이번에는 바꾸지 않는다.
- 모든 여행방 요청이 공개 ID로 방을 한 번 찾는다. 멤버 확인과 같은 쿼리(`trip`·`member` 조인, `public_id` UNIQUE 인덱스)라 요청당 쿼리 수는 그대로다.
