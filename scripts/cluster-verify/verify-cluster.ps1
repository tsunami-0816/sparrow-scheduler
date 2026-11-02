<#
.SYNOPSIS
    集群验证检查脚本
.DESCRIPTION
    执行以下验证：
    1. 检查两个节点 Prometheus 指标端点可用性
    2. 分析日志验证无重复执行
    3. 验证分布式锁交替获取
    4. 检查任务执行日志记录
#>

param(
    [string]$ProjectRoot = "d:\lg\project\SparrowScheduler",
    [int]$ObserveSeconds = 30
)

$ErrorActionPreference = "Stop"
$logDir = "$ProjectRoot\scripts\cluster-verify\logs"
$node1Log = "$logDir\node1-8080.log"
$node2Log = "$logDir\node2-8081.log"

Write-Host "========== 验证1：Prometheus 指标端点 ==========" -ForegroundColor Cyan
foreach ($port in @(8080, 8081)) {
    try {
        $resp = Invoke-WebRequest -Uri "http://localhost:$port/actuator/prometheus" -Method Get -TimeoutSec 5
        $metrics = $resp.Content
        $hasSchedulerMetrics = $metrics -match "sparrow_scheduler_trigger_total"
        $hasLockMetrics = $metrics -match "distributed_lock_acquire_total"
        Write-Host "  端口 $port Prometheus 端点: OK (HTTP $($resp.StatusCode))" -ForegroundColor Green
        Write-Host "    - 调度指标 sparrow_scheduler_trigger_total: $(if ($hasSchedulerMetrics) {'存在'} else {'不存在'})" -ForegroundColor White
        Write-Host "    - 锁指标 distributed_lock_acquire_total: $(if ($hasLockMetrics) {'存在'} else {'不存在'})" -ForegroundColor White
    } catch {
        Write-Host "  端口 $port Prometheus 端点: 失败 - $_" -ForegroundColor Red
    }
}

Write-Host ""
Write-Host "========== 验证2：观察任务执行 $ObserveSeconds 秒 ==========" -ForegroundColor Cyan
Write-Host "请在此时观察两个节点的日志输出..." -ForegroundColor Yellow
Write-Host "  节点1: tail -f $node1Log" -ForegroundColor Gray
Write-Host "  节点2: tail -f $node2Log" -ForegroundColor Gray
Write-Host ""

# 记录观察前日志行数
$node1Before = if (Test-Path $node1Log) { (Get-Content $node1Log).Count } else { 0 }
$node2Before = if (Test-Path $node2Log) { (Get-Content $node2Log).Count } else { 0 }

Start-Sleep -Seconds $ObserveSeconds

# 读取观察期间新增的日志
$node1After = if (Test-Path $node1Log) { (Get-Content $node1Log).Count } else { 0 }
$node2After = if (Test-Path $node2Log) { (Get-Content $node2Log).Count } else { 0 }

Write-Host "观察完成。" -ForegroundColor Yellow
Write-Host "  节点1新增日志行数: $($node1After - $node1Before)" -ForegroundColor White
Write-Host "  节点2新增日志行数: $($node2After - $node2Before)" -ForegroundColor White

Write-Host ""
Write-Host "========== 验证3：分析无重复执行 ==========" -ForegroundColor Cyan

# 提取观察期间的触发日志
$node1NewLogs = if (Test-Path $node1Log) { Get-Content $node1Log | Select-Object -Skip $node1Before } else { @() }
$node2NewLogs = if (Test-Path $node2Log) { Get-Content $node2Log | Select-Object -Skip $node2Before } else { @() }

# 查找 "Executing scheduled task" 日志（表示实际触发了任务）
$node1Triggers = $node1NewLogs | Where-Object { $_ -match "Executing scheduled task" }
$node2Triggers = $node2NewLogs | Where-Object { $_ -match "Executing scheduled task" }

# 查找 "Lock acquired" 日志
$node1Locks = $node1NewLogs | Where-Object { $_ -match "Lock acquired" }
$node2Locks = $node2NewLogs | Where-Object { $_ -match "Lock acquired" }

# 查找 "Failed to acquire lock" 日志
$node1Skips = $node1NewLogs | Where-Object { $_ -match "Failed to acquire lock" }
$node2Skips = $node2NewLogs | Where-Object { $_ -match "Failed to acquire lock" }

Write-Host "  节点1 触发次数: $($node1Triggers.Count)  | 获取锁: $($node1Locks.Count)  | 跳过: $($node1Skips.Count)" -ForegroundColor White
Write-Host "  节点2 触发次数: $($node2Triggers.Count)  | 获取锁: $($node2Locks.Count)  | 跳过: $($node2Skips.Count)" -ForegroundColor White

$totalTriggers = $node1Triggers.Count + $node2Triggers.Count
$expectedTriggers = $ObserveSeconds  # 每秒一次

Write-Host ""
Write-Host "  预期触发总数（${ObserveSeconds}秒）: $expectedTriggers" -ForegroundColor White
Write-Host "  实际触发总数: $totalTriggers" -ForegroundColor White

if ($totalTriggers -gt 0 -and $totalTriggers -le ($expectedTriggers + 5)) {
    Write-Host "  结果: PASS - 触发次数在合理范围内，无重复执行" -ForegroundColor Green
} elseif ($totalTriggers -eq 0) {
    Write-Host "  结果: WARN - 未检测到任务触发，请检查任务是否已创建并启动" -ForegroundColor Yellow
} else {
    Write-Host "  结果: FAIL - 触发次数异常，可能存在重复执行" -ForegroundColor Red
}

# 检查是否有两个节点同时获取锁的情况
if ($node1Locks.Count -gt 0 -and $node2Locks.Count -gt 0) {
    Write-Host "  两个节点都获取过锁（正常交替调度）" -ForegroundColor Green
} elseif ($totalTriggers -gt 0) {
    Write-Host "  仅一个节点获取锁（可能另一个节点未参与调度）" -ForegroundColor Yellow
}

Write-Host ""
Write-Host "========== 验证4：任务执行日志记录 ==========" -ForegroundColor Cyan

# 检查是否有 "Task executed" 或日志记录相关输出
$hasExecLog = ($node1NewLogs + $node2NewLogs) | Where-Object { $_ -match "Task executed|任务执行" }
if ($hasExecLog) {
    Write-Host "  任务执行日志: 存在" -ForegroundColor Green
} else {
    Write-Host "  任务执行日志: 未检测到（可能是模拟执行模式）" -ForegroundColor Yellow
}

Write-Host ""
Write-Host "========== 验证总结 ==========" -ForegroundColor Cyan
Write-Host "详细日志分析请手动查看：" -ForegroundColor White
Write-Host "  节点1: $node1Log" -ForegroundColor Gray
Write-Host "  节点2: $node2Log" -ForegroundColor Gray
Write-Host ""
Write-Host "关键日志关键字：" -ForegroundColor White
Write-Host "  - 'Lock acquired'    : 节点获取锁并执行任务" -ForegroundColor Gray
Write-Host "  - 'Failed to acquire': 节点未获取锁（正常跳过）" -ForegroundColor Gray
Write-Host "  - 'Idempotent check' : 幂等校验" -ForegroundColor Gray
Write-Host "  - 'Executing scheduled task' : 任务实际触发" -ForegroundColor Gray
