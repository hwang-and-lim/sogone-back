# Build stage
FROM bellsoft/liberica-openjdk-alpine:25 AS builder
WORKDIR /app

# 의존성 먼저 받아서 캐시 (소스만 바뀌면 이 단계는 재사용)
COPY gradlew settings.gradle build.gradle ./
COPY gradle gradle
RUN ./gradlew dependencies --no-daemon > /dev/null

COPY src src
RUN ./gradlew bootJar --no-daemon

# Run stage
FROM bellsoft/liberica-openjre-alpine:25
WORKDIR /app
COPY --from=builder /app/build/libs/*.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]