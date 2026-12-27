# Stage 1: Build Spring Boot
FROM maven:3.9-eclipse-temurin-21 AS build

WORKDIR /app

COPY pom.xml .
COPY src ./src

RUN mvn -B -ntp clean package -Dmaven.test.skip=true

# Stage 2: Run Spring Boot
FROM eclipse-temurin:21-jre-jammy

WORKDIR /app

RUN groupadd --system foodai \
    && useradd --system --gid foodai --home-dir /app foodai \
    && chown foodai:foodai /app

COPY --from=build --chown=foodai:foodai /app/target/*.jar app.jar

USER foodai

EXPOSE 10000

ENTRYPOINT ["sh", "-c", "exec java -jar app.jar --server.address=0.0.0.0 --server.port=${PORT:-10000}"]