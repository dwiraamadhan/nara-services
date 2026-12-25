# Stage 1: Build Spring Boot 4.2.0 JAR with Java 25 & Maven Wrapper
FROM eclipse-temurin:25-jdk AS builder
WORKDIR /workspace

COPY mvnw mvnw.cmd ./
COPY .mvn .mvn
COPY pom.xml ./
RUN chmod +x mvnw && ./mvnw dependency:go-offline -B

COPY src src
RUN ./mvnw package -DskipTests -B

# Stage 2: Minimal glibc Java 25 JRE Runtime (AWS EC2 / ECS Fargate / App Runner ready)
# Keep Debian/Ubuntu glibc base (do NOT switch to Alpine/musl: ONNX Runtime & DJL tokenizers require glibc).
FROM eclipse-temurin:25-jre
WORKDIR /app

ARG FETCH_MODEL=false
ARG NARA_MODEL_TAG=2.1
ARG NARA_MODEL_REPO=dwiraamadhan/nara-services

RUN apt-get update \
    && apt-get install -y --no-install-recommends curl ca-certificates \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd -r nara && useradd -r -g nara -d /tmp nara

COPY --from=builder /workspace/target/*.jar app.jar
COPY models/nara-intent-onnx /app/models/nara-intent-onnx
COPY scripts/fetch-model.sh /app/scripts/fetch-model.sh

# In clean CI / AWS CodeBuild (where model.quant.onnx is gitignored), pass --build-arg FETCH_MODEL=true
# (and optionally --build-arg NARA_MODEL_TAG=<tag>) to download and SHA-256-verify the model into the image.
RUN chmod +x /app/scripts/fetch-model.sh \
    && if [ "$FETCH_MODEL" = "true" ]; then \
         NARA_MODEL_TAG="$NARA_MODEL_TAG" NARA_MODEL_REPO="$NARA_MODEL_REPO" /app/scripts/fetch-model.sh; \
       elif [ -f /app/models/nara-intent-onnx/model.quant.onnx ]; then \
         echo "Using local model.quant.onnx baked into image"; \
       else \
         echo "WARNING: /app/models/nara-intent-onnx/model.quant.onnx not present (pass --build-arg FETCH_MODEL=true or mount via S3/EFS)"; \
       fi \
    && rm -rf /app/scripts \
    && chown -R nara:nara /app

USER nara

ENV HOME=/tmp \
    DJL_CACHE_DIR=/tmp/.djl.ai \
    NARA_AI_ONNX_MODEL_DIR=/app/models/nara-intent-onnx \
    JAVA_OPTS="-XX:+UseContainerSupport -XX:MaxRAMPercentage=50.0 -Xss256k"

EXPOSE 8080

HEALTHCHECK --interval=30s --timeout=5s --start-period=30s --retries=3 \
  CMD curl -fsS http://localhost:8080/actuator/health || exit 1

ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
