FROM eclipse-temurin:17-jdk AS build
WORKDIR /workspace
COPY . .
RUN chmod +x gradlew && ./gradlew -PserverOnly :server:installDist --no-daemon
FROM eclipse-temurin:17-jre
RUN useradd --system --uid 10001 conviene
WORKDIR /app
COPY --from=build /workspace/server/build/install/server/ ./
USER conviene
EXPOSE 8080
ENTRYPOINT ["/app/bin/server"]
