# AI 모델은 SSAFY GMS를 거쳐 OpenAI Responses API로 부른다

> 2026-12-24에 운영은 OpenAI 직접 호출로 바꿨다([ADR 0011](0011-openai-direct.md)). 개발에서는 지금도 GMS를 쓸 수 있다.

여행지 태그 고르기(T)와 짐 이름 후보 찾기(N)는 SSAFY에서 발급한 GMS 키로 GMS를 거쳐 OpenAI Responses API를 부른다. 팀이 이미 받은 키라 따로 결제 계정을 만들지 않아도 되고, GMS는 OpenAI와 같은 요청·응답 형식을 주소만 바꿔 받는다(`https://gms.ssafy.io/gmsapi/api.openai.com/v1/responses`). 주소·키·모델은 환경 변수 `OPENAI_BASE_URL`·`OPENAI_API_KEY`·`PACKING_MODEL`로 주입한다. OpenAI 직접 키로 바꿀 때는 두 값만 바꾸고 코드는 고치지 않는다.

## Consequences

- 쓸 수 있는 모델은 GMS 목록이 정한다. 평가 대상은 그 목록에서 고른다([결정 대기](../open.md)).
- 비용은 토큰 단가가 아니라 GMS 할당량과 호출 제한으로 본다. 할당량을 넘으면 실패와 같게 기본 짐으로 진행한다.
- 보내는 데이터는 그대로다(여행지는 목적지·국내/국제·월, 이름 매칭은 짐 이름과 사전). 다만 요청이 SSAFY를 한 번 더 거치므로 외부 처리 안내에 GMS를 함께 적는다.
- GMS 키는 SSAFY 과정 기간에 묶여 있을 수 있다. 과정이 끝난 뒤에도 운영하면 OpenAI 직접 키로 바꾼다. 바꾸는 시점은 [결정 대기](../open.md)에 둔다.
- 구조화 출력(strict json_schema)과 `store=false`가 GMS를 거쳐도 그대로 되는지 T05에서 가짜 클라이언트 테스트와 별도로 실제 요청 한 번으로 확인한다.
