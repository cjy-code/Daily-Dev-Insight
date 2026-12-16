# 운영(데모) 이미지. 테스트는 CI(.github/workflows/ci.yml)가 담당하므로 여기서는 jar만 빌드한다.
# 설계: docs/02-design/features/live-demo-monitoring.md §3.1

FROM eclipse-temurin:21.0.13.1_2-jdk-noble AS build
WORKDIR /workspace

# 의존성 레이어를 소스와 분리해 소스만 바뀌면 의존성 다운로드를 재사용한다.
COPY gradlew settings.gradle build.gradle lombok.config ./
COPY gradle gradle
# Windows(core.autocrlf=true) 작업 복사본에서 빌드해도 동작하도록 줄바꿈과 실행 권한을 정규화한다.
RUN sed -i 's/\r$//' gradlew && chmod +x gradlew \
    && ./gradlew dependencies --no-daemon > /dev/null

COPY src src
RUN ./gradlew bootJar -x test --no-daemon \
    && cp "$(ls build/libs/*.jar | grep -v -- '-plain.jar' | head -n 1)" /workspace/app.jar

FROM eclipse-temurin:21.0.13.1_2-jre-noble
WORKDIR /app

RUN groupadd --system app \
    && useradd --system --gid app --home-dir /app --shell /usr/sbin/nologin app \
    && mkdir -p /app/uploads \
    && chown app:app /app/uploads

COPY --from=build /workspace/app.jar /app/app.jar

USER app

ENV TZ=Asia/Seoul \
    CRAWLER_THUMBNAIL_UPLOAD_DIR=/app/uploads \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError"

# 9090: 앱(리버스 프록시 대상), 9091: Actuator 관리 포트(내부 전용)
EXPOSE 9090 9091

HEALTHCHECK --interval=15s --timeout=3s --start-period=90s --retries=5 \
    CMD curl -fsS http://localhost:9091/actuator/health/liveness > /dev/null || exit 1

ENTRYPOINT ["java", "-jar", "/app/app.jar"]
