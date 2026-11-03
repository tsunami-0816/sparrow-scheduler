# 调度中心集群部署验证方案

## 一、验证目标

验证调度中心在双节点集群部署下的以下能力：

| 验证项 | 说明 |
|--------|------|
| 无重复执行 | 同一时刻仅一个节点触发任务，分布式锁 + 幂等校验双保险 |
| 故障自动转移 | 停掉正在调度的节点，另一个节点自动接管 |
| 日志正常记录 | 任务执行日志写入数据库，可在前端查询 |
| 指标端点可用 | 两个节点的 `/actuator/prometheus` 均正常返回指标 |

## 二、环境准备

### 2.1 前置条件

| 组件 | 版本要求 | 说明 |
|------|----------|------|
| JDK | 17+ | `java -version` 确认 |
| Maven | 3.8+ | `mvn -version` 确认 |
| MySQL | 8.0+ | 数据库 `sparrow_scheduler` 已创建并执行建表SQL |
| Redis | 6.0+ | 默认 `localhost:6379` |

### 2.2 数据库初始化

确保以下表已创建且有初始数据：

```sql
-- 确认核心表存在
SHOW TABLES LIKE 'scheduler_task';
SHOW TABLES LIKE 'scheduler_task_log';
SHOW TABLES LIKE 'executor_app';
SHOW TABLES LIKE 'executor_node';

-- 确认管理员账号已初始化（启动时自动创建）
SELECT user_id, username, role, status FROM sys_user WHERE username = 'admin';
```

### 2.3 项目结构说明

```
sparrow-scheduler/
├── sparrow-admin/              # 调度中心（集群节点）
├── sparrow-executor-sdk/       # 执行器SDK
├── sparrow-test-executor/      # 集群验证用测试执行器
├── sparrow-common/             # 公共模块
├── scripts/cluster-verify/     # 验证脚本
│   ├── start-cluster.ps1       # 启动双节点集群
│   ├── start-executor.ps1      # 启动测试执行器
│   ├── create-test-task.ps1    # 创建测试任务
│   ├── verify-cluster.ps1      # 执行验证检查
│   ├── verify-failover.ps1     # 验证故障转移
│   └── stop-cluster.ps1        # 停止所有进程
└── docs/cluster-verification.md # 本文档
```

## 三、详细验证步骤

### 步骤 1：编译项目

```powershell
cd d:\lg\project\SparrowScheduler
mvn clean package -DskipTests
```

**预期结果**：所有模块编译成功，生成以下 JAR 文件：
- `sparrow-admin/target/sparrow-admin.jar`
- `sparrow-test-executor/target/sparrow-test-executor.jar`

### 步骤 2：启动双节点集群

**方式一：使用脚本（推荐）**

```powershell
cd d:\lg\project\SparrowScheduler\scripts\cluster-verify
.\start-cluster.ps1
```

脚本会自动：
1. 编译项目
2. 启动节点1（端口 8080，JVM参数 `-Dnode.name=node-8080`）
3. 启动节点2（端口 8081，JVM参数 `-Dnode.name=node-8081`）
4. 健康检查

**方式二：手动启动**

打开两个终端，分别执行：

```powershell
# 终端1 - 节点1
java -Dnode.name=node-8080 -jar sparrow-admin/target/sparrow-admin.jar `
    --spring.profiles.active=dev --server.port=8080

# 终端2 - 节点2
java -Dnode.name=node-8081 -jar sparrow-admin/target/sparrow-admin.jar `
    --spring.profiles.active=dev --server.port=8081
```

**预期结果**：
- 两个终端都输出 `Started SparrowSchedulerApplication`
- 节点1日志包含 `初始化管理员账号成功: admin` （仅首次启动）
- 两个节点都输出 `任务调度引擎启动完成` 并加载运行中任务
- 健康检查 `http://localhost:8080/actuator/health` 和 `http://localhost:8081/actuator/health` 返回 `{"status":"UP"}`

### 步骤 3：启动测试执行器

```powershell
cd d:\lg\project\SparrowScheduler\scripts\cluster-verify
.\start-executor.ps1
```

**预期结果**：
- 执行器日志输出 `[执行器启动] 注册成功: appName=test-executor`
- 执行器日志输出 `已注册任务: cluster-test-second, cluster-test-shard, ...`
- 调度中心日志输出执行器注册和心跳信息

### 步骤 4：创建测试任务

```powershell
cd d:\lg\project\SparrowScheduler\scripts\cluster-verify
.\create-test-task.ps1
```

脚本会自动：
1. 调用 `POST /api/auth/login` 登录获取 JWT Token
2. 创建执行器应用 `test-executor`（如不存在）
3. 创建 Cron 任务 `cluster-test-second`（表达式 `* * * * * ?`，每秒执行）

**预期结果**：
- 输出 `创建测试任务成功！`
- 调度中心日志开始输出 `Executing scheduled task: taskId=...`

### 步骤 5：验证无重复执行

**方式一：使用验证脚本**

```powershell
.\verify-cluster.ps1 -ObserveSeconds 30
```

脚本会：
1. 检查两个节点的 Prometheus 端点
2. 观察 30 秒的任务执行情况
3. 分析日志统计触发次数
4. 输出 PASS/FAIL 结果

**方式二：手动验证**

观察两个节点的日志文件：

```powershell
# 终端1 - 实时查看节点1日志
Get-Content scripts\cluster-verify\logs\node1-8080.log -Wait -Tail 20

# 终端2 - 实时查看节点2日志
Get-Content scripts\cluster-verify\logs\node2-8081.log -Wait -Tail 20
```

**关键日志说明**：

| 日志关键字 | 含义 |
|-----------|------|
| `Lock acquired: taskId=..., lockKey=...` | 节点获取锁成功，将执行任务 |
| `Failed to acquire lock (another node executing)` | 节点获取锁失败，跳过本次调度（正常） |
| `Idempotent check passed` | 幂等校验通过，允许执行 |
| `Idempotent check failed (already executed)` | 幂等校验失败，跳过（防止重复） |
| `Executing scheduled task: taskId=...` | 任务实际触发执行 |
| `Lock released: taskId=...` | 锁已释放 |

**验证要点**：
- 每秒应只有一个节点输出 `Lock acquired` 和 `Executing scheduled task`
- 另一个节点可能输出 `Failed to acquire lock`（正常跳过）
- 30秒内总触发次数应约为 30 次（±2 次误差）
- 不应出现同一秒两个节点同时输出 `Executing scheduled task`

### 步骤 6：验证故障转移

```powershell
.\verify-failover.ps1
```

脚本会：
1. 停止节点1（PID 来自 start-cluster 保存的文件）
2. 等待 15 秒
3. 检查节点2是否继续触发任务
4. 输出 PASS/FAIL 结果

**手动验证方式**：

```powershell
# 1. 记录节点2当前日志行数
$before = (Get-Content scripts\cluster-verify\logs\node2-8081.log).Count

# 2. 停止节点1（Ctrl+C 或 kill 进程）

# 3. 等待15秒后检查节点2日志
Start-Sleep 15
$after = (Get-Content scripts\cluster-verify\logs\node2-8081.log).Count
Write-Host "节点2新增日志行数: $($after - $before)"

# 4. 检查是否有任务触发
Get-Content scripts\cluster-verify\logs\node2-8081.log | Select-Object -Skip $before | `
    Select-String "Executing scheduled task|Lock acquired"
```

**验证要点**：
- 节点1停止后，节点2应在短时间内（≤ 锁过期时间）接管调度
- 节点2日志应持续输出 `Lock acquired` 和 `Executing scheduled task`
- 不应出现调度中断超过 30 秒的情况

### 步骤 7：验证 Prometheus 指标

```powershell
# 检查节点1指标
Invoke-WebRequest http://localhost:8080/actuator/prometheus | `
    Select-Object -ExpandProperty Content | `
    Select-String "sparrow_scheduler"

# 检查节点2指标
Invoke-WebRequest http://localhost:8081/actuator/prometheus | `
    Select-Object -ExpandProperty Content | `
    Select-String "sparrow_scheduler"
```

**关键指标说明**：

| 指标名称 | 类型 | 说明 |
|----------|------|------|
| `sparrow_scheduler_trigger_total` | Counter | 任务触发次数（标签：taskType, result） |
| `sparrow_scheduler_error_ms` | Timer | 调度误差（毫秒） |
| `distributed_lock_acquire_total` | Counter | 分布式锁获取次数（标签：result） |
| `sparrow_delay_pending_messages` | Gauge | 待执行延时消息数 |
| `sparrow_executor_online_nodes` | Gauge | 在线执行器节点数 |

### 步骤 8：清理

```powershell
.\stop-cluster.ps1
```

## 四、测试执行器代码说明

测试执行器模块 `sparrow-test-executor` 提供 4 个测试任务：

| 任务名称 | Cron/触发方式 | 说明 |
|----------|--------------|------|
| `cluster-test-second` | `* * * * * ?`（每秒） | 高频任务，验证无重复执行 |
| `cluster-test-shard` | 手动触发 | 分片任务，验证分片参数传递 |
| `cluster-test-slow` | 手动触发 | 慢任务（3秒），验证阻塞策略 |
| `cluster-test-fail` | 手动触发 | 必失败任务，验证重试机制 |

### 核心代码

```java
@Component
public class ClusterTestJob {

    @SparrowJob(name = "cluster-test-second", description = "集群验证-秒级任务")
    public String executePerSecond() {
        int count = executeCount.incrementAndGet();
        String node = System.getProperty("node.name", "unknown");
        log.info("[集群验证] 秒级任务执行: count={}, time={}, node={}",
                count, LocalDateTime.now(), node);
        return "success: count=" + count;
    }
}
```

### 执行器配置

```yaml
sparrow:
  executor:
    admin-address: http://localhost:8080
    app-name: test-executor
    port: 9999
    heartbeat-interval: 10000
```

## 五、验证通过标准

### 5.1 无重复执行

| 检查项 | 通过标准 |
|--------|---------|
| 触发次数 | 30秒观察期内总触发次数 28~32 次 |
| 锁竞争 | 每秒仅一个节点输出 `Lock acquired` |
| 幂等校验 | 不出现同一 triggerTime 两次 `Idempotent check passed` |
| 日志唯一 | 同一秒不出现两个节点的 `Executing scheduled task` |

### 5.2 故障转移

| 检查项 | 通过标准 |
|--------|---------|
| 接管时间 | 节点停止后 30 秒内另一个节点恢复调度 |
| 持续调度 | 接管后持续输出 `Lock acquired` 和 `Executing scheduled task` |
| 锁释放 | 节点停止后锁自动过期（最长 10 秒），另一节点可获取 |
| 无遗漏 | 故障期间不丢失超过 30 秒的调度 |

### 5.3 日志记录

| 检查项 | 通过标准 |
|--------|---------|
| 日志写入 | `scheduler_task_log` 表有新增记录 |
| 字段完整 | logId、taskId、triggerTime、costMs、status 字段非空 |
| 前端可查 | 前端执行日志页面能查询到最新记录 |

### 5.4 Prometheus 指标

| 检查项 | 通过标准 |
|--------|---------|
| HTTP状态 | 两个节点 `/actuator/prometheus` 返回 200 |
| 指标存在 | 包含 `sparrow_scheduler_trigger_total` 指标 |
| 数值递增 | 观察期内 `trigger_total{result="success"}` 数值递增 |
| 锁指标 | 包含 `distributed_lock_acquire_total` 指标 |

## 六、常见问题排查

### 问题1：两个节点同时执行同一任务

**可能原因**：
- 分布式锁未生效（Redis 连接异常）
- 锁过期时间过短，任务执行中锁已释放
- 幂等校验被绕过

**排查步骤**：
```powershell
# 1. 检查Redis连接
redis-cli ping
# 应返回 PONG

# 2. 检查Redis中是否存在锁Key
redis-cli keys "sparrow:scheduler:lock:*"
# 应能看到锁Key

# 3. 检查幂等Key
redis-cli keys "sparrow:scheduler:idempotent:*"

# 4. 查看节点日志是否有锁相关错误
Select-String -Path scripts\cluster-verify\logs\node*.log -Pattern "lock|Lock"
```

**解决方案**：
- 确认两个节点连接的是同一个 Redis 实例
- 检查 `application-dev.yml` 中 Redis 配置是否一致
- 确认 `RedisDistributedLock` Bean 已正确注入

### 问题2：停止一个节点后另一个节点不接管

**可能原因**：
- 锁未过期（锁TTL太长）
- 任务未重新调度（`rescheduleAfterExecution` 逻辑异常）
- 时间轮指针停止推进

**排查步骤**：
```powershell
# 1. 检查Redis中锁是否还存在
redis-cli get "sparrow:scheduler:lock:{taskId}"
# 如果存在，等待锁过期或手动删除
redis-cli del "sparrow:scheduler:lock:{taskId}"

# 2. 检查节点2日志是否有时间轮推进日志
Select-String -Path scripts\cluster-verify\logs\node2-8081.log -Pattern "wheel|advance|tick"

# 3. 检查节点2是否加载了该任务
Select-String -Path scripts\cluster-verify\logs\node2-8081.log -Pattern "registered|loaded|task"
```

**解决方案**：
- 手动删除 Redis 中的锁 Key 释放锁
- 检查 `calculateLockExpireTime` 返回值是否合理
- 确认时间轮 `tick` 方法正常推进

### 问题3：任务未触发

**可能原因**：
- 任务状态为已停止（status != 1）
- Cron 表达式格式错误
- 执行器未注册或已下线
- 任务未加载到调度引擎

**排查步骤**：
```powershell
# 1. 检查任务状态
# 登录获取Token
$token = (Invoke-RestMethod -Uri "http://localhost:8080/api/auth/login" `
    -Method Post -Body '{"username":"admin","password":"123456"}' `   # ⚠️ 示例密码，请替换为实际密码
    -ContentType "application/json").data.token

# 查询任务列表
Invoke-RestMethod -Uri "http://localhost:8080/api/task/page?current=1&size=10" `
    -Method Get -Headers @{Authorization="Bearer $token"}

# 2. 检查执行器节点是否在线
Invoke-RestMethod -Uri "http://localhost:8080/api/executor-node/page?current=1&size=10" `
    -Method Get -Headers @{Authorization="Bearer $token"}

# 3. 检查执行器健康状态
Invoke-RestMethod -Uri "http://localhost:9999/api/health"

# 4. 检查调度引擎是否加载了任务
Select-String -Path scripts\cluster-verify\logs\node*.log -Pattern "Loaded task|registered task"
```

**解决方案**：
- 确认任务 `status=1`（运行中）
- 确认 Cron 表达式使用 Quartz 格式（6或7位，秒级用 `* * * * * ?`）
- 确认执行器已注册且心跳正常
- 重启调度中心重新加载任务

### 问题4：Prometheus 指标端点不可用

**可能原因**：
- Actuator 依赖未引入
- 暴露端点配置错误
- 安全拦截器阻止访问

**排查步骤**：
```powershell
# 1. 检查health端点
Invoke-RestMethod http://localhost:8080/actuator/health

# 2. 检查prometheus端点HTTP状态
Invoke-WebRequest http://localhost:8080/actuator/prometheus -UseBasicParsing

# 3. 检查是否有拦截器阻止
# 确认 WebConfig 中排除了 /actuator/** 路径
```

**解决方案**：
- 确认 `pom.xml` 包含 `spring-boot-starter-actuator` 和 `micrometer-registry-prometheus`
- 确认 `application.yml` 中 `management.endpoints.web.exposure.include` 包含 `prometheus`
- 确认 `JwtInterceptor` 排除了 `/actuator/**` 路径

### 问题5：端口冲突

**排查步骤**：
```powershell
# 检查端口占用
Get-NetTCPConnection -LocalPort 8080 -State Listen
Get-NetTCPConnection -LocalPort 8081 -State Listen
Get-NetTCPConnection -LocalPort 9999 -State Listen

# 查看占用进程
Get-Process -Id (Get-NetTCPConnection -LocalPort 8080).OwningProcess
```

**解决方案**：
- 使用 `stop-cluster.ps1` 停止所有进程
- 或手动 `Stop-Process -Id <PID> -Force`

## 七、集群调度原理简述

```
                    ┌──────────────────────────────────────────┐
                    │              Redis (共享)                  │
                    │  ┌─────────────────────────────────────┐  │
                    │  │ sparrow:scheduler:lock:{taskId}     │  │  分布式锁
                    │  │ sparrow:scheduler:idempotent:{...}  │  │  幂等校验
                    │  └─────────────────────────────────────┘  │
                    └──────────┬───────────────┬────────────────┘
                               │               │
                    ┌──────────┴──────┐ ┌──────┴──────────┐
                    │   节点1 (8080)   │ │   节点2 (8081)   │
                    │                 │ │                 │
                    │  时间轮触发 ──────┼─┼──── 竞争锁      │
                    │  tryLock ────────┼─┼──── tryLock     │
                    │  ✓ 获取锁 → 执行  │ │  ✗ 跳过         │
                    │  释放锁 ─────────┘ │                 │
                    │                 │ │  节点1停止后     │
                    │                 │ │  tryLock ✓       │
                    │                 │ │  → 接管执行       │
                    └─────────────────┘ └─────────────────┘
                               │               │
                    ┌──────────┴───────────────┴────────────────┐
                    │           MySQL (共享)                      │
                    │  scheduler_task / scheduler_task_log / ...  │
                    └─────────────────────────────────────────────┘
```

**核心机制**：
1. **时间轮触发**：两个节点的时间轮独立推进，同一时刻都可能触发同一任务
2. **分布式锁竞争**：`tryLock(key, 0, expireMs)` 等待时间为0，仅一个节点获取成功
3. **幂等校验**：基于 `taskId + triggerTime` 的 SETNX，防止锁失效后的重复执行
4. **自动接管**：节点故障后锁自动过期，存活节点获取锁并继续调度
