# 운영의 AI는 OpenAI를 직접 부른다

운영은 SSAFY GMS를 거치지 않고 OpenAI Responses API를 바로 부른다. [ADR 0008](0008-ai-provider-gms.md)의 환경 변수 중 `OPENAI_BASE_URL`을 `https://api.openai.com/v1`로, `OPENAI_API_KEY`를 OpenAI에서 발급한 키로 바꾸고 모델과 코드는 그대로 둔다. 2026-12-24에 GMS 키의 토큰이 떨어졌고 로컬·검증·운영이 같은 키를 쓰고 있어서, 개발에서 쓴 토큰이 운영의 AI까지 멈출 수 있었다.

## Consequences

- 운영 키와 개발·검증 키를 나눈다. 평가나 시험이 운영의 한도를 쓰지 않는다.
- 비용은 OpenAI 계정으로 청구된다. 서버의 월 3만 원 상한과 함께 OpenAI 쪽 사용 한도도 건다.
- 정보를 받는 업체에서 SSAFY가 빠진다. 보내는 정보는 그대로다. 처리방침과 전송 안내는 운영을 바꾸는 날 함께 배포한다.
- 개발에서는 GMS를 쓸 수 있다. `OPENAI_BASE_URL`을 비우면 GMS 주소가 기본값이다. 운영은 이 주소를 반드시 적는다.
