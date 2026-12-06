# Step 1: build the jar
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app
COPY pom.xml .
RUN mvn -B -q dependency:go-offline
COPY src ./src
RUN mvn -B -q -DskipTests package

# Step 2: run it on a smaller image that only has Java
FROM eclipse-temurin:21-jre
WORKDIR /app

# do not run as root
RUN apt-get update && apt-get install -y --no-install-recommends curl && rm -rf /var/lib/apt/lists/* \
 && groupadd --system app && useradd --system --gid app --home /app app
COPY --from=build --chown=app:app /app/target/*.jar app.jar
USER app

# production settings: PostgreSQL, secure cookies (see application-prod.properties)
ENV SPRING_PROFILES_ACTIVE=prod

EXPOSE 8080
HEALTHCHECK --interval=30s --timeout=5s --start-period=60s --retries=3 \
  CMD curl -fs "http://localhost:${PORT:-8080}/actuator/health" || exit 1

# keep Java inside the 512 MB of a free server
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=60", "-XX:+UseSerialGC", "-jar", "app.jar"]
