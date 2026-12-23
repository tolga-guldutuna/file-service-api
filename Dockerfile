FROM maven:3.9-eclipse-temurin-25 AS build
WORKDIR /build
COPY pom.xml .
COPY src ./src
RUN --mount=type=cache,target=/root/.m2 mvn -B -DskipTests package

FROM eclipse-temurin:25-jre-noble
RUN apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd --system --gid 10001 fileservice \
    && useradd --system --uid 10001 --gid fileservice fileservice \
    && mkdir -p /app/data/files /app/logs \
    && chown -R fileservice:fileservice /app
WORKDIR /app
COPY --from=build /build/target/*.jar /app/app.jar
USER fileservice
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
