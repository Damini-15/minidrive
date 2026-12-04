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
COPY --from=build /app/target/*.jar app.jar

# settings for the live site
ENV SPRING_JPA_SHOW_SQL=false \
    SERVER_FORWARD_HEADERS_STRATEGY=framework \
    SERVER_SERVLET_SESSION_COOKIE_SECURE=true

# keep Java inside the 512 MB of a free server
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=60", "-XX:+UseSerialGC", "-jar", "app.jar"]
