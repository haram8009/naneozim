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

`main`에서 CI를 통과한 서비스는 ARM64 이미지를 GHCR에 올린다. 서버에는 해당 실행이 만든 **이미지 digest**를 전달한다. 백엔드 배포만 Compose·Nginx 설정과 Swagger 문서를 반영한다. 두 배포는 같은 서버 잠금을 사용하므로 이미지 빌드는 병렬로 실행하고 서버 반영은 한 번에 하나씩 실행한다.

서버의 배포 사용자에게 Docker Compose, `flock`, `curl`, `jq`가 필요하다. 전환 전에 기존 방식의 프론트·백엔드 배포가 모두 끝났는지 확인한다. 이후 frontend·backend·Nginx를 띄운 상태에서 `.env`의 `PUBLIC_ORIGIN`이 공개 HTTPS 주소인지 확인한다. 처음 시작할 때 공개 주소를 검사하고 현재 이미지와 설정을 복구 기준으로 보관한다. 이후 `docker-compose.override.yml`은 배포 스크립트가 관리한다.

1. GitHub Actions가 운영 파일을 임시 경로에 전송한다. 서버에서 Compose를 파싱하고 백엔드 배포라면 Nginx 설정도 검사한다.
2. 새 이미지를 받은 뒤 대상 컨테이너를 교체하고 Compose 헬스 체크를 기다린다. 공통 설정을 반영할 때는 백엔드·프론트·Nginx를 맞춘다. DB·터널 자체의 구성 변경은 별도 점검에서 적용한다.
3. 공개 HTTPS의 `/`와 `/api/actuator/health`를 확인한다. API 응답은 `UP`이어야 한다.
4. 검사에 성공하면 이미지와 설정을 정상 릴리스로 기록한다. 실패하면 이전 정상 릴리스를 적용하고 공개 주소를 다시 검사한다. 복구에 성공해도 원래 배포는 실패로 표시한다.

[배포 실패 알림](../.github/workflows/deploy-notify.yml)은 원래 실행 링크를 보낸다. 실행에서 결과가 기록된 경우 Discord에서도 배포 SHA와 복구 상태를 확인할 수 있다. 이미지 digest는 배포 실행 로그에 남는다. 잠금이 풀리기 전에 실행이 중단된 경우 다음 배포는 기록된 정상 릴리스를 먼저 복구한다. `.deploy/last-good`과 `.deploy/previous`에는 마지막 정상 릴리스와 그 직전 릴리스 디렉터리 이름이 들어 있다.

Flyway 변경은 머지 전에 새 스키마에서 직전 앱의 읽기·쓰기가 가능한지 확인한다. 호환되지 않는 변경은 호환 기간을 두고 나눠 배포한다. 별도 점검 시간과 DB 복구 절차를 정한 경우에만 한 번에 적용한다. 앱 이미지를 되돌려도 적용된 DB 마이그레이션은 남는다.

### 수동

- 기존 환경의 재배포는 Actions에서 `main`을 선택해 실행한다.
- 새 서버는 Compose와 Nginx 파일을 복사하고 DB·앱·Nginx를 먼저 띄운다. 임시 터널을 쓰는 환경은 `docker compose --profile tunnel up -d`로 시작할 수 있다.
- 자동 복구까지 실패하면 배포 로그에 나온 `.deploy/release.*` 스냅샷을 확인한다. 배포가 실행 중이지 않을 때 운영 파일을 해당 스냅샷의 Compose·override·Nginx·Swagger 파일로 맞춘다. `docker compose up -d --wait backend frontend` 후 Nginx 설정 검사와 재시작, 공개 HTTPS 검사를 한다. 이전 릴리스의 이미지가 로컬에 없으면 스냅샷에 기록된 digest를 GHCR에서 받는다.

배포가 정상일 때만 이 저장소 라벨이 붙은 dangling 이미지를 정리한다.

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

## PostgreSQL 외부 백업과 복원

운영 서버와 다른 저장소에 PostgreSQL 덤프를 매일 보낸다. S3 호환 버킷의 백업 전용 prefix에 **7일 만료 정책**을 설정하고, 서버의 업로드 자격 증명은 해당 prefix의 쓰기 권한만 준다. 복원에는 그 prefix의 읽기 권한을 따로 사용한다. 운영 버킷이나 권한이 준비되면 아래 절차를 적용한다.

1. 운영 서버의 Compose 파일 옆에 `backup-postgres.sh`를 복사한다. 배포 스크립트와 같은 계정으로 실행하고 AWS CLI를 설치한다.
2. 백업 전용 설정 파일을 `chmod 600`으로 보호한 뒤 다음 환경변수를 설정한다. AWS 인증은 해당 계정의 AWS CLI 자격 증명이나 런타임 IAM으로 설정한다.

   ```sh
   export BACKUP_S3_URI=s3://bucket-name/naneozim/postgres
   export BACKUP_S3_ENDPOINT_URL=https://s3-compatible.example   # 일반 AWS S3에서는 생략
   export BACKUP_DISCORD_WEBHOOK_URL=                            # 운영 알림 웹후크
   ```

3. 백업을 먼저 수동 실행해 업로드와 오류 알림을 확인한다. 실행할 때 설정 파일을 읽도록 운영 계정의 cron에 등록한다. 다음은 서버 시간대 기준 매일 03:15 실행하는 예다. cron의 기본 PATH에 AWS CLI와 Docker가 없다면 명령 시작 전에 실제 설치 경로를 PATH에 넣는다.

   ```cron
   15 3 * * * . /path/to/backup.env && /bin/bash /path/to/naneozim/backup-postgres.sh
   ```

4. 운영 DB와 별개인 PostgreSQL 17에 복원한다. 버킷에서 덤프를 내려받고 대상이 빈 DB인지 확인한 뒤 실행한다. S3 호환 저장소라면 다운로드할 때도 같은 endpoint를 지정한다. 복원된 여행방·지출 데이터를 조회해서 검증하고, 시험 날짜와 사용한 덤프 시각을 #14에 기록한다. 운영 자료를 사용한 테스트 DB와 로컬 덤프는 검증 후 정리한다.

   ```sh
   aws s3 cp s3://bucket-name/naneozim/postgres/naneozim-YYYYMMDDTHHMMSSZ.dump ./restore.dump
   pg_restore --exit-on-error --no-owner --no-privileges --dbname="$RESTORE_DATABASE_URL" ./restore.dump
   ```

5. 자동 실행 한 번이 끝난 뒤에도 새 객체가 버킷에 들어왔는지 확인한다. 구성상 하루 한 번 백업하므로 정상 일정 기준 마지막 백업 이후의 쓰기는 복구되지 않을 수 있다.

5xx 알림은 운영 상태 감시에서 다룬다.
