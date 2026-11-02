# ============================================================
# Sparrow Scheduler - sparrow-test-executor 测试执行器 Dockerfile
# 说明：此执行器仅用于功能验证/压测，生产环境请使用 sparrow-executor-sdk 接入你的业务服务
# ============================================================

FROM eclipse-temurin:17-jre-jammy

LABEL maintainer="Sparrow Scheduler Team"
LABEL description="Sparrow Scheduler - 集群验证用测试执行器"

# 时区
ENV TZ=Asia/Shanghai
RUN ln -snf /usr/share/zoneinfo/$TZ /etc/localtime && echo $TZ > /etc/timezone

WORKDIR /app

# 复制配置
COPY src/main/resources/application.yml /app/config/

# 复制 JAR（构建前请先在根目录执行 mvn clean package -DskipTests）
COPY target/sparrow-test-executor.jar /app/app.jar

# 日志目录
RUN mkdir -p /app/logs

# 执行器端口
EXPOSE 9999

# JVM 选项
ENV JAVA_OPTS="-Xms256m -Xmx512m -XX:+UseG1GC"

# 健康检查：执行器 SDK 暴露的 /api/health
RUN apt-get update && apt-get install -y curl && rm -rf /var/lib/apt/lists/*
HEALTHCHECK --interval=20s --timeout=5s --start-period=30s --retries=3 \
    CMD curl -f http://localhost:9999/api/health || exit 1

VOLUME ["/app/logs", "/app/config"]

# 启动命令
ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar /app/app.jar --spring.config.additional-location=/app/config/"]
