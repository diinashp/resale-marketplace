# syntax=docker/dockerfile:1
FROM eclipse-temurin:21-jdk-jammy AS build
WORKDIR /workspace
COPY . .
RUN --mount=type=cache,target=/root/.gradle,sharing=locked \
    chmod +x gradlew && ./gradlew :notification-service:bootJar --no-daemon --max-workers=2 \
    -Dorg.gradle.jvmargs="-Xmx512m -XX:MaxMetaspaceSize=384m" -Pkotlin.compiler.execution.strategy=in-process
RUN javac -d /probe docker/HealthProbe.java

FROM eclipse-temurin:21-jre-jammy
WORKDIR /app
COPY --from=build /workspace/notification-service/build/libs/app.jar /app/app.jar
COPY --from=build /probe /app/probe
USER 10001:10001
EXPOSE 8083
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
