# Build from the repository root:  docker build -f backend/Dockerfile -t efai-backend .
FROM eclipse-temurin:17-jdk AS build
WORKDIR /src
COPY . .
RUN ./gradlew -Pefai.jvmOnly=true :backend:buildFatJar --no-daemon --console=plain

FROM eclipse-temurin:17-jre
RUN useradd --system --uid 10001 efai
WORKDIR /app
COPY --from=build /src/backend/build/libs/efai-backend.jar /app/efai-backend.jar
USER efai
EXPOSE 8080
# Secrets are injected at runtime (docker run --env-file backend/.env ...), never baked in.
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/efai-backend.jar"]
