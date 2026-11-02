# ============================================================
# Sparrow Scheduler - sparrow-admin 后端服务 Dockerfile
# 构建方式：
#   1. 先在项目根目录执行: mvn clean package -DskipTests
#   2. 然后在 sparrow-admin 目录执行: docker build -t sparrow-admin:latest .
#   或直接在根目录 docker compose build
# ============================================================

# ---------- 构建阶段（如果想在 Docker 里构建，取消此段注释并将 COPY 改为相对路径）----------
# FROM maven:3.9-eclipse-temurin-17 AS builder
# WORKDIR /build
# COPY pom.xml .
# COPY sparrow-common ./sparrow-common
# COPY sparrow-executor-sdk ./sparrow-executor-sdk
# COPY sparrow-admin ./sparrow-admin
# RUN mvn clean package -DskipTests -pl sparrow-admin -am
# ---------------------------------------------------------------------------------------

# ---------- 运行阶段（需要预先在外部执行 Maven 构建）----------
FROM eclipse-temurin:17-jre-jammy

LABEL maintainer="Sparrow Scheduler Team"
LABEL description="Sparrow Scheduler - 分布式任务调度与延时消息平台（调度中心）"

# 设置时区
ENV TZ=Asia/Shanghai
RUN ln -snf /usr/share/zoneinfo/$TZ /etc/localtime && echo $TZ > /etc/timezone

# 工作目录
WORKDIR /app

# 复制配置文件（方便外部挂载覆盖）
COPY src/main/resources/application.yml /app/config/
COPY src/main/resources/application-dev.yml /app/config/
COPY src/main/resources/application-prod.yml /app/config/

# 复制打好的 JAR 包（构建前请确保已经执行过 mvn clean package -DskipTests）
COPY target/sparrow-admin.jar /app/app.jar

# 创建日志目录（挂载卷用）
RUN mkdir -p /app/logs

# 暴露端口
EXPOSE 8080

# JVM 选项（可通过环境变量覆盖）
ENV JAVA_OPTS="-Xms512m -Xmx1024m -XX:+UseG1GC -XX:MaxGCPauseMillis=200"

# Spring 配置（默认使用 prod profile，优先读取 /app/config 下的配置）
ENV SPRING_PROFILES_ACTIVE=prod
ENV SPRING_CONFIG_ADDITIONAL_LOCATION=/app/config/

# 健康检查（每 30 秒检查一次，连续 3 次失败标记为 unhealthy）
HEALTHCHECK --interval=30s --timeout=10s --start-period=60s --retries=3 \
    CMD curl -f http://localhost:8080/actuator/health || exit 1

# 安装 curl 用于健康检查
RUN apt-get update && apt-get install -y curl && rm -rf /var/lib/apt/lists/*

# 数据卷：仅日志持久化
# ⚠️ /app/config 不声明为 VOLUME，避免匿名卷缓存旧配置导致修改不生效
#    如需覆盖配置，请在 docker-compose.yml 中显式挂载 bind mount 到 /app/config/
VOLUME ["/app/logs"]

# 启动命令
ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar /app/app.jar --spring.profiles.active=$SPRING_PROFILES_ACTIVE --spring.config.additional-location=$SPRING_CONFIG_ADDITIONAL_LOCATION"]
