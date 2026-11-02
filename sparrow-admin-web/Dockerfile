# ============================================================
# Sparrow Scheduler - sparrow-admin-web 前端 Dockerfile
# 构建方式：
#   方式A（推荐）：直接使用已构建好的 dist/ 目录（无需 Node.js 构建环境）
#       docker build -t sparrow-admin-web:latest .
#
#   方式B：在 Docker 内部完成 npm install + npm run build
#       把下面注释的构建阶段取消注释，并把下面的 COPY dist 改为从 builder 拷贝
# ============================================================

# ---------- 构建阶段（方式B：Docker 内构建前端，取消此段注释使用）----------
# FROM node:20-alpine AS builder
# WORKDIR /build
# COPY package*.json ./
# RUN npm install --registry=https://registry.npmmirror.com
# COPY . .
# RUN npm run build
# -----------------------------------------------------------------------

# ---------- 运行阶段（Nginx 托管静态文件 + 反代 API）----------
FROM nginx:1.27-alpine

LABEL maintainer="Sparrow Scheduler Team"
LABEL description="Sparrow Scheduler - 分布式任务调度平台（前端管理后台）"

# 设置时区
ENV TZ=Asia/Shanghai
RUN ln -snf /usr/share/zoneinfo/$TZ /etc/localtime && echo $TZ > /etc/timezone

# 复制自定义 Nginx 配置（覆盖默认配置）
COPY nginx.conf /etc/nginx/nginx.conf

# 方式A：复制本机已经构建好的 dist/ 目录（推荐，构建快）
COPY dist/ /usr/share/nginx/html/

# 方式B：从上面的 builder 阶段复制构建产物
# COPY --from=builder /build/dist/ /usr/share/nginx/html/

# 暴露端口（Nginx 监听 3000，与 vite dev 一致）
EXPOSE 3000

# 健康检查：探测 index.html
# ⚠️ 用 127.0.0.1 而非 localhost：alpine wget 解析 localhost 优先 IPv6 [::1]，nginx 只监听 IPv4 会误报失败
HEALTHCHECK --interval=30s --timeout=5s --start-period=5s --retries=3 \
    CMD wget -q -O /dev/null http://127.0.0.1:3000/ || exit 1

# Nginx 前台启动
CMD ["nginx", "-g", "daemon off;"]
