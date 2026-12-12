# infra

OCI 서버(Ampere A1, arm64, Ubuntu) 한 대에 Docker Compose로 Nginx · Spring · PostgreSQL을 올린다([tech-stack 운영](../docs/plan/tech-stack.md#운영)). 프론트와 API는 같은 주소를 쓰고, Nginx가 `/api`는 backend로, 나머지는 frontend로 넘긴다([ADR 0003](../docs/decisions/adr/0003-session-cookie-over-jwt.md)).

| 파일 | 내용 |
|---|---|
| [`docker-compose.yml`](docker-compose.yml) | `db`(PostgreSQL 17, 볼륨 `db-data`), `backend`·`frontend`(GHCR 이미지), `nginx`, `tunnel`(profile로 켠다) |
| [`nginx/default.conf`](nginx/default.conf) | `/api` → backend, `/docs/` → Swagger 페이지, 나머지 → frontend |
| [`docs/`](docs/) | 서버 Swagger 페이지(`index.html`, `swagger-initializer.js`). 배포 때 `backend/openapi.yaml`과 함께 서버의 `docs/`로 복사한다 |
| [`.env.example`](.env.example) | 서버의 `.env`에 넣을 이름. `.env`는 커밋하지 않는다 |
| [`../backend/Dockerfile`](../backend/Dockerfile) | 백엔드 이미지(Gradle 빌드 → JRE 21, root 아닌 사용자) |
| [`../frontend/Dockerfile`](../frontend/Dockerfile) | 프론트 이미지(Vite 빌드 → Nginx 정적 파일, 화면 주소는 `index.html`로). 저장소 루트에서 빌드한다(`openapi.yaml`로 타입을 만든다) |
| [`../.github/workflows/backend-deploy.yml`](../.github/workflows/backend-deploy.yml), [`frontend-deploy.yml`](../.github/workflows/frontend-deploy.yml) | 자동 배포 |
| [`../.github/workflows/deploy-notify.yml`](../.github/workflows/deploy-notify.yml) | main의 CI·배포가 실패하면 디스코드에 알린다 |

## HTTPS와 도메인

세션 쿠키와 `XSRF-TOKEN`이 `Secure`라서 브라우저와는 HTTPS로만 주고받는다. Nginx는 서버 밖으로 포트를 열지 않고(`127.0.0.1:8000`), 밖에서는 Cloudflare Tunnel로만 들어온다.

- **지금(SP1 폰 테스트·베타):** compose의 `tunnel` profile이 cloudflared 빠른 터널을 띄운다. 계정·도메인 없이 `https://….trycloudflare.com` 임시 주소가 생긴다.
  - 서버에서 따로 띄우지 않고 compose에 둔 것은 같은 네트워크의 `nginx`로 바로 넘기고, 스택과 함께 다시 뜨게 하려는 것이다
  - 임시 주소는 `tunnel` 컨테이너를 다시 띄울 때마다 바뀐다. 바뀌면 아래 '주소가 바뀌면'을 한다
- **주소를 고정할 때:** DuckDNS 서브도메인과 Nginx의 Let's Encrypt 인증서로 바꾼다([#58](https://github.com/haram8009/naneozim/issues/58)). 주소는 `.env`의 `PUBLIC_ORIGIN` 하나만 바꾼다.

## 서버 처음 준비 (사람이 할 일)

1. **서버에 Docker 설치:** Docker Engine과 Compose 플러그인. 배포 사용자를 `docker` 그룹에 넣는다(`sudo usermod -aG docker <사용자>` 뒤 다시 로그인). 서버가 arm64라 이미지는 arm64로 빌드한다(배포 워크플로가 arm 러너를 쓴다).
2. **폴더와 `.env`:** 배포 사용자의 홈에 `naneozim/`을 만들고(다른 곳이면 GitHub 변수 `DEPLOY_DIR`), [`.env.example`](.env.example)을 `naneozim/.env`로 복사해 값을 채운다. 비밀번호는 새로 만든다.
3. **GHCR 로그인(한 번):** 이미지가 비공개이면 `read:packages` 권한의 토큰으로 `docker login ghcr.io -u <GitHub 사용자>`를 한다. 패키지를 공개로 바꾸면 필요 없다.
4. **GitHub secrets**(저장소 Settings → Secrets and variables → Actions):

   | 이름 | 값 |
   |---|---|
   | `DEPLOY_HOST` | 서버 주소 |
   | `DEPLOY_USER` | 배포 사용자 |
   | `DEPLOY_SSH_KEY` | 그 사용자로 들어가는 개인 키(배포 전용으로 새로 만든다) |
   | `DEPLOY_KNOWN_HOSTS` | `ssh-keyscan <DEPLOY_HOST>`의 출력 |
   | `DISCORD_DEPLOY_WEBHOOK_URL` | 배포 알림 채널의 웹후크 주소(채널 설정 → 연동 → 웹후크). 없으면 알리지 않는다 |
   | 변수 `DEPLOY_DIR` (선택) | 서버의 compose 폴더. 없으면 `naneozim` |

5. **처음 띄우기:** `infra/docker-compose.yml`과 `infra/nginx/`를 `naneozim/`에 복사한 뒤 '수동 배포'의 첫 명령을 한다. 자동 배포가 한 번 돌면 이 두 파일은 워크플로가 맞춘다.
6. **카카오 콘솔:** 터널 주소(또는 도메인)로 `PUBLIC_ORIGIN`을 정하고 다음을 등록한다.
   - Redirect URI: `${PUBLIC_ORIGIN}/api/auth/kakao/callback`
   - 사이트 도메인: `${PUBLIC_ORIGIN}`
7. **도메인:** 개발 단계는 빠른 터널 주소를 쓴다. 고정은 #58(위 'HTTPS와 도메인').

### 주소가 바뀌면 (빠른 터널)

```bash
cd ~/naneozim
docker compose logs tunnel | grep -o 'https://[a-z0-9-]*\.trycloudflare\.com' | tail -1   # 새 주소
# .env의 PUBLIC_ORIGIN을 새 주소로 바꾸고, 카카오 콘솔의 Redirect URI·사이트 도메인도 바꾼다
docker compose up -d backend
```

### 터널이 주소를 못 받으면 (429)

빠른 터널은 Cloudflare가 요청 수를 제한한다. 로그에 `status 429`나 `failed to parse quick Tunnel ID`(옛 cloudflared가 429를 이렇게 찍는다)가 나오며 `tunnel`이 다시 시작하기를 되풀이하면, 다시 시작할 때마다 요청이 늘어 제한이 길어진다. 멈추고 1~2분 기다린 뒤 한 번만 띄운다.

```bash
docker compose --profile tunnel stop tunnel
# 1~2분 뒤
docker compose --profile tunnel up -d tunnel
docker compose logs tunnel | grep -o 'https://[a-z0-9-]*\.trycloudflare\.com' | tail -1
```

## 배포

### 자동

**백엔드:** main에 머지되어 `backend-ci`(check)가 통과하면 [`backend-deploy`](../.github/workflows/backend-deploy.yml)가 다음을 한다. `backend-ci`는 `backend/**`·`infra/**`가 바뀔 때 돈다.

1. `backend/` 이미지를 `ghcr.io/haram8009/naneozim-backend:latest`와 커밋 SHA 태그로 올린다
2. 서버의 `docker-compose.yml`과 `nginx/default.conf`를 저장소 것으로 맞춘다
3. `docker compose pull backend && docker compose up -d backend`
4. backend 헬스 체크가 healthy가 될 때까지 기다린다

**프론트:** main에 머지되어 `Frontend`(check·build)가 통과하면 [`frontend-deploy`](../.github/workflows/frontend-deploy.yml)가 같은 순서로 `ghcr.io/haram8009/naneozim-frontend`를 올리고 frontend만 다시 띄운다. `Frontend`는 `frontend/**`·`backend/openapi.yaml`이 바뀔 때 돈다.

두 워크플로 모두 arm 러너에서 빌드하고(서버가 arm64), CI가 늦게 끝나 옛 이미지로 덮어쓰지 않게 그 커밋 뒤 main에 같은 경로가 또 바뀌었으면 건너뛴다(그 커밋의 배포가 돈다).

Actions 탭에서 손으로 돌릴 수도 있다(workflow_dispatch). `workflow_run`은 main에 있는 워크플로만 돌므로, 이 PR이 머지된 뒤부터 동작한다. nginx나 frontend, tunnel 설정이 바뀌면 서버에서 그 서비스도 다시 띄운다(아래).

**실패 알림:** main에서 `backend-ci`·`Frontend`가 실패하면(배포하지 않았다), 또는 `backend-deploy`·`frontend-deploy`가 실패하면 [`deploy-notify`](../.github/workflows/deploy-notify.yml)가 배포 알림 채널에 커밋과 실행 링크를 올린다. 새 push로 취소된 CI는 알리지 않는다. Actions 탭에서 `deploy-notify`를 손으로 돌리면 시험 메시지가 간다.

### 수동

```bash
cd ~/naneozim
docker compose --profile tunnel up -d                  # 처음, 또는 전부 다시
docker compose pull backend && docker compose up -d backend   # backend만 (frontend도 같은 방식)
docker compose up -d --force-recreate nginx            # nginx 설정을 바꿨을 때
BACKEND_IMAGE=ghcr.io/haram8009/naneozim-backend:previous docker compose up -d backend     # 바로 전 버전으로 되돌리기(서버에 있어 받지 않는다)
BACKEND_IMAGE=ghcr.io/haram8009/naneozim-backend:<커밋 SHA> docker compose up -d backend   # 그보다 전으로 되돌리기(GHCR에서 받는다). FRONTEND_IMAGE도 같은 방식
```

되돌린 뒤 다음 자동 배포는 다시 `latest`를 띄운다. `.env`에 `BACKEND_IMAGE`를 적어 두면 자동 배포도 그 이미지를 받으려 하므로 되돌릴 때는 위처럼 명령 앞에만 붙인다.

### 이미지 정리

배포가 healthy가 되면 워크플로가 우리 라벨(`org.opencontainers.image.source=https://github.com/haram8009/naneozim`, 두 Dockerfile)이 붙은 이름 없는 이미지만 지운다. 서비스마다 `latest`(지금)와 `previous`(배포 직전에 떠 있던 것)만 남는다. 같은 서버의 다른 프로젝트 이미지, Build Cache, 볼륨은 건드리지 않는다. 헬스 체크가 실패하면 지우지 않는다.

```bash
sudo docker system df                      # 쌓인 양
sudo docker images | grep naneozim         # latest·previous
sudo docker images -f dangling=true        # 비어 있어야 한다(라벨 전 이미지는 손으로 지운다)
```

### API 문서 (`/docs/`)

`${PUBLIC_ORIGIN}/docs/`에서 지금 배포된 백엔드와 같은 커밋의 `openapi.yaml`을 Swagger UI로 본다. 앞단 Nginx가 정적 파일로 내주고(컨테이너 없음), Swagger UI는 CDN에서 버전과 무결성 해시를 고정해 불러온다.

- **Try it out:** 같은 브라우저에서 `${PUBLIC_ORIGIN}`으로 카카오 로그인한 뒤 쓴다. 세션 쿠키가 붙고, 바꾸는 요청에는 `XSRF-TOKEN` 쿠키 값을 `X-XSRF-TOKEN` 헤더로 붙인다. 로그인하지 않으면 401 `UNAUTHENTICATED`
- **실제 데이터를 바꾼다.** 베타 사용자의 방이 아니라 시험용 방에서 쓴다
- 명세에 `x-not-implemented: true`가 붙은 operation은 `[아직 구현 안 됨]`으로 보이고, 부르면 404다
- `backend-deploy`가 파일을 복사하고 nginx를 맞춘다(`up -d nginx`, `nginx -t`, `nginx -s reload`). 손으로 할 때:

```bash
cd ~/naneozim && docker compose up -d nginx && docker compose exec nginx nginx -s reload
```

### 확인과 로그

```bash
curl -s http://127.0.0.1:8000/api/actuator/health      # {"status":"UP",…}
curl -s "$PUBLIC_ORIGIN/api/me"                         # 로그인 없이 401 UNAUTHENTICATED
docker compose ps
docker compose logs -f --tail 200 backend              # nginx, db, tunnel도 같은 방식
```

헬스 체크는 로그인 없이 열린 유일한 운영 주소다. DB 같은 세부는 내보내지 않는다.

## 로컬에서 확인

```bash
docker build -t naneozim-backend:local backend
docker build -f frontend/Dockerfile -t naneozim-frontend:local .
cd infra && cp .env.example .env    # DB_PASSWORD, KAKAO_CLIENT_ID 아무 값, PUBLIC_ORIGIN=http://localhost:8000
printf 'BACKEND_IMAGE=naneozim-backend:local\nFRONTEND_IMAGE=naneozim-frontend:local\n' >> .env
docker compose up -d && curl -s http://localhost:8000/api/actuator/health
docker compose down -v               # 볼륨까지 지운다
```

frontend가 떠 있지 않으면 `/`는 502다. `/api`는 그대로 동작한다.

## 정해지면 할 일

- **백업:** 하루 한 번 `pg_dump`를 서버 밖으로 옮기고 7일치를 보관한다(tech-stack 운영). 보관 위치(SSAFY S3 사용 가능 여부)가 정해지면 스크립트와 cron을 더하고 복원을 한 번 해 본다. 그 전까지는 필요할 때 손으로 한다.
  ```bash
  docker compose exec -T db pg_dump -U naneozim -Fc naneozim > naneozim-$(date +%F).dump
  ```
- **5xx 알림:** Sentry(tech-stack 모니터링)는 따로 한다.
