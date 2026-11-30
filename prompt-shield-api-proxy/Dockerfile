# Build context: the repository root, after
#   mvn clean package -DskipTests -pl prompt-shield-api-proxy -am

# Build stage: split the fat jar into layers
FROM eclipse-temurin:21-jre-noble AS builder
WORKDIR /app
# The extracted launcher jar keeps this name, which the ENTRYPOINT relies on
COPY prompt-shield-api-proxy/target/prompt-shield-api-proxy-*.jar application.jar
RUN java -Djarmode=tools -jar application.jar extract --layers --destination extracted

# Runtime stage
FROM eclipse-temurin:21-jre-noble
WORKDIR /app

LABEL maintainer="Ploybot Intelligence S.L."
LABEL description="Prompt Shield API Proxy - OpenAI-compatible proxy with automatic PII obfuscation"

RUN groupadd --system promptshield && useradd --system --gid promptshield --no-create-home promptshield

COPY --from=builder /app/extracted/dependencies/ ./
COPY --from=builder /app/extracted/spring-boot-loader/ ./
COPY --from=builder /app/extracted/snapshot-dependencies/ ./
COPY --from=builder /app/extracted/application/ ./

USER promptshield

EXPOSE 8080

HEALTHCHECK --interval=30s --timeout=10s --start-period=30s --retries=3 \
    CMD curl -fsS "http://localhost:${SERVER_PORT:-8080}${PROMPT_SHIELD_PROXY_BASE_PATH:-/v1}/health" || exit 1

# JVM flags go in JAVA_TOOL_OPTIONS, e.g. -e JAVA_TOOL_OPTIONS=-XX:MaxRAMPercentage=75
ENTRYPOINT ["java", "-jar", "application.jar"]
