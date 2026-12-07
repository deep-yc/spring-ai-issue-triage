# syntax=docker/dockerfile:1

# ---------- build ----------
FROM eclipse-temurin:21-jdk AS build
WORKDIR /workspace

# 先只拷 pom + wrapper，让依赖下载单独占一层缓存
COPY mvnw pom.xml ./
COPY .mvn/ .mvn/
RUN chmod +x mvnw \
 && ./mvnw -B -q -DskipTests dependency:go-offline || true

COPY src/ src/
RUN ./mvnw -B -q -DskipTests package

# ---------- runtime ----------
FROM eclipse-temurin:21-jre
WORKDIR /app

# 不用 root 跑
RUN groupadd --system --gid 1001 app \
 && useradd  --system --uid 1001 --gid app app

COPY --from=build /workspace/target/triage-service-*.jar /app/app.jar
# 内置 H2 需要在 /app/db 建库；/app 默认属 root，非 root 用户写不进去
RUN mkdir -p /app/db && chown -R app:app /app

USER app
EXPOSE 8080

# data/ 不打进镜像，运行时挂载到 /data（见 docker-compose.yml）
ENV TRIAGE_ISSUES=/data/issues.jsonl \
    TRIAGE_FEWSHOT=/data/fewshot_v1.jsonl \
    TRIAGE_EVAL=/data/split_type_test_nonempty.jsonl \
    JAVA_OPTS="-XX:MaxRAMPercentage=75"

ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
