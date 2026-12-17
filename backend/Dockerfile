# Stage 1: Reproducible Maven Build (Java 21)
FROM maven:3.9.9-eclipse-temurin-21-alpine AS builder
WORKDIR /build

COPY pom.xml ./
RUN mvn -B -q dependency:go-offline

COPY src ./src
RUN mvn -B -DskipTests package

# Stage 2: Minimal Hardened Runtime (Non-Root JRE 21)
FROM eclipse-temurin:21-jre-alpine
RUN apk add --no-cache curl tzdata \
    && addgroup -S foodai && adduser -S foodai -G foodai

WORKDIR /app
RUN mkdir -p /app/data/uploads && chown -R foodai:foodai /app

COPY --from=builder --chown=foodai:foodai /build/target/*.jar /app/app.jar

USER foodai
EXPOSE 8080

ENV JAVA_OPTS="-XX:MaxRAMPercentage=70.0 -Dfile.encoding=UTF-8" \
    SPRING_JPA_SHOW_SQL="false"

HEALTHCHECK --interval=10s --timeout=5s --start-period=35s --retries=10 \
    CMD curl -fsS http://127.0.0.1:8080/api/health > /dev/null || exit 1

ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
