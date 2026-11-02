# Sparrow Scheduler 延时消息浸泡压测计划（72h Soak Test）

> 目的：模拟真实生产环境下「高峰后延时消息积压 + 长时间连续运行」对系统的稳定性挑战，
> 验证：
> 1. 触发误差 P99 < 1 秒（秒级时间轮预期精度）
> 2. 无内存泄漏（Heap/OldGen/Metaspace 连续单调增长判定）
> 3. 调度线程/回调线程池无耗尽、线程数稳定
> 4. DB / Redis 连接数稳定，连接不泄漏；磁盘空间增长率可接受
> 5. 对账任务、熔断、幂等兜底、告警等保护机制在高压下无异常

---

## 1. 前置条件

| 项 | 要求 |
| --- | --- |
| Sparrow Scheduler 部署 | 建议 3 节点（CPU ≥ 4C，Heap ≥ 2G × 3），启用分布式锁、对账、熔断；Redis 至少主从；MySQL 8.0 |
| K6 客户端 | 1 台（或用 K6 Cloud / 分布式），k6 v0.49+，网卡 ≥ 1Gbps |
| 监控（必开） | docker-compose 里的 **Prometheus + Grafana**，或生产等价 Tracing |
| 数据隔离 | 浸泡测试必须用 **专用 namespace**（namespace_id=99，命名 `soak-test-20260812`），避免污染生产数据 |

### 1.1. 启动顺序（本地环境）

```bash
# 启动 MySQL / Redis / sparrow-admin / prometheus / grafana
docker compose up -d
# 观察 ready
docker compose ps
```

打开 Grafana `http://localhost:3001`，进入 Sparrow 文件夹的 3 块预置面板，保留截图作为 baseline。

---

## 2. K6 浸泡脚本

脚本路径：[`scripts/k6/sparrow-delay-soak.js`](../scripts/k6/sparrow-delay-soak.js)

### 2.1 运行命令（推荐：到达率模式，72h → 100 万条）

到达率 `3.858 req/s` × 72h = 1_000_000 条。为了取整用 `ARRIVAL_RATE=4`：

```bash
cd sparrow-scheduler
k6 run \
  -e SPARROW_ENDPOINT=http://localhost:8080 \
  -e NAMESPACE_ID=99 \
  -e ARRIVAL_RATE=4 \
  -e DURATION_HOURS=72 \
  -e TOPIC_PREFIX=soak_20260812 \
  scripts/k6/sparrow-delay-soak.js \
  --out csv=./reports/soak/k6-metrics.csv \
  --out experimental-prometheus-rw=http://localhost:9090/api/v1/write
```

### 2.2 若只希望快速冒烟（10 分钟，10000 条）验证管道

```bash
k6 run \
  -e SPARROW_ENDPOINT=http://localhost:8080 \
  -e NAMESPACE_ID=99 \
  -e DURATION_HOURS=0.167 \
  -e ARRIVAL_RATE=10 \
  scripts/k6/sparrow-delay-soak.js
```

---

## 3. 断言的核心指标（Pass/Fail 标准）

浸泡结束后，**必须**同时满足下面全部断言，才算通过。

### 3.1 K6 侧（submit 接口表现）

| 指标 | 阈值 | 来源 |
| --- | --- | --- |
| `http_req_failed` | `< 0.01%`（100 万条允许最多 100 次瞬时失败，但必须无持续错误） | K6 summary |
| `http_req_duration p(99)` | `< 500 ms` | K6 summary |
| `checks`（3 条）全部 | `> 99.99%` | K6 summary |

### 3.2 业务触发误差（最重要）

触发误差 `Δt = actual_trigger_time - expect_trigger_time`，在 DB 的 `scheduler_task_log` / `delay_message` 表中或应用日志统计：

| 分位 | 阈值 | 判定 |
| --- | --- | --- |
| P50 | `< 200 ms` | ✅ |
| P90 | `< 500 ms` | ✅ |
| **P99** | **< 1,000 ms（1 秒）** | **硬性通过标准** |
| max | 允许少量抖动，但不连续超过 3 秒 | 观察 |

### 3.3 内存泄漏

- Prometheus 指标：`jvm_memory_used_bytes{area="heap"}` / `jvm_memory_used_bytes{area="nonheap"}`
- 判定方法：用 `increase(jvm_memory_used_bytes{area="heap", id="G1 Old Gen"}[1h])` 取连续 60 个 1h 增量
  - **线性回归斜率 > 0 且连续 24h 不回踩** → 判为泄漏（FAIL）
  - Full GC 后 OldGen 能回落，斜率 < 0 → ✅

### 3.4 线程与连接池

- `jvm_threads_live_threads`：稳定在 ±10%，不得持续上升
- HikariPool：`hikaricp_connections_active` 正常在低位；`hikaricp_connections_pending_threads` 长时间 > 0 → FAIL
- Lettuce/Jedis Redis 连接数：长时间稳定；`redis_connected_clients` 不得线性增长

### 3.5 幂等与对账

- 对账任务每 5 分钟跑一次：`sparrow_job_reconcile_fixed` + `sparrow_job_reconcile_cleaned` 两个 Counter 的 delta 应非常小（正常应为 0；若长期有增长说明写入链路有缺陷）
- `idempotent_record` / `delay_message_idempotent` 的 `uk_*` 冲突率在 1%~3%（重复触发保护正常生效），如果 0% 或 >20% 都需要再查

### 3.6 回调熔断器（若 soak 开启 callback URL 模式）

`resilience4j_circuitbreaker_state{name=...}`：
- 如果后端 sink mockbin 故意出错，观察熔断从 CLOSED → OPEN → HALF_OPEN → CLOSED 的自动恢复正常。

---

## 4. 运行期巡检（每日 3 次）

浸泡 72 小时期间，每 8 小时至少检查以下一次：

- [ ] Grafana 延迟 P99 面板（是否有突刺？是否持续爬升？）
- [ ] 3 个 Pod 的内存曲线是否正常，是否已重启（`kubectl get pods` / docker ps）
- [ ] MySQL：`SHOW PROCESSLIST` 是否有慢 SQL？`INNODB STATUS` deadlock？
- [ ] Redis：ZSet `sparrow:timewheel:tasks` size 是否与 DB PENDING 数一致（对账日志 diff）
- [ ] 告警通道（邮件/钉钉）是否收到 false positive / false negative

发现异常随时用 `kubectl top pods / nodes`、`docker stats`、`jcmd <pid> GC.heap_info`、`jmap -histo:live` 辅助定位。

---

## 5. 验收报告模板（浸泡结束填写）

```
Sparrow Scheduler 浸泡测试报告
===============================

- 测试日期：YYYY-MM-DD ~ YYYY-MM-DD (72h)
- 版本：commit SHA = xxxxxxx
- 部署形态：docker compose 单节点 / K8s 3 副本 × 4C2G
- 消息总量：1,000,123

1. K6 侧结果
  - http_req_failed : 0.0012% ✅
  - http_req_duration p(95)= 87ms; p(99)= 210ms ✅

2. 触发误差（从 DB /delay_message.status=SUCCESS 的 actual_trigger_time - expect_trigger_time 抽样 10 万条）
  - P50=82ms / P90=330ms / P99= 721ms ✅（< 1000ms）
  - Max = 1,833ms (发生在 12:31 对账任务重写 ZSet 期间，且仅 3 条，可接受)

3. 内存
  - Heap(G1 Old Gen) 首小时初值：428MB；浸泡 72h 末值：461MB
  - Full GC 之后回落：410MB → 无泄漏 ✅

4. 线程/连接
  - JVM threads live: 230±10；Hikari pending threads=0；Redis client 稳定 ✅

5. 幂等与对账
  - Fixed: 13（DB 恢复/重启场景），Cleaned: 217（终态残留） → 无异常 ✅
  - uk_task_fire_time 冲突率 1.3%；uk_msg_id 冲突率 0.8% ✅

6. 结论
  [ ] PASS —— 可以放行生产
  [ ] FAIL —— 原因：
```

---

## 6. 常见排障 Tips

| 现象 | 大概率原因 | 处理动作 |
| --- | --- | --- |
| 触发误差 P99 持续 > 2s | 时间轮并行度不够 / 回调线程池满 / GC 停顿 | 增大 PARALLEL_SHARD_COUNT、看 callback_executor 队列、调 JVM GC 参数 |
| DelayMessageReconcileJob 补写数 > 5% | 批量 submit 写 Redis 丢失 / Redis 主从不一致 | 检查 PersistentTimeWheel 写 Redis 的重试逻辑；核对 ZSet size vs DB COUNT |
| 老年代线性增长 | Spring AOP 动态类生成过多 / Caffeine 无界缓存 / Metrics 标签爆炸 | `jmap -histo:live` 定位；检查 Prometheus `jvm_classes_loaded_classes` |

---
