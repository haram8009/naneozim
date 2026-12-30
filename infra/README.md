# infra

OCI 서버(Ampere A1, arm64, Ubuntu) 한 대에 Docker Compose로 Nginx · Spring · PostgreSQL을 올린다([tech-stack 운영](../docs/plan/tech-stack.md#운영)). 프론트와 API는 같은 주소를 쓰고, Nginx가 `/api`는 backend로, 나머지는 frontend로 넘긴다([ADR 0003](../docs/decisions/adr/0003-session-cookie-over-jwt.md)).

| 파일 | 내용 |
|---|---|
| [`docker-compose.yml`](docker-compose.yml) | `db`(PostgreSQL 17, 볼륨 `db-data`), `backend`·`frontend`(GHCR 이미지), `nginx`, `tunnel`(profile로 켠다) |
| [`nginx/default.conf`](nginx/default.conf) | `/api` → backend, `/docs/` → Swagger 페이지, 나머지 → frontend |
| [`docs/`](docs/) | 서버 Swagger 페이지(`index.html`, `swagger-initializer.js`). 배포 때 `backend/openapi.yaml`과 함께 서버의 `docs/`로 복사한다 |
| [`.env.example`](.env.example) | 서버의 `.env`에 넣을 이름. `.env`는 커밋하지 않는다 |
| [`reapply-withdrawals.sql`](reapply-withdrawals.sql) | 백업을 되살린 뒤 탈퇴한 계정을 다시 지우는 SQL. [쓰는 법](#되살린-뒤-탈퇴한-계정-다시-지우기) |
| [`docker-compose.staging.yml`](docker-compose.staging.yml), [`deploy/staging.py`](deploy/staging.py) | 검증 서버의 Compose 설정과 검사·실행·종료 명령. [쓰는 법](#베타-검증-서버-격리-333) |
| [`deploy/upload.sh`](deploy/upload.sh), [`deploy/release.sh`](deploy/release.sh) | 배포 워크플로가 파일을 서버로 보내고, 서버에서 교체·검사·복구한다. [자동 배포](#자동) |
| [`deploy/withdrawals.py`](deploy/withdrawals.py) | 탈퇴한 시각과 계정 번호를 backend 로그에서 서버 파일로 옮긴다. [쓰는 법](#탈퇴한-계정-번호-남기기) |
| [`host/`](host/) | 서버 호스트 설정: [`bootstrap.sh`](host/bootstrap.sh), Caddy, iptables INPUT 규칙, PostgreSQL 백업 실행 파일과 systemd 유닛. [서버 호스트 설정](#서버-호스트-설정-bootstrapsh) |
| [`../backend/Dockerfile`](../backend/Dockerfile) | 백엔드 이미지(Gradle 빌드 → JRE 21, root 아닌 사용자) |
| [`../frontend/Dockerfile`](../frontend/Dockerfile) | 프론트 이미지(Vite 빌드 → Nginx 정적 파일, 화면 주소는 `index.html`로). 저장소 루트에서 빌드한다(`openapi.yaml`로 타입을 만든다) |
| [`../.github/workflows/backend-deploy.yml`](../.github/workflows/backend-deploy.yml), [`frontend-deploy.yml`](../.github/workflows/frontend-deploy.yml) | 자동 배포 |
| [`../.github/workflows/deploy-notify.yml`](../.github/workflows/deploy-notify.yml) | main의 CI·배포가 실패하면 디스코드에 알린다 |

## HTTPS와 도메인

운영 주소는 [naneozim.duckdns.org](https://naneozim.duckdns.org/)다. DuckDNS의 A 레코드가 OCI 서버의 공개 IP를 가리킨다. 호스트의 Caddy가 TCP 80·443을 받고 Let's Encrypt 인증서 발급과 자동 갱신을 맡는다. Caddy는 요청을 `127.0.0.1:8000`의 Compose Nginx로 넘긴다. 세션과 CSRF 쿠키는 HTTPS를 사용한다.

[`host/caddy/Caddyfile`](host/caddy/Caddyfile)과 [`host/iptables/rules.v4`](host/iptables/rules.v4)가 공개 경로를 구성하고, [`bootstrap.sh`](host/bootstrap.sh)가 서버의 `/etc/caddy/Caddyfile`과 `/etc/iptables/rules.v4`에 둔다. OCI 네트워크(보안 목록)와 호스트 방화벽 모두 TCP 80·443을 받아야 한다. OCI 쪽 규칙은 [OCI 네트워크](#oci-네트워크)의 절차로 바꾼다. 공개 TLS를 호스트에 두면 앱 배포 중 Nginx 설정과 컨테이너를 교체해도 인증서 설정을 따로 유지할 수 있다.

운영 `.env`의 `PUBLIC_ORIGIN`은 `https://naneozim.duckdns.org`이고, 카카오 앱의 REST API 키에 `https://naneozim.duckdns.org/api/auth/kakao/callback`을 등록한다. 주소를 바꿀 때는 DNS와 인증서, 두 설정을 함께 확인한다. 빠른 터널은 테스트용으로 쓸 수 있다. 운영 전환에서 홈과 API HTTP 200, Actuator `UP`, 카카오 로그인 후 기존 여행방 복귀를 확인했다. [도메인 작업 #58](https://github.com/haram8009/naneozim/issues/58)

### 전용 도메인으로 옮길 때 (#347)

도메인 소유권과 비용을 확인하고 구매 승인을 받은 뒤 진행한다. 아래는 전환 절차이며 아직 새 운영 주소로 전환하지 않았다.

1. **검증 환경에서 예행한다.** [베타 검증 서버](#베타-검증-서버-격리-333)의 전용 DB와 카카오 앱에서 합성 계정으로 방 A와 B를 만든다. A의 초대 링크를 보관하고 B를 마지막으로 연다. 주소를 바꿀 때는 같은 환경의 DB와 카카오 앱을 유지한다. 검증과 운영 사이에 초대·계정·세션을 옮기지 않는다.
2. **이전 주소를 유지한다.** 기존 DNS, Caddy 설정, `PUBLIC_ORIGIN`, 카카오 사이트 도메인과 콜백 등록 상태를 복구용으로 기록한다. 새 DNS와 HTTPS 인증서를 확인하고 같은 카카오 앱에 새 사이트 도메인과 `<새 주소>/api/auth/kakao/callback`을 등록한다. 이전 주소와 인증서, 콜백은 복귀 확인까지 유지한다.
3. **새 주소를 적용한다.** 해당 환경의 `PUBLIC_ORIGIN`을 새 HTTPS 주소로 바꾸고 해당 환경의 배포 절차로 반영한다. [Compose](docker-compose.yml)는 이 값으로 `KAKAO_REDIRECT_URI`도 만든다. 이전 호스트의 `/invites/{token}`은 목적지를 새 호스트로 고정해 같은 경로로만 보낸다. 로그인 콜백이나 쿠키를 전달하지 않는다.
4. **초대 복귀를 확인한다.** 새 브라우저 프로필에서 새 주소의 `/api/me`가 401인지 확인한다. 이전 A 초대를 열고 새 주소에서 재인증한다. 마지막으로 연 B 대신 A로 돌아오고 새로 공유한 링크는 호스트만 바뀌었는지 확인한다. 비멤버에게는 참여 전 방 ID가 보이지 않아야 한다. 카카오톡·일반 브라우저·독립 실행별로 시각, 환경, 성공 여부만 남긴다.
5. **실패하면 복구한다.** HTTPS, 헬스, 로그인, 초대 복귀 중 하나라도 실패하면 전환을 중단한다. 이전 호스트에서 새 주소로 보내는 규칙을 해제하고 기존 DNS·Caddy·카카오 등록과 `PUBLIC_ORIGIN`을 복원해 다시 배포한다. 이전 주소에서 홈 200, `/api/actuator/health`의 UP, 재인증과 A 복귀를 재확인한다. 이미지 복구만으로 DNS와 카카오 콘솔 설정은 돌아오지 않는다.

**이전 주소의 초대만 전달하기** — [Caddy 조각](host/caddy/invite-redirect.caddy)은 현재 운영 설정에서 불러오지 않는다. 전환할 때만 이전 주소의 사이트 블록 안에서 아래처럼 사용한다. 파일을 기존 Caddyfile과 같은 디렉터리에 두고 예시 주소를 승인된 새 HTTPS 원점으로 바꾼다. 새 호스트에는 이 규칙을 넣지 않는다.

```caddyfile
old.example.test {
    import invite-redirect.caddy https://new.example.test
    handle {
        respond 404
    }
}
```

저장소 루트에서 `sh infra/tests/test-invite-redirect.sh`로 검사한다. 격리된 Caddy에서 기존 발급 형식인 43자 토큰의 GET·HEAD만 임시 이동하고 쿼리는 버린다. 로그인 콜백·하위 경로·POST는 전달하지 않는다. 실제 전환 전에는 전체 설정에 대해 `caddy validate --config /etc/caddy/Caddyfile`을 실행한다.

**12/23 로컬 검증 기록** — 합성 주소 두 개로 `docker compose config`를 실행해 공개 주소별 카카오 콜백을 대조했다. [InviteDomainChangeTest](../backend/src/test/java/com/naneozim/auth/infra/InviteDomainChangeTest.java)에서 이전 초대 경로가 새 호스트에 도착한 시점부터 가짜 카카오로 재인증해 A의 공개 ID를 확인했다. 비멤버에게는 ID가 보이지 않았고 이전 호스트의 절대 URL을 복귀지로 주면 `/`로 돌아왔다. 실제 이전 호스트의 경로 전달, HTTPS와 카카오 콘솔, 기기별 복귀는 전환 때 확인해야 한다.

## 서버 처음 준비 (사람이 할 일)

1. **폴더와 `.env`:** 배포 사용자의 홈에 `naneozim/`을 만들고, [`.env.example`](.env.example)을 `naneozim/.env`로 복사해 값을 채운다. 비밀번호는 새로 만든다. 호스트 설정(`BACKUP_OCI_*`, 선택 `SSH_*`)도 같은 파일에 넣는다. 호스트 설정과 백업이 이 경로를 쓰므로 Compose 폴더도 `naneozim`으로 둔다(GitHub 변수 `DEPLOY_DIR`를 바꾸지 않는다).
2. **호스트 설정:** 저장소를 받아 `sudo infra/host/bootstrap.sh`를 배포 사용자로 실행한다. Docker(snap)와 Compose, `flock`·`curl`·`jq`, Caddy, 방화벽, 백업 타이머를 맞춘다. 처음 실행 뒤 `docker` 그룹을 쓰려면 다시 로그인한다. 서버가 arm64라 이미지는 arm64로 빌드한다(배포 워크플로가 arm 러너를 쓴다). [서버 호스트 설정](#서버-호스트-설정-bootstrapsh)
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
7. **공개 HTTPS:** DuckDNS가 새 서버의 공개 IP를 가리키게 하고, OCI 보안 목록에서 TCP 80·443을 연다. Caddy가 인증서를 받으면 공개 주소에서 홈·API를 확인한다.

### 서버 호스트 설정 (`bootstrap.sh`)

```bash
git clone https://github.com/haram8009/naneozim.git && cd naneozim
sudo infra/host/bootstrap.sh                 # 배포 사용자로 sudo. 다른 사용자면 sudo DEPLOY_USER=<사용자> …
```

| 파일 | 서버에 두는 곳 |
|---|---|
| [`host/caddy/Caddyfile`](host/caddy/Caddyfile) | `/etc/caddy/Caddyfile`. 바뀌면 `caddy validate` 뒤 `systemctl reload caddy` |
| [`host/iptables/rules.v4`](host/iptables/rules.v4) | `/etc/iptables/rules.v4`의 filter 표 `-A INPUT` 줄과 지금 INPUT 체인. SSH(`SSH_PORT`, `SSH_ALLOW_CIDR`), 80·443만 받고 나머지는 REJECT |
| [`host/backup/backup.sh`](host/backup/backup.sh), [`object_storage.py`](host/backup/object_storage.py) | `~/.local/lib/naneozim-backup/`. OCI SDK는 같은 폴더의 `venv`에 [`requirements.txt`](host/backup/requirements.txt)의 버전으로 설치한다 |
| [`host/systemd/naneozim-postgres-backup.{service,timer}`](host/systemd/) | `/etc/systemd/system/`. 배포 사용자와 홈을 채워 두고 타이머를 켠다 |
| [`host/monitor/dispatch.sh`](host/monitor/dispatch.sh), [`host/systemd/naneozim-monitor-dispatch.{service,timer}`](host/systemd/) | `~/.local/lib/naneozim-monitor/`과 `/etc/systemd/system/`. `MONITOR_DISPATCH_TOKEN`이 있을 때만 타이머를 켜고, 없으면 끈다. [운영 감시](#운영-감시와-discord-알림) |
| [`host/log-retention/prune.py`](host/log-retention/prune.py), [`host/systemd/naneozim-log-prune.{service,timer}`](host/systemd/) | `/usr/local/lib/naneozim-logs/`와 `/etc/systemd/system/`. 30일 지난 컨테이너 로그와 3개월 지난 접속 기록을 매일 지운다. root로 돌아 배포 사용자가 고칠 수 없는 폴더에 둔다. [로그 보관 기간](#로그-보관-기간과-가리는-정보) |
| [`deploy/withdrawals.py`](deploy/withdrawals.py), [`host/systemd/naneozim-withdrawals.service`](host/systemd/naneozim-withdrawals.service) | `/usr/local/lib/naneozim-logs/`와 `/etc/systemd/system/`. 로그 정리 타이머가 함께 부른다. 배포 사용자로 돈다. [탈퇴한 계정 번호 남기기](#탈퇴한-계정-번호-남기기) |

- **다시 실행해도 된다.** 파일 내용·권한이 같고 패키지·서비스가 이미 켜져 있으면 아무것도 바꾸지 않고 '바뀐 것 없음'을 찍는다. 바꾼 것은 줄마다 '바꿈:'으로 찍는다.
- **비공개 값은 `~/naneozim/.env`에서 읽는다.** OCI 네임스페이스·버킷 이름(`BACKUP_OCI_NAMESPACE`, `BACKUP_OCI_BUCKET`), SSH 포트와 허용 대역(`SSH_PORT`, `SSH_ALLOW_CIDR`), 운영 감시 호출 토큰(`MONITOR_DISPATCH_TOKEN`)이다. 배포 사용자 이름은 sudo를 부른 사용자에서 얻는다. 저장소 파일에는 이 값을 쓰지 않는다. 백업 서비스는 `EnvironmentFile=`로 같은 파일을 읽는다.
- **바꾸기 전에 검사한다.** `.env`에 백업 값이 없거나, `SSH_PORT`가 sshd 설정과 다르면 아무것도 바꾸지 않고 멈춘다(방화벽이 SSH를 막지 않게).
- **방화벽은 INPUT만 맡는다.** 클라우드 이미지가 만든 `InstanceServices` 같은 체인과 Docker가 실행 중에 만드는 체인은 그대로 둔다. 지금 규칙은 `iptables-restore --noflush`로 INPUT만 한 번에 바꾸고, `netfilter-persistent reload`는 Docker 체인까지 지우므로 쓰지 않는다. 같은 서버의 다른 프로젝트가 Docker로 연 포트(8080·18080)는 FORWARD 체인을 지나므로 INPUT 규칙의 영향을 받지 않는다. 처음 `rules.v4`를 바꿀 때 원래 파일을 `rules.v4.before-bootstrap`에 남긴다.
- **Docker는 snap이다.** snap Docker는 홈 밖의 파일을 읽지 못하므로 Compose 폴더와 `.env`는 배포 사용자의 홈 아래에 둔다.
- IPv6 규칙(`rules.v6`)과 OCI 리소스(인스턴스, VCN, 보안 목록)는 다루지 않는다.

포트를 열거나 닫을 때는 `host/iptables/rules.v4`를 고친 PR을 머지한 뒤 서버에서 `git pull`과 `sudo infra/host/bootstrap.sh`를 실행한다.

### 주소가 바뀌면 (빠른 터널)

```bash
cd ~/naneozim
docker compose logs tunnel | grep -o 'https://[a-z0-9-]*\.trycloudflare\.com' | tail -1   # 새 주소
# .env의 PUBLIC_ORIGIN을 새 주소로 바꾸고, 카카오 콘솔의 Redirect URI·사이트 도메인도 바꾼다
# 탈퇴한 계정 번호를 옮긴 뒤 다시 만든다('탈퇴한 계정 번호 남기기')
docker compose stop backend && python3 /usr/local/lib/naneozim-logs/withdrawals.py && docker compose up -d backend
```

### 카카오 어드민 키

회원 탈퇴 때 카카오 [연결 해제 API](https://developers.kakao.com/docs/ko/kakaologin/rest-api)를 부르는 데만 쓴다. 비어 있어도 배포와 로그인은 그대로 되고 연결 해제만 실패한다. 회원 탈퇴를 공개하기 전에 넣는다.

1. 카카오 앱 소유자(Owner)가 콘솔의 [앱] > [어드민 키]에서 이 서버용 키를 준비한다. [사용 가능 API]는 연결 해제로 좁히고, [호출 허용 IP 주소]에 이 서버가 밖으로 나가는 공인 IP를 등록한다([어드민 키 안내](https://developers.kakao.com/docs/ko/app-setting/app)).
2. 서버에서 편집기로 `~/naneozim/.env`의 `KAKAO_ADMIN_KEY`에 넣는다. 명령줄에 값을 쓰면 셸 기록에 남는다. 채팅, 이슈, 저장소에도 적지 않는다.
3. `KAKAO_ADMIN_KEY`를 받는 버전이 배포된 뒤, 다른 배포가 돌지 않을 때 backend를 다시 띄우고 들어갔는지만 본다. 값은 출력하지 않는다.

```bash
cd ~/naneozim
# 탈퇴한 계정 번호를 옮긴 뒤 다시 만든다('탈퇴한 계정 번호 남기기')
docker compose stop backend && python3 /usr/local/lib/naneozim-logs/withdrawals.py && docker compose up -d --wait backend
docker compose exec -T backend sh -c 'test -n "$KAKAO_ADMIN_KEY" && echo set || echo empty'
```

키가 새면 콘솔에서 새 키로 바꾸고 2~3을 다시 한다. 실패하면 backend 로그에 '카카오 연결 해제 실패'와 상태·오류 코드만 남는다. 401 `-401`은 키, 403 `-3`은 [사용 가능 API] 설정을 확인한다.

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

서버의 배포 사용자에게 Docker Compose, `flock`, `curl`, `jq`, `python3`가 필요하다. 전환 전에 기존 방식의 프론트·백엔드 배포가 모두 끝났는지 확인한다. 이후 frontend·backend·Nginx를 띄운 상태에서 `.env`의 `PUBLIC_ORIGIN`이 공개 HTTPS 주소인지 확인한다. 처음 시작할 때 공개 주소를 검사하고 현재 이미지와 설정을 복구 기준으로 보관한다. 이후 `docker-compose.override.yml`은 배포 스크립트가 관리한다.

1. GitHub Actions가 운영 파일을 임시 경로에 전송한다. 서버에서 Compose를 파싱하고 백엔드 배포라면 Nginx 설정도 검사한다.
2. 새 이미지를 받은 뒤 백엔드 배포라면 backend를 멈추고 [탈퇴한 계정 번호](#탈퇴한-계정-번호-남기기)를 파일로 옮긴다. 옮기지 못하면 컨테이너를 바꾸지 않고 멈춘다. 이어서 대상 컨테이너를 교체하고 Compose 헬스 체크를 기다린다. 공통 설정을 반영할 때는 백엔드·프론트·Nginx를 맞춘다. DB·터널 자체의 구성 변경은 별도 점검에서 적용한다.
3. 공개 HTTPS의 `/`와 `/api/actuator/health`를 확인한다. API 응답은 `UP`이어야 한다.
4. 검사에 성공하면 이미지와 설정을 정상 릴리스로 기록한다. 실패하면 이전 정상 릴리스를 적용하고 공개 주소를 다시 검사한다. 복구에 성공해도 원래 배포는 실패로 표시한다.

[배포 실패 알림](../.github/workflows/deploy-notify.yml)은 원래 실행 링크를 보낸다. 실행에서 결과가 기록된 경우 Discord에서도 배포 SHA와 복구 상태를 확인할 수 있다. 이미지 digest는 배포 실행 로그에 남는다. 잠금이 풀리기 전에 실행이 중단된 경우 다음 배포는 기록된 정상 릴리스를 먼저 복구한다. `.deploy/last-good`과 `.deploy/previous`에는 마지막 정상 릴리스와 그 직전 릴리스 디렉터리 이름이 들어 있다.

### 마이그레이션 번호 검사

운영 DB에 적용된 번호보다 낮은 번호가 들어오면 Flyway가 거부해 새 백엔드가 뜨지 못한다. 테스트는 빈 DB에 처음부터 적용하므로 이를 잡지 못한다. 그래서 [`migration_order.py`](tests/migration_order.py)가 `origin/main`을 새로 받아 PR의 파일과 비교하고, 틀리면 바꿀 이름을 알린다. DB와 Gradle은 쓰지 않는다.

- **막는 것:** `main`의 가장 큰 번호보다 작거나 겹치는 번호, `main`에 있는 파일의 수정·삭제·이름 변경, `V<번호>__<설명>.sql`이 아닌 이름.
- **보는 때:** 마이그레이션을 바꾼 PR(다른 PR 위에 쌓은 PR은 앞 PR의 마이그레이션도 친다)에서 처음에 한 번(`Migration order`), `CI Required`의 끝에서 한 번 더 본다. `main`의 마이그레이션이 바뀌면 [`migration-recheck`](../.github/workflows/migration-recheck.yml)이 마이그레이션을 바꾼 열린 PR의 `CI Required`만 다시 돌린다. 초안과 fork의 PR도 돌린다.
- **예외:** `main`에 있는 파일을 꼭 고치거나 지우거나 이름을 바꿔야 하면(되돌리는 PR도 같다) 같은 PR에서 [`migration-exceptions.txt`](tests/migration-exceptions.txt)에 파일 이름, 이슈 번호, 이유를 한 줄 더한다. 그 PR에서만 통한다. 운영에 적용된 적이 없는지 먼저 본다. 번호 순서와 겹침에는 예외가 없다.
- **`migration-recheck`가 실패하면:** 로그에 나온 PR은 예전 성공이 남아 있을 수 있으니 최신 `main`을 합쳐 push하기 전에는 머지하지 않는다.
- **남는 틈:** `main`에 들어온 뒤 다시 돌리기가 시작될 때까지는 예전 성공이 보인다. PR 제목이나 본문을 고쳐 같은 커밋의 CI가 새로 도는 동안에도 `CI Required`가 시작하기 전까지 예전 성공이 보일 수 있다. 마이그레이션이 있는 PR을 잇달아 머지할 때는 `migration-recheck`가 끝나고 `CI Required`가 다시 통과한 것을 본 뒤 머지한다. 머지 커밋 메시지에 `[skip ci]`가 있으면 `migration-recheck`가 돌지 않는다.

### 스키마 변경과 복구

자동 복구는 앱 이미지만 되돌린다. 적용된 Flyway 마이그레이션은 남으므로, 직전 앱이 새 스키마에서도 돌아야 이미지 복구가 통한다. 직전 앱은 자기가 모르는 다음 번호 마이그레이션을 무시하고 뜬다(Flyway 기본값).

**확인:** 마이그레이션을 바꾼 PR에서는 backend-ci의 `schema-compat`이 PR 기준 main의 백엔드 테스트를 PR의 마이그레이션으로 만든 DB에서 돌린다. 이 검사가 실패하면 그 PR만으로는 이미지 복구가 안 된다는 뜻이다. 로컬에서는 `bash infra/tests/schema-compat.sh origin/main`(Docker 필요)로 같은 검사를 한다. JPA 엔티티가 아닌 테이블도 있어 앱이 뜨는지만으로는 부족하다. 그래서 테스트 전체를 돌린다(CI에서는 셋으로 나눠 동시에).

| 변경 | 직전 앱 | 배포 방법 |
|---|---|---|
| 테이블·인덱스 추가, 빈 값 허용이나 기본값이 있는 컬럼 추가, 데이터 추가 | 그대로 돈다 | 한 번에. 실패하면 이미지 복구로 충분하다 |
| 컬럼·테이블 삭제나 이름 변경, 타입 변경, 기존 컬럼에 NOT NULL·제약 추가 | 깨진다 | 나눠서. ① 새 구조를 더하고 앱이 옛·새 구조를 함께 쓰게 배포 → ② 다음 PR에서 옛 구조를 지운다. ②에서는 직전 앱이 이미 옛 구조를 쓰지 않으므로 검사를 통과한다 |

나눌 수 없는 변경만 점검 시간을 정해 한 번에 적용한다. 순서는 이렇다.

1. PR 본문에 `schema-compat` 실패 이유와 점검 시간, 복구 담당을 적는다. 점검 시간에는 신규 초대를 멈춘다.
2. 머지 직전에 서버에서 덤프를 받아 둔다. 정기 백업(하루 한 번)만으로는 그 뒤의 쓰기를 잃는다.

   ```bash
   cd ~/naneozim && umask 077 && mkdir -p .deploy/schema
   docker compose exec -T db pg_dump -Fc -U naneozim naneozim > .deploy/schema/before-V<번호>.dump
   docker compose exec -T db psql -U naneozim -d naneozim -Atc "select version from flyway_schema_history where success and version is not null order by string_to_array(version, '.')::int[] desc limit 1"
   ```

3. 머지해 자동 배포한다. 배포가 실패해 이미지가 되돌아가도 직전 앱이 깨진 스키마에 붙어 있으므로, 공개 검사와 별개로 짐 추가·지출 등록을 직접 해 본다.
4. 고칠 수 없으면 앱을 멈추고 덤프로 DB를 되돌린 뒤 직전 이미지로 띄운다. 덤프 뒤에 들어온 쓰기는 사라지므로 점검 시간 안에서만 한다.

   ```bash
   docker compose stop backend && python3 /usr/local/lib/naneozim-logs/withdrawals.py
   docker compose exec -T db dropdb -U naneozim --force naneozim
   docker compose exec -T db createdb -U naneozim naneozim
   docker compose exec -T db pg_restore --exit-on-error --no-owner --no-privileges -U naneozim -d naneozim < .deploy/schema/before-V<번호>.dump
   # 여기서 '되살린 뒤 탈퇴한 계정 다시 지우기'의 3~4를 덤프를 받은 시각으로 한다. 덤프 뒤에 탈퇴한 사람이 되살아난다
   docker compose up -d --wait backend    # override가 가리키는 이미지가 직전 정상 릴리스인지 먼저 본다(아래 '수동')
   ```

5. 2에서 본 Flyway 번호로 돌아왔는지, 공개 HTTPS 검사와 쓰기가 되는지 확인한다. 끝나면 덤프 파일을 지운다.

### 수동

- 기존 환경의 재배포는 Actions에서 `main`을 선택해 실행한다.
- 새 서버는 Compose와 Nginx 파일을 복사하고 DB·앱·Nginx를 먼저 띄운다. 임시 터널을 쓰는 환경은 `docker compose --profile tunnel up -d`로 시작할 수 있다.
- 자동 복구까지 실패하면 배포 로그에 나온 `.deploy/release.*` 스냅샷을 확인한다. 배포가 실행 중이지 않을 때 운영 파일을 해당 스냅샷의 Compose·override·Nginx·Swagger 파일로 맞춘다. backend를 멈추고 [탈퇴한 계정 번호를 옮긴 뒤](#탈퇴한-계정-번호-남기기) `docker compose up -d --wait backend frontend`를 한다. 그 후 Nginx 설정 검사와 재시작, 공개 HTTPS 검사를 한다. 이전 릴리스의 이미지가 로컬에 없으면 스냅샷에 기록된 digest를 GHCR에서 받는다.

배포가 정상일 때만 이 저장소 라벨이 붙은 dangling 이미지를 정리한다.

### API 문서 (`/docs/`)

`${PUBLIC_ORIGIN}/docs/`에서 지금 배포된 백엔드와 같은 커밋의 `openapi.yaml`을 Swagger UI로 본다. 앞단 Nginx가 정적 파일로 내주고(컨테이너 없음), Swagger UI는 CDN에서 버전과 무결성 해시를 고정해 불러온다.

- **Try it out:** 같은 브라우저에서 `${PUBLIC_ORIGIN}`으로 카카오 로그인한 뒤 쓴다. 세션 쿠키가 붙고, 바꾸는 요청에는 `XSRF-TOKEN` 쿠키 값을 `X-XSRF-TOKEN` 헤더로 붙인다. 로그인하지 않으면 401 `UNAUTHENTICATED`
- **실제 데이터를 바꾼다.** 베타 사용자의 방이 아니라 시험용 방에서 쓴다
- 명세에 `x-not-implemented: true`가 붙은 operation은 `[아직 구현 안 됨]`으로 보이고, 부르면 404다
- `backend-deploy`가 파일을 복사하고 nginx를 맞춘다(`up -d --no-deps nginx`, `nginx -t`, `nginx -s reload`). 손으로 할 때:

```bash
cd ~/naneozim && docker compose up -d --no-deps nginx && docker compose exec nginx nginx -s reload
```

### 확인과 로그

```bash
curl -s http://127.0.0.1:8000/api/actuator/health      # {"status":"UP",…}
curl -s "$PUBLIC_ORIGIN/api/me"                         # 로그인 없이 401 UNAUTHENTICATED
docker compose ps
docker compose logs -f --tail 200 backend              # nginx, db, tunnel도 같은 방식
```

헬스 체크는 로그인 없이 열린 유일한 운영 주소다. DB 같은 세부는 내보내지 않는다.

### 로그 상한

컨테이너마다 json-file 로그를 10MB × 3개까지만 남긴다([`docker-compose.yml`](docker-compose.yml)의 `x-logging`, [결정 기록](../docs/decisions/log.md#2026-12-22)). 상한을 넘으면 가장 오래된 파일부터 지워지고, `docker compose logs`는 남은 최근 로그를 그대로 보여 준다. `bash infra/tests/test-logging.sh`가 운영·검증 Compose의 모든 서비스에 상한이 있는지 본다.

설정은 컨테이너를 새로 만들 때만 적용된다. 자동 배포는 backend·frontend·nginx만 다시 만들고 db는 건드리지 않는다. 이 변경이 처음 배포된 뒤 서버에서 한 번 확인하고 db를 다시 만든다.

```bash
cd ~/naneozim
docker info --format '{{.LoggingDriver}}'                     # 데몬 기본값(바꾸지 않는다)
docker compose ps -q | xargs docker inspect --format '{{.Name}} {{.HostConfig.LogConfig.Type}} {{json .HostConfig.LogConfig.Config}}'
docker compose ps -q | xargs docker inspect --format '{{.LogPath}}' | xargs sudo du -h   # 컨테이너별 로그 크기
df -h /
# db만 상한이 없으면: 백업 타이머가 최근에 성공했는지 본 뒤 몇 초 재시작을 감수하고 다시 만든다
systemctl list-timers naneozim-postgres-backup.timer
docker compose up -d --no-deps --wait db
# tunnel도 자동 배포가 다시 만들지 않는다. 빠른 터널 주소가 바뀌지만 운영 주소는 Caddy를 거쳐 영향이 없다
docker compose --profile tunnel up -d --no-deps tunnel
docker compose ps                                              # backend가 healthy로 돌아오는지
docker compose logs --tail 20 db backend                       # 최근 로그가 그대로 보이는지
```

DB는 `log_error_verbosity=terse`로 띄운다. 제약 위반의 `DETAIL`에 멤버 이름 같은 행의 값이 실리기 때문이다([#774](https://github.com/haram8009/naneozim/issues/774)). `ERROR`와 `STATEMENT`(SQL 틀)는 남는다. 손으로 친 SQL은 틀이 아니라 적은 값까지 `STATEMENT`에 남을 수 있다. 이 설정도 위의 `docker compose up -d --no-deps --wait db`로 다시 만들어야 적용된다. `--no-deps` 없이 backend를 올리면 바뀐 db도 함께 다시 만들어진다. 적용한 뒤 확인한다.

```bash
docker compose exec -T db psql -U naneozim -d naneozim -Atc 'show log_error_verbosity' </dev/null   # terse
```

다시 만든 컨테이너는 예전 로그 파일을 함께 지운다. 장애를 조사하는 중이면 먼저 `docker compose logs --no-color <서비스> > 파일`로 받아 둔다. backend는 [탈퇴한 계정 번호](#탈퇴한-계정-번호-남기기)도 옮긴다.

### 로그 보관 기간과 가리는 정보

용량 상한만으로는 기록이 적은 컨테이너에 오래된 로그가 남는다. `naneozim-log-prune.timer`가 매일 04:40(KST)에 나너짐 운영·검증 컨테이너의 로그에서 29일보다 오래된 줄을 지워 30일을 넘기지 않는다. 다른 프로젝트의 로그와 호스트 저널은 건드리지 않는다.

| 로그 | 적지 않는 것 | 장애를 볼 때 |
|---|---|---|
| 앞단 Nginx | 초대 토큰(`/invites/***`), 쿼리(카카오 `code`·`state`), Referer | 접속 로그의 상태, `upstream` 상태, 걸린 시간. 오류 로그는 요청 주소를 그대로 적어 `crit` 이상만 남긴다 |
| frontend Nginx | 접속 로그 전체(앞단이 적는다) | 초대 미리보기 카드 실패(`r.warn`)도 남지 않는다. 볼 때만 `frontend/nginx.conf`의 `error_log`를 `warn`으로 바꾼다 |
| Caddy(호스트 저널) | 요청 주소·헤더·IP | 오류 이유와 상태는 남는다 |
| 접속 기록(`access-log` 볼륨) | 시각과 IP가 아닌 모든 것 | 장애 조사에 쓰지 않는다. 아래 [3개월 두는 접속 기록](#3개월-두는-접속-기록) |

이 설정을 처음 적용하려면 서버에서 `git pull` 뒤 `sudo infra/host/bootstrap.sh`를 실행한다. 적용 전에 Caddy가 저널에 적은 줄은 그대로 남는다.

```bash
systemctl list-timers naneozim-log-prune.timer
sudo systemctl start naneozim-log-prune.service && journalctl -u naneozim-log-prune.service -n 5 --no-pager
docker compose logs --tail 20 nginx                            # 초대 주소가 ***로 보이는지
```

### 탈퇴한 계정 번호 남기기

백업을 되살리면 그 뒤에 탈퇴한 계정을 [다시 지워야](#되살린-뒤-탈퇴한-계정-다시-지우기) 하는데, backend 컨테이너를 다시 만들면 번호가 적힌 예전 로그가 지워진다. 그래서 [`deploy/withdrawals.py`](deploy/withdrawals.py)가 탈퇴한 시각과 내부 계정 번호만 `~/naneozim/.deploy/withdrawals.txt`로 옮긴다. 파일은 배포 사용자만 읽는다(600).

- **언제:** backend를 바꾸는 배포·되돌리기·끊긴 배포의 복구에서 컨테이너를 멈춘 뒤와, 매일 04:40(KST) 로그를 정리할 때다. 매일 옮기는 이유는 배포가 뜸하면 용량 상한(10MB × 3개)에 오래된 줄이 먼저 밀려날 수 있어서다.
- **보관:** 로그와 같이 29일이 지난 줄을 지워 30일을 넘기지 않는다. 같은 줄은 여러 번 옮겨도 한 번만 남는다.
- **배포가 이 때문에 멈추면:** 배포 로그에 'Unable to keep withdrawal records'가 나온다. 바꾸기 전의 컨테이너가 그대로 돈다. 아래 명령으로 이유(Docker 오류, 디스크 부족, 읽지 못한 줄)를 보고 고친 뒤 다시 배포한다. 파일을 지우고 넘어가지 않는다.

**직접 다시 만들 때:** `.env`를 바꾼 뒤의 `up`, `--force-recreate`, `down`, `rm`도 예전 로그를 지운다. backend를 멈추고 옮긴 다음에 한다. 옮기지 못했으면 `docker compose start backend`로 다시 켜고 이유부터 고친다. 다른 서비스만 띄울 때는 `--no-deps`를 붙인다. 붙이지 않으면 Compose가 backend까지 다시 만들 수 있다.

```bash
cd ~/naneozim
docker compose stop backend && python3 /usr/local/lib/naneozim-logs/withdrawals.py && docker compose up -d --wait backend
```

배포 사용자로 실행한다(sudo 없이). 이 명령과 매일 옮기기는 서버에서 `git pull` 뒤 `sudo infra/host/bootstrap.sh`를 한 번 실행해야 생긴다. 배포는 스크립트를 함께 보내므로 그 전에도 옮긴다.

```bash
sudo systemctl start naneozim-log-prune.service && journalctl -u naneozim-withdrawals.service -n 5 --no-pager
ls -l ~/naneozim/.deploy/withdrawals.txt                       # -rw------- 배포 사용자
```

검증 서버는 합성 계정만 쓰고 백업하지 않아 옮기지 않는다.

AI를 끌 때는 운영 `.env`의 값을 `false`로 바꾸고 backend를 [직접 다시 만든다](#탈퇴한-계정-번호-남기기). `AI_TEXT_ENABLED`는 짐 이름 분석, `AI_PHOTO_ENABLED`는 사진 분석, `AI_DESTINATION_ENABLED`는 여행지 추천이고, 하나를 꺼도 나머지와 짐 직접 추가·확정은 그대로다.

AI 지표(모델 호출 건수·지연·토큰, 이름 매칭 상태, 처음 짐 고르기의 추천 출처)는 서버 안에서만 본다. backend의 8081은 Docker가 밖에 열지 않고 Nginx도 넘기지 않는다. 미터 이름은 [ai-packing.md 6장](../docs/plan/ai-packing.md#6-비용과-검증).

```bash
docker compose exec backend curl -s localhost:8081/api/actuator/metrics/naneozim.ai.model.calls
docker compose exec backend curl -s 'localhost:8081/api/actuator/metrics/naneozim.ai.model.tokens?tag=type:input'
docker compose exec backend curl -s 'localhost:8081/api/actuator/metrics/naneozim.ai.packing.suggestions?tag=source:REVIEWED'
```

앱 오류 기록(`docker compose logs backend`)의 미처리 예외 줄은 `version=<커밋 SHA>`와 예외 종류·스택 위치만 담고 예외 메시지는 담지 않는다.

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

## 운영 감시와 Discord 알림

[production-monitor](../.github/workflows/production-monitor.yml)는 GitHub 호스팅 러너에서 검사하고 알린다. 이 저장소에서는 GitHub 예약 실행(`schedule`)이 돌지 않아(#330), 운영 서버의 systemd 타이머 `naneozim-monitor-dispatch.timer`가 매시 07분부터 10분마다 워크플로를 수동 실행(`workflow_dispatch`)으로 부른다. 워크플로의 `schedule`은 GitHub가 고치면 그대로 돌도록 남겨 둔다. 두 경로가 같이 돌아도 동시 실행 묶음 때문에 겹쳐 실행되지 않는다.

- **토큰:** fine-grained 개인 토큰, 이 저장소만, 권한은 Actions 읽기·쓰기. 서버 `~/naneozim/.env`의 `MONITOR_DISPATCH_TOKEN`에 넣고 `sudo infra/host/bootstrap.sh`를 실행하면 타이머가 켜진다. Actions 권한은 워크플로 하나로 좁힐 수 없어, 토큰이 새면 다른 수동 실행 워크플로(배포 포함)도 부를 수 있다. 만료일을 정하고 GitHub의 만료 안내 메일을 받으면 새 토큰으로 바꾼다.
- **한계:** 서버 전체가 멈추거나 네트워크가 끊기면 호출도 멈춰 알림이 오지 않는다. 앱·Caddy 장애, 인증서 만료, 디스크 부족은 서버가 살아 있는 동안 잡는다. 호출 실패(토큰 만료 401 등)는 Discord로 알리지 않고 서버 저널에만 남는다.
- **확인:** `systemctl list-timers naneozim-monitor-dispatch.timer`, `journalctl -u naneozim-monitor-dispatch.service -n 20`, `gh run list --workflow production-monitor.yml --event workflow_dispatch`. 기존 저장소 시크릿 `DISCORD_DEPLOY_WEBHOOK_URL`, `DEPLOY_HOST`, `DEPLOY_USER`, `DEPLOY_SSH_KEY`, `DEPLOY_KNOWN_HOSTS`를 사용한다. 서버에 웹훅을 복사하지 않는다.

| 검사 | 알림 기준 |
|---|---|
| 공개 HTTPS | 홈과 `/api/actuator/health`가 각각 200이어야 하고 API JSON의 `status`가 `UP`이어야 한다. 실패하면 5초 간격으로 두 번 더 확인한다. |
| 인증서 | 운영 도메인이 제공하는 인증서의 남은 유효기간이 14일 이하이면 만료 시각과 남은 일수를 보낸다. |
| OCI 디스크 | 배포 계정으로 SSH 접속해 `df`로 로컬 ext4·xfs·btrfs 중 최소 여유 비율을 본다. 10% 미만이 처음 관측되고 10분 이상 지나 다시 10% 미만이면 알린다. |

장애별 최초 알림과 복구 알림을 보낸다. 인증서·디스크 조회 실패는 별도로 알리며 기존 경보를 해제하지 않는다. Actions 캐시에는 검사 이름, 최초 감지 시각과 알림 여부만 보관한다. 캐시가 삭제되면 진행 중인 장애를 다시 알리거나 복구 알림이 누락될 수 있다. 웹훅 전송 실패 시 실행이 실패하고 상태를 저장하지 않는다. 다음 검사에서도 장애가 지속되면 재전송한다.

### 확인 방법

1. 저장소 루트에서 `python3 -m unittest discover -s .github/monitor`로 경계값과 중복 억제를 검사한다.
2. main 반영 뒤 Actions → production-monitor → Run workflow에서 main과 Discord 전송 시험을 선택한다. 기존 배포 채널에 ‘모의 시험’으로 표시된 장애와 복구 메시지 두 개가 도착하는지 확인한다. 이 실행은 운영 상태를 바꾸지 않는다.
3. 시험 옵션을 끄고 실행해 로그에서 홈·API 오류 없음(`None`), 인증서 만료일, 디스크 여유 비율을 확인한다. 조회 실패 시 배포 시크릿, SSH 호스트 키와 접속 권한을 확인한다. 이후 10분마다 `workflow_dispatch` 실행이 생기는지 확인한다.

## OCI 네트워크

운영 서버의 VCN, 인터넷 게이트웨이, 라우트 테이블, 보안 목록, 서브넷은 [`terraform/oci-network/`](terraform/oci-network/README.md)에 적고, 도쿄 리전 OCI Resource Manager 스택 `naneozim-network-tf`가 상태를 보관한다. 열린 포트와 용도는 그 README의 표에서 본다. OCID와 SSH 허용 IP는 스택 변수에만 둔다.

인바운드 규칙을 바꿀 때는 콘솔에서 고치지 않고 다음 순서를 따른다.

1. `infra/terraform/oci-network/main.tf`를 고친 PR을 연다. CI가 `fmt`·`validate`를 검사한다.
2. PR의 구성으로 스택 계획을 실행하고, 차이가 PR의 의도와 같은지 PR에 적는다. 삭제·교체가 있으면 멈춘다.
3. 리뷰 뒤 같은 구성으로 적용한다.
4. 다시 계획해 `No changes`를 확인하고, 공개 HTTPS 홈·`/api/actuator/health`와 배포 SSH를 확인한 뒤 머지한다.

같은 서버를 쓰는 다른 프로젝트의 포트(8080·18080)는 이 보안 목록에서 열지 않는다. 열어야 하면 그 프로젝트와 먼저 맞추고 같은 절차로 PR을 연다.

### 3개월 두는 접속 기록

통신비밀보호법 제15조의2와 시행령 제41조 제2항 제2호는 인터넷 로그·접속지 기록을 3개월 이상 보관하게 한다. 나너짐에 적용되는지 확실하지 않아 적용된다고 보고 맞춘다([결정 기록](../docs/decisions/log.md#2026-12-23)). 앞단 Nginx가 접속 시각과 IP만 `access-log` 볼륨의 `access.log`에 따로 적는다. 요청 주소, 브라우저, 계정 번호는 적지 않는다. 전달받은 IP에 다른 글자가 섞였으면 연결한 상대의 IP만 적는다.

- **보관:** 컨테이너를 다시 만들어도 남는다. 로그 정리 타이머가 매일 `access-<UTC 시각>.log`로 나누고, 나눈 지 92일(가장 긴 석 달)이 지난 파일을 지운다. 운영 DB 백업에는 들어가지 않아 서버 디스크를 잃으면 함께 없어진다.
- **볼 수 있는 사람:** 서버 관리자. 법에 따른 요청에 답할 때만 보고, 장애 조사에는 30일 로그를 쓴다.
- **크기:** 용량 상한이 없다. 한 줄이 약 60바이트다. 요청이 몰리면 디스크 여유 감시가 알린다. `docker compose down -v`는 DB와 함께 이 기록도 지우므로 쓰지 않는다.
- **적용:** 적는 것은 배포가 시작한다. 나누고 지우는 것은 서버에서 `git pull` 뒤 `sudo infra/host/bootstrap.sh`를 한 번 실행해야 시작한다.

```bash
sudo ls -lh "$(docker volume inspect -f '{{.Mountpoint}}' naneozim_access-log)"
docker compose exec nginx tail -n 1 /var/log/naneozim/access.log   # 시각과 IP만 보이는지
```

## PostgreSQL 외부 백업과 복원

### 운영 구성

| 항목 | 운영 값 |
|---|---|
| 외부 저장소 | OCI Object Storage 도쿄(`ap-tokyo-1`)의 비공개 버킷. 네임스페이스와 버킷 이름은 서버 `.env`의 `BACKUP_OCI_NAMESPACE`, `BACKUP_OCI_BUCKET` |
| 파일 | `naneozim/postgres/naneozim-<UTC 시각>.dump`, PostgreSQL 커스텀 덤프 |
| 일정 | `naneozim-postgres-backup.timer`, 매일 03:15 UTC(12:15 KST), 중단으로 놓친 실행은 서버 복귀 후 실행 |
| 보관 | `expire-postgres-after-3-days`가 백업 prefix의 객체를 만료시킨다. OCI는 [만든 시각을 UTC 날짜로 올림해 세고 규칙을 하루에 한 번 돌린다](https://docs.oracle.com/en-us/iaas/Content/Object/Tasks/usinglifecyclepolicies.htm). 그래서 3일로 두면 규칙이 제때 돌 때 늦어도 5일 안에 지워진다(#501). 바꾼 값은 Resource Manager 스택에 적용해야 쓰인다 |
| 업로드 권한 | 운영 인스턴스 한 대로 제한한 `naneozim-backup-instance` Dynamic Group과 `naneozim-postgres-backup` IAM 정책의 `OBJECT_CREATE` 권한 |
| 실행 파일 | [`host/backup/`](host/backup/)과 [`host/systemd/`](host/systemd/). `bootstrap.sh`가 `~/.local/lib/naneozim-backup/`과 `/etc/systemd/system/`에 둔다 |

앱과 PostgreSQL이 같은 서버에 있으므로 서버 디스크를 잃어도 덤프를 가져올 수 있게 Object Storage에 보관한다. OCI SDK의 인스턴스 인증을 사용해 백업 서버에 장기 저장소 키를 둘 필요가 없다. 복원은 별도 읽기 권한이 있는 작업자가 수행하거나, 검증 대상 객체 하나에만 임시 읽기 권한을 부여한다. 서버가 하루에 한 번 덤프를 만들기 때문에 장애 시 마지막 성공 백업 이후의 쓰기는 유실될 수 있다.

호스트에서 `pg_dump -Fc`를 실행해 임시 파일로 받고, OCI SDK가 체크섬을 포함해 객체를 업로드한다. 서비스 로그에 객체 이름과 SHA-256을 남기고 임시 파일을 정리한다. 실행 실패는 systemd에 기록된다. 외부 Discord 알림 연결은 남아 있다. 저장소의 [S3 전송 스크립트](backup-postgres.sh)는 S3 호환 환경에서 쓸 수 있다.

```bash
systemctl list-timers naneozim-postgres-backup.timer
sudo systemctl start naneozim-postgres-backup.service
sudo journalctl -u naneozim-postgres-backup.service -n 20 --no-pager
```

### 복원 리허설

1. 버킷에서 사용할 덤프의 객체 이름과 백업 실행 로그의 SHA-256을 확인한다. 해당 객체에 읽기 권한이 있는 OCI 세션으로 복원 전용 환경에 다운로드한다. 파일은 접근을 제한한 작업 디렉터리에 보관한다.
2. 파일의 SHA-256이 업로드 기록과 일치하는지 확인한다. 운영 DB와 다른 빈 PostgreSQL 17 인스턴스를 복원 대상으로 확인한 뒤 아래 명령을 실행한다.

   ```bash
   umask 077
   oci os object get --bucket-name "$BACKUP_OCI_BUCKET" --name "$BACKUP_OBJECT" --file ./restore.dump
   sha256sum ./restore.dump
   pg_restore --exit-on-error --no-owner --no-privileges --dbname="$RESTORE_DATABASE_URL" ./restore.dump
   psql "$RESTORE_DATABASE_URL" -v ON_ERROR_STOP=1 -c 'SELECT count(*) FROM public.trip;' -c 'SELECT count(*) FROM public.expense;'
   ```

3. 덤프 이름과 복원 결과를 기록하고 임시 DB, 다운로드 파일, 검증용 읽기 권한을 정리한다.

2026-12-19에 `naneozim-20261218T171544Z.dump`를 버킷에서 내려받아 SHA-256 일치를 확인했다. 네트워크를 차단한 임시 PostgreSQL 17에 복원해 여행방과 지출 테이블을 조회했고, 임시 환경과 읽기 정책을 제거했다. [백업 작업 #67](https://github.com/haram8009/naneozim/issues/67)

### 되살린 뒤 탈퇴한 계정 다시 지우기

백업에는 그 뒤에 탈퇴한 사람의 기록이 남아 있다. 운영 DB를 백업으로 되살렸으면 **서비스를 다시 열기 전에** 같은 계정을 다시 지운다([탈퇴 정책](../docs/plan/withdrawal.md#1-무엇을-언제-지우나)). 되살린 DB는 계정 번호를 백업 때부터 다시 매긴다. 서비스를 연 뒤에 돌리면 같은 번호를 받은 새 사용자를 지울 수 있다. 그래서 SQL이 끝에 다음 계정 번호를 지금 시각(초)으로 건너뛴다. 예전에 쓴 번호를 다시 주지 않아, 파일에 남은 옛 줄이 나중 복원에서 새 사용자를 지우지 않는다. **다시 지울 번호가 없어도 `{}`로 돌린다.**

[`reapply-withdrawals.sql`](reapply-withdrawals.sql)이 회원 탈퇴 API와 같은 처리를 한 트랜잭션에서 한다. 카카오 연결은 탈퇴할 때 이미 끊었으므로 부르지 않는다. 서버의 `~/naneozim`에 이 파일을 복사해 두고 돌린다.

```bash
cd ~/naneozim && umask 077
# 1. backend를 멈추고, 지금 로그에 남은 번호까지 파일로 옮긴다. 파일의 앞 기록과 합치고 같은 줄은 뺀다
docker compose stop backend && python3 /usr/local/lib/naneozim-logs/withdrawals.py
# 2. 백업을 빈 DB에 되살린다(위 '복원 리허설'의 pg_restore)
# 3. 백업을 만든 시각(객체 이름의 UTC 시각) 뒤의 번호를 탈퇴한 순서대로 넘긴다
since=2026-12-22T03:15
ids="{$(awk -v since="$since" '$1 >= since { print $2 }' .deploy/withdrawals.txt | paste -sd, -)}"; echo "$ids"
docker compose exec -T db psql -U naneozim -d naneozim -v ON_ERROR_STOP=1 -v user_ids="$ids" < reapply-withdrawals.sql
# 4. 0인지 본 뒤 서비스를 연다
echo "select count(*) from app_user where id = any(:'user_ids'::bigint[]);" \
  | docker compose exec -T db psql -U naneozim -d naneozim -v user_ids="$ids"
docker compose up -d --wait backend
```

- 마지막 `DELETE n`이 다시 지운 계정 수다. 백업 뒤에 가입해 백업에 없는 계정은 세지 않는다. 두 번 돌려도 결과는 같다.
- 방장이 탈퇴한 방의 새 방장은 다시 무작위로 정해서 처음과 다를 수 있다. 닫힌 방의 30일은 다시 지운 때부터 센다.
- `withdrawals.txt`는 지우지 않는다. 다른 백업을 또 되살릴 때 쓰고, 30일이 지난 줄은 저절로 지워진다.
- **한계:** 서버 디스크를 통째로 잃으면 이 파일과 로그도 없어, 백업 뒤에 탈퇴한 번호를 찾을 수 없다.

2026-12-22에 로컬에서 합성 데이터로 돌려 보았다. 백업을 뜬 뒤 두 명이 탈퇴한 DB를 이 Compose의 `db`(다른 프로젝트 이름)에 되살리고 위 명령을 실행했다. 탈퇴한 두 명의 계정은 0건이고, 방장, 닫힌 방, 지출 금액은 원래 DB와 같았다. backend 로그는 앱이 남긴 줄을 다른 컨테이너로 흘려 대신했고, 운영 서버에서는 하지 않았다.

2026-12-23에 로컬에서 실제 backend 이미지와 이 Compose(다른 프로젝트 이름), 합성 데이터로 다시 돌려 보았다(#483). 백업 → 100번 탈퇴 → `release.sh` 배포 → 150번 탈퇴 → 복원 순서에서, 새 컨테이너의 로그에는 100번이 없었지만 파일에서 `{100,150}`을 얻어 두 계정을 다시 지웠고 200번은 남았다. 탈퇴는 계정 행을 지우고 같은 모양의 줄을 backend 로그에 흘려 대신했다. 이미지 받기, `flock`, 공개 HTTPS는 대역을 썼고, 운영 서버에서는 하지 않았다.

### Terraform으로 관리하는 OCI 리소스

OCI 버킷, 객체 만료 정책, Dynamic Group, IAM 정책은 도쿄 리전의 OCI Resource Manager 스택 `naneozim-postgres-backup-tf`가 관리한다. [import](https://docs.hashicorp.com/terraform/language/import)로 기존 리소스 네 개를 상태에 등록했다. 인수 계획과 적용 결과 모두 리소스 생성·수정·삭제가 0건이었고, 후속 계획에서 차이가 없음을 확인했다. 인수 직후 새 운영 덤프를 업로드하고 버킷에서 내려받아 검증했다.

호스트 실행 파일과 systemd 유닛, Caddy와 방화벽 설정은 [`host/`](host/)에서 관리한다([서버 호스트 설정](#서버-호스트-설정-bootstrapsh)). DuckDNS와 카카오 콘솔 변경에는 위 운영 절차를 사용한다.

## 베타 검증 서버 격리 (#333)

12/22 02:34 KST에 확인한 공유 OCI 호스트는 arm64 2코어, 부하 평균 0.11/0.17/0.18, 가용 메모리 9/11 GiB, 여유 디스크 28/45 GiB, 스왑 없음이었다. 운영은 8000을 사용하며 8001은 비어 있었다. 다른 프로젝트도 있어 시작 직전에 `uptime`, `free -h`, `df -h`, `ss -ltn`, `docker stats --no-stream`으로 다시 확인한다. 여유가 부족하거나 검증 부하로 운영에 영향이 있으면 중단하고 별도 호스트 비용을 먼저 검토한다.

### 준비와 실행

검증은 운영 자동 배포와 분리한다. 같은 서버에서 배포 사용자로 체크아웃한 저장소 루트에서 실행한다. Python 3, Docker Compose, curl이 필요하다. 운영 폴더는 설정 비교에만 쓴다. 검증 폴더에 운영 파일, 덤프, 세션, 백업 타이머를 복사하지 않는다.

```sh
prod="$HOME/naneozim"
stage="$HOME/naneozim-staging"
install -d -m 700 "$stage"
cp infra/docker-compose{,.staging}.yml "$stage/"
cp -R infra/nginx infra/docs "$stage/"
cp backend/openapi.yaml "$stage/docs/"
(umask 077; touch "$stage/.env.staging")
```

검증 주소는 `https://naneozim-stage.duckdns.org`다. DuckDNS의 A 레코드가 운영과 같은 서버를 가리키고, [`host/caddy/Caddyfile`](host/caddy/Caddyfile)이 이 주소를 `127.0.0.1:8001`로 넘긴다. 서버 IP가 바뀌면 두 주소를 함께 고친다. 서버에 처음 반영할 때는 `sudo infra/host/bootstrap.sh`를 실행한다. Caddy가 이때 인증서를 받고, 검증을 띄우지 않은 동안 이 주소는 502를 준다.

카카오 앱은 검증 전용으로 따로 만들고, 콘솔에 `https://naneozim-stage.duckdns.org/api/auth/kakao/callback`만 등록한다. 콘솔과 서버 변경은 담당자와 조율한다.

이미지는 GitHub Actions의 [`staging-images`](../.github/workflows/staging-images.yml)를 손으로 돌려 만든다. 같은 커밋의 백엔드·프론트 arm64 이미지에 `staging-<커밋 SHA>` 태그를 붙여 GHCR에 올리고, 실행 요약에 아래 `*_IMAGE` 두 줄을 적는다. 서버에는 접속하지 않는다.

`$stage/.env.staging`에는 아래 이름만 한 줄에 하나씩 따옴표 없이 쓴다. 비밀번호는 별도로 생성한 긴 난수(예: 32바이트 hex)를 쓴다. 빈 값과 이미지 태그는 실제 값으로 채운다. `KAKAO_ADMIN_KEY`는 비워도 되고, 넣으면 검증 전용 카카오 앱의 키여야 한다(운영과 같으면 검사가 거부한다).

```dotenv
PUBLIC_ORIGIN=https://naneozim-stage.duckdns.org
DB_PASSWORD=
KAKAO_CLIENT_ID=
KAKAO_CLIENT_SECRET=
KAKAO_ADMIN_KEY=
SHEETS_ID=
FEEDBACK_DISCORD_ENABLED=false
FEEDBACK_DISCORD_WEBHOOK_URL=
BACKEND_IMAGE=ghcr.io/haram8009/naneozim-backend:staging-0123456789abcdef0123456789abcdef01234567
FRONTEND_IMAGE=ghcr.io/haram8009/naneozim-frontend:staging-0123456789abcdef0123456789abcdef01234567
```

AI는 `OPENAI_API_KEY`를 넣으면 여행지 추천과 이름 매칭이 켜지고, 비우면 꺼진다. 운영과 다른 키여야 한다. 주소는 비우면 SSAFY GMS이고, OpenAI 직접 키면 `OPENAI_BASE_URL=https://api.openai.com/v1`을 함께 쓴다. 모델·단가·기능 플래그는 [`docker-compose.staging.yml`](docker-compose.staging.yml)에 있고 사진 분석은 꺼 둔다. 월 3만 원 상한은 검증 DB에서 따로 센다. 합성 데이터만 넣는다. 운영은 2026-12-23에 켰고, 끄는 법은 [위](#탈퇴한-계정-번호-남기기)에 있다.

분석은 검증 전용 프로젝트의 `POSTHOG_KEY`만 쓴다. 빌드에 운영 키가 포함된 이미지는 사용하지 않는다.

### 베타 의견 전송 대상 (#350)

운영은 `$prod/.env`, 검증은 `$stage/.env.staging`에서 설정한다. 먼저 양쪽의 기본 Compose 파일을 갱신한다. 새 이름이 검증 설정에 있는데 Compose가 백엔드에 전달하지 않으면 검사를 중단한다.

- `SHEETS_ID`에는 검증용 스프레드시트의 ID만 넣는다. 운영 파일의 다른 탭도 같은 ID이므로 거부한다. 이 값만으로 토큰이 발급되거나 전송이 시작되지는 않는다.
- Discord는 별도 검증 채널에서 의견 전용 웹후크를 만든다. 배포 알림용 웹후크나 Actions 비밀값은 재사용하지 않는다. 주소는 `https://discord.com/api/webhooks/<번호>/<토큰>` 형식이다. 처음에는 주소만 넣고 `FEEDBACK_DISCORD_ENABLED=false`로 검사한다. 검증용 합성 DB와 알림 기능이 포함된 이미지를 확인한 뒤에만 `true`로 바꾼다.
- `check`와 `up`은 검증 웹후크가 있으면 [Discord의 웹후크 조회 API](https://docs.discord.com/developers/resources/webhook#get-webhook-with-token)로 채널 ID를 확인한다. 운영 의견 웹후크가 설정돼 있으면 함께 조회한다. 알림을 꺼도 같은 웹후크·채널은 거부한다. 조회가 실패하면 실행하지 않는다. 주소에 토큰이 있으므로 원본 URL과 Compose 출력은 공유하지 않는다.
- 채널을 옮기거나 운영 전송 대상을 바꿀 때는 검증 서버를 먼저 내리고 두 환경의 설정을 갱신한 뒤 다시 검사한다. 검사는 실행 시점의 설정을 비교한다. 실데이터는 처리방침 고지와 삭제 검증 전까지 전송하지 않는다.

```sh
python3 infra/deploy/staging.py check "$prod" "$stage"  # Compose 대조와 웹후크 조회만 수행
python3 infra/deploy/staging.py up "$prod" "$stage"     # 재검사 후 검증 프로젝트만 실행
# 아래 현장 확인이 끝나면 검증 컨테이너와 네트워크만 내린다. DB 볼륨은 유지한다.
python3 infra/deploy/staging.py down "$prod" "$stage"
```

검증에서는 직접 `docker compose up`이나 운영용 release.sh를 사용하지 않는다. 시작할 때마다 Nginx를 다시 만들어 새 백엔드 주소를 반영하고 로컬 8001의 API 헬스를 확인한다. 실패하면 위 down으로 정리한다. up과 down은 배포 사용자 홈의 공통 잠금 파일을 쓰며, 검증 프로젝트 컨테이너의 작업 폴더가 하나라도 다르면 중단한다. down은 환경 파일 없이도 실행된다. 구성 검사와 실행 중에는 파일을 수정하지 않는다. 검증 DB는 첫 실행 때 빈 전용 볼륨에 Flyway로 초기화한다.

### 확인 기록

- 12/22 로컬에서 `bash infra/tests/test-staging.sh` 통과. 임시 설정을 실제 Compose로 해석했다. 같은 주소·볼륨·포트·인증 정보와 운영 배포 경로를 거부하고, 실행·종료 명령은 모의 Docker로 확인한다.
- 12/22 별도 로컬 Docker 프로젝트에서 합성 API(BusyBox)와 실제 Nginx로 두 번 재생성한 뒤 각각 로컬 헬스 UP을 확인했다. 양쪽 환경 파일 없이 컨테이너와 네트워크를 정리했다.
- 12/23 `naneozim-stage.duckdns.org`가 운영과 같은 서버로 조회된다. 검증 전용 카카오 앱의 로그인 리다이렉트 URI를 대조했고, 서버 `.env.staging`의 카카오 키·시크릿과 DB 비밀번호가 운영과 다른 것을 값 출력 없이 확인했다.
- 12/23 10:30 KST 검증 서버를 띄웠다. 두 주소의 홈과 `/api/actuator/health`가 200이고 상태는 UP이다. SESSION과 XSRF-TOKEN은 양쪽 모두 Secure이고 Domain이 없다. Caddy는 `bootstrap.sh` 대신 Caddyfile만 바꿔 다시 읽게 했고, 이전 파일은 서버의 `/etc/caddy/Caddyfile.before-333`에 있다.
- 12/23 10:35 KST 담당자가 같은 카카오 계정으로 양쪽에 로그인하고 분리를 확인했다. 양쪽 DB에 새로 생긴 여행방은 각자 자기 DB에만 있었다. 공개 방 ID, 세션 ID, 카카오 회원번호가 겹치는 것은 0개다. 카카오 회원번호는 앱마다 달라 같은 계정도 두 환경에서 이어지지 않는다.

### 다시 확인할 때

환경 설정을 바꾸면 아래를 다시 본다.

- 두 주소의 HTTPS 홈과 `/api/actuator/health`가 200이고 상태가 UP인지 확인한다. 새 브라우저 프로필에서 한쪽만 로그인하고 다른 쪽 `/api/me`가 401인지 확인한다. SESSION과 XSRF-TOKEN은 Secure이고 Domain이 없어야 한다. 반대 순서는 새 프로필로 반복한다.
- 양쪽에 만든 합성 여행방이 각자 자신의 목록에만 표시되는지 확인한다. 숫자 ID는 우연히 겹칠 수 있어 공개 ID로 비교한다. 시험 방을 정리하고 시각·환경·검사별 성공 여부만 남긴다. 쿠키·실제 방 정보·콘솔 출력은 첨부하지 않는다.
