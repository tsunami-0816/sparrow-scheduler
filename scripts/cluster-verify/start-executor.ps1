<#
.SYNOPSIS
    启动测试执行器
.DESCRIPTION
    启动 sparrow-test-executor，自动向调度中心注册并上报心跳。
#>

param(
    [string]$ProjectRoot = "d:\lg\project\SparrowScheduler",
    [int]$Port = 9999
)

$ErrorActionPreference = "Stop"

$ExecutorJar = "$ProjectRoot\sparrow-test-executor\target\sparrow-test-executor.jar"
if (-not (Test-Path $ExecutorJar)) {
    Write-Host "编译项目..." -ForegroundColor Cyan
    Set-Location $ProjectRoot
    mvn clean package -DskipTests -pl sparrow-test-executor -am -q
    if ($LASTEXITCODE -ne 0) {
        Write-Host "编译失败！" -ForegroundColor Red
        exit 1
    }
}

$logDir = "$ProjectRoot\scripts\cluster-verify\logs"
if (-not (Test-Path $logDir)) { New-Item -ItemType Directory -Path $logDir -Force | Out-Null }

$executorLog = "$logDir\executor-$Port.log"

Write-Host "========== 启动测试执行器（端口 $Port） ==========" -ForegroundColor Cyan

$proc = Start-Process -FilePath "java" `
    -ArgumentList "-Dnode.name=executor-$Port", "-jar", $ExecutorJar, `
        "--server.port=$Port", `
        "--sparrow.executor.port=$Port", `
        "--sparrow.executor.app-name=test-executor" `
    -RedirectStandardOutput $executorLog `
    -RedirectStandardError "$logDir\executor-$Port.err.log" `
    -PassThru -WindowStyle Hidden

Write-Host "执行器 PID: $($proc.Id)" -ForegroundColor Yellow
Start-Sleep -Seconds 8

# 健康检查
try {
    $resp = Invoke-RestMethod -Uri "http://localhost:$Port/api/health" -Method Get -TimeoutSec 5
    Write-Host "执行器健康检查: $($resp.status), appName=$($resp.appName), jobCount=$($resp.jobCount)" -ForegroundColor Green
} catch {
    Write-Host "执行器健康检查失败，请检查日志: $executorLog" -ForegroundColor Red
}

Write-Host ""
Write-Host "测试执行器已启动: http://localhost:$Port" -ForegroundColor Green
Write-Host "已注册任务: cluster-test-second, cluster-test-shard, cluster-test-slow, cluster-test-fail" -ForegroundColor White
Write-Host "日志: $executorLog" -ForegroundColor White
