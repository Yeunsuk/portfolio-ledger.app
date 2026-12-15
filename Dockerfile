FROM eclipse-temurin:21-jdk AS build
WORKDIR /app
COPY gradlew build.gradle settings.gradle ./
COPY gradle ./gradle
RUN ./gradlew --no-daemon dependencies --configuration runtimeClasspath
COPY src/main ./src/main
RUN ./gradlew --no-daemon bootJar

FROM eclipse-temurin:21-jre
# curl은 헬스체크에 쓴다
RUN apt-get update && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/*
WORKDIR /app
COPY --from=build /app/build/libs/*.jar app.jar
RUN mkdir /data && chown 1000:1000 /data
ENV SERVER_ADDRESS=0.0.0.0 \
    LEDGER_DB_PATH=/data/ledger.db \
    JAVA_TOOL_OPTIONS=-XX:MaxRAMPercentage=75
USER 1000:1000
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
