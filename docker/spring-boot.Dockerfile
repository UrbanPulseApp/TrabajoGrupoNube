# Image for any UrbanPulse Spring Boot service (monolith, audit-service, context-service).
# The build context is the service folder (the one that contains pom.xml), for example:
#   docker build -f docker/spring-boot.Dockerfile backend
# Docker Compose builds it this way for every service (ADR-19, D-ARQ-05).

# --- Build stage: compile with Maven and JDK 11 (same versions as CI) ---
FROM maven:3.9-eclipse-temurin-11 AS build
WORKDIR /build

# Dependencies first, in their own layer: they are only downloaded again when pom.xml changes.
COPY pom.xml .
RUN mvn -B -q dependency:go-offline

# Tests are not run here: they need PostgreSQL and already run in CI and with `mvn verify`.
COPY src ./src
RUN mvn -B -q package -DskipTests \
    && cp target/*.jar /build/app.jar

# --- Runtime stage: JRE only, no Maven or sources ---
FROM eclipse-temurin:11-jre-alpine

# Unprivileged user: a compromised process cannot modify the image.
RUN addgroup -S urbanpulse && adduser -S urbanpulse -G urbanpulse \
    && mkdir -p /app/uploads && chown -R urbanpulse:urbanpulse /app
WORKDIR /app
COPY --from=build --chown=urbanpulse:urbanpulse /build/app.jar app.jar
USER urbanpulse

# Use up to 75 % of the memory limit of the container instead of a fixed heap.
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75"
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
