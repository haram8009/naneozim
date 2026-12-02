# DB는 PostgreSQL을 쓴다

팀은 SSAFY 실습에서 MySQL을 써 왔지만 PostgreSQL 17을 고른다. 세 가지 이유가 있다. 첫째, "나가지 않은 멤버끼리 이름이 겹치지 않는다"는 규칙을 부분 유니크 인덱스(`UNIQUE (trip_id, name) WHERE left_at IS NULL`)로 DB가 직접 보장할 수 있다. MySQL에는 부분 인덱스가 없어 애플리케이션에서 검사해야 하고, 동시 요청에 뚫린다. 둘째, JPA에서 시퀀스로 ID를 만들 수 있어 기본 목록처럼 여러 행을 저장할 때 배치 insert가 된다. MySQL의 `IDENTITY` 방식에서는 Hibernate가 배치 insert를 하지 않는다. 셋째, EC2 한 대에 Nginx, Spring, DB를 함께 올리는데 기본 메모리 사용량이 MySQL 8보다 작고, DDL도 트랜잭션 안에서 실행되어 마이그레이션이 중간에 실패해도 반쯤 바뀐 상태로 남지 않는다.

## Considered Options

- **MySQL 8:** 익숙하다는 것 말고는 이 앱에서 나은 점이 없었다.

## Consequences

- MVCC와 VACUUM 동작을 팀이 공부해야 한다.
