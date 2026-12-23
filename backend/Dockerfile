# 백엔드 이미지(tech-stack 배포). 빌드: docker build -t naneozim-backend backend
# 설정은 모두 환경 변수로 받는다(infra/.env.example): DB_URL·DB_USERNAME·DB_PASSWORD, KAKAO_CLIENT_ID·KAKAO_CLIENT_SECRET·KAKAO_REDIRECT_URI·KAKAO_ADMIN_KEY

# 1) 빌드: 테스트는 CI(backend-ci)가 이미 돌렸으므로 jar만 만든다
FROM eclipse-temurin:21-jdk-noble AS build
WORKDIR /workspace
# 의존성 층을 소스와 나눠 캐시한다
COPY gradlew settings.gradle.kts build.gradle.kts gradle-with-portal-retry.sh ./
COPY gradle gradle
ARG GRADLE_PORTAL_MAX_ATTEMPTS=1
RUN bash gradle-with-portal-retry.sh dependencies > /dev/null
COPY src src
RUN bash gradle-with-portal-retry.sh bootJar \
    && cp build/libs/backend-*-SNAPSHOT.jar app.jar \
    && java -Djarmode=tools -jar app.jar extract --layers --launcher --destination extracted

# 2) 실행: JRE만, root가 아닌 사용자
FROM eclipse-temurin:21-jre-noble
# 배포 뒤 서버에서 우리 이미지만 골라 정리하는 표시(backend-deploy·frontend-deploy). GHCR 패키지도 저장소에 이어진다
LABEL org.opencontainers.image.source=https://github.com/haram8009/naneozim
RUN groupadd --system app && useradd --system --gid app --no-create-home app
WORKDIR /app
COPY --from=build /workspace/extracted/dependencies/ ./
COPY --from=build /workspace/extracted/spring-boot-loader/ ./
COPY --from=build /workspace/extracted/snapshot-dependencies/ ./
COPY --from=build /workspace/extracted/application/ ./
USER app
EXPOSE 8080
# 오류 기록에 적는 앱 버전(커밋 SHA, backend-deploy가 넘긴다). 바뀌어도 이 층만 다시 만든다
ARG APP_VERSION=dev
ENV APP_VERSION=$APP_VERSION
# 컨테이너 메모리에 맞춰 힙을 잡는다. 시간대는 코드가 정한다(DB는 UTC, '오늘'은 Asia/Seoul)
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75"
ENTRYPOINT ["java", "org.springframework.boot.loader.launch.JarLauncher"]
