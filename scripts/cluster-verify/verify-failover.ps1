<#
.SYNOPSIS
    验证故障转移：停止一个节点，观察另一个节点接管
.DESCRIPTION
    1. 停止节点1（8080）
    2. 等待10秒观察节点2是否继续调度
    3. 检查节点2日志中是否持续有任务触发
#>

param(
    [string]$ProjectRoot = "d:\lg\project\SparrowScheduler"
)

$ErrorActionPreference = "Stop"
$logDir = "$ProjectRoot\scripts\cluster-verify\logs"
$node1Log = "$logDir\node1-8080.log"
$node2Log = "$logDir\node2-8081.log"

# 读取PID
$pidFile = "$ProjectRoot\scripts\cluster-verify\cluster-pids.json"
if (-not (Test-Path $pidFile)) {
    Write-Host "未找到集群PID文件，请先运行 start-cluster.ps1" -ForegroundColor Red
    exit 1
}

$pids = Get-Content $pidFile | ConvertFrom-Json
$node1Pid = $pids.Node1

Write-Host "========== 故障转移验证 ==========" -ForegroundColor Cyan
Write-Host "当前集群状态：" -ForegroundColor White
Write-Host "  节点1: PID=$node1Pid (端口8080)" -ForegroundColor White
Write-Host "  节点2: PID=$($pids.Node2) (端口8081)" -ForegroundColor White

# 记录停止前节点2日志行数
$node2Before = if (Test-Path $node2Log) { (Get-Content $node2Log).Count } else { 0 }

Write-Host ""
Write-Host "========== 步骤1：停止节点1（模拟故障） ==========" -ForegroundColor Cyan
try {
    Stop-Process -Id $node1Pid -Force
    Write-Host "节点1 (PID=$node1Pid) 已停止" -ForegroundColor Yellow
} catch {
    Write-Host "停止节点1失败: $_" -ForegroundColor Red
    exit 1
}

Write-Host ""
Write-Host "========== 步骤2：等待15秒观察节点2 ==========" -ForegroundColor Cyan
Write-Host "观察节点2是否自动接管调度..." -ForegroundColor Yellow
Start-Sleep -Seconds 15

# 读取节点2新增日志
$node2After = if (Test-Path $node2Log) { (Get-Content $node2Log).Count } else { 0 }
$node2NewLogs = if (Test-Path $node2Log) { Get-Content $node2Log | Select-Object -Skip $node2Before } else { @() }

# 检查节点2是否继续触发任务
$node2Triggers = $node2NewLogs | Where-Object { $_ -match "Executing scheduled task|Lock acquired" }

Write-Host ""
Write-Host "========== 步骤3：验证结果 ==========" -ForegroundColor Cyan
Write-Host "节点2在节点1停止后新增日志行数: $($node2After - $node2Before)" -ForegroundColor White
Write-Host "节点2在节点1停止后触发次数: $($node2Triggers.Count)" -ForegroundColor White

if ($node2Triggers.Count -gt 0) {
    Write-Host ""
    Write-Host "  结果: PASS - 节点2成功接管调度，故障转移正常" -ForegroundColor Green
    Write-Host ""
    Write-Host "  节点2接管后的触发日志示例：" -ForegroundColor White
    $node2Triggers | Select-Object -First 5 | ForEach-Object {
        Write-Host "    $_" -ForegroundColor Gray
    }
} else {
    Write-Host ""
    Write-Host "  结果: FAIL - 节点2未接管调度，请检查：" -ForegroundColor Red
    Write-Host "    1. 节点2是否正常运行" -ForegroundColor White
    Write-Host "    2. 任务是否仍在调度列表中" -ForegroundColor White
    Write-Host "    3. 分布式锁是否已释放（锁过期时间）" -ForegroundColor White
}

Write-Host ""
Write-Host "提示: 节点1已停止，如需恢复请重新运行 start-cluster.ps1" -ForegroundColor Yellow
