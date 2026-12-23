# 프론트 이미지(tech-stack 배포). 저장소 루트에서 빌드한다:
#   docker build -f frontend/Dockerfile -t naneozim-frontend .
# 타입 생성(api:generate)이 ../backend/openapi.yaml을 읽어서 빌드 컨텍스트가 저장소 루트다.
# 컨텍스트에 넣는 파일은 Dockerfile.dockerignore가 정한다.

# 1) 빌드: 검사(type-check·lint·테스트)는 CI(Frontend)가 이미 돌렸으므로 정적 파일만 만든다
FROM node:24.23.0-alpine AS build
RUN corepack enable
WORKDIR /repo/frontend
COPY backend/openapi.yaml /repo/backend/openapi.yaml
# 의존성 층을 소스와 나눠 캐시한다. fetch는 lockfile만 보고 받는다(스크립트를 돌리지 않는다)
COPY frontend/package.json frontend/pnpm-lock.yaml frontend/pnpm-workspace.yaml ./
RUN pnpm fetch
COPY frontend/ ./
# 의견에 함께 보내는 앱 버전(커밋 SHA, frontend-deploy가 넘긴다)
ARG APP_VERSION=dev
# install의 postinstall이 api:generate를 돌린다. production 모드라 가짜 응답(MSW)은 꺼진다
RUN pnpm install --offline --frozen-lockfile && VITE_APP_VERSION=$APP_VERSION pnpm build-only

# 2) 실행: 정적 파일만 Nginx로
FROM nginx:1.29-alpine
# 배포 뒤 서버에서 우리 이미지만 골라 정리하는 표시(backend-deploy·frontend-deploy). GHCR 패키지도 저장소에 이어진다
LABEL org.opencontainers.image.source=https://github.com/haram8009/naneozim
# 초대 링크 미리보기 카드(#218)는 njs로 채운다. 모듈은 이미지에 있고 맨 위에서 싣기만 한다
RUN sed -i '1i load_module modules/ngx_http_js_module.so;' /etc/nginx/nginx.conf
COPY frontend/nginx.conf /etc/nginx/conf.d/default.conf
COPY frontend/nginx/invite-og.js /etc/nginx/njs/invite-og.js
COPY --from=build /repo/frontend/dist /usr/share/nginx/html
RUN printf '%s\n' '#!/bin/sh' 'printf "%s" "$POSTHOG_KEY" > /usr/share/nginx/html/beta-key.txt' > /docker-entrypoint.d/40-beta.sh && chmod +x /docker-entrypoint.d/40-beta.sh
EXPOSE 80
