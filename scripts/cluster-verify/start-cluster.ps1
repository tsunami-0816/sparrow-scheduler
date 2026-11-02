<#
.SYNOPSIS
    启动调度中心双节点集群（端口 8080、8081）
.DESCRIPTION
    1. 编译整个项目
    2. 启动节点1（端口8080，profile=dev）
    3. 启动节点2（端口8081，profile=dev）
    4. 等待两个节点健康检查通过
.NOTES
    前置条件：MySQL已启动、Redis已启动、数据库已初始化
#>

param(
    [string]$ProjectRoot = "d:\lg\project\SparrowScheduler"
)

$ErrorActionPreference = "Stop"

Write-Host "========== 步骤1：编译项目 ==========" -ForegroundColor Cyan
Set-Location $ProjectRoot
mvn clean package -DskipTests -q
if ($LASTEXITCODE -ne 0) {
    Write-Host "编译失败！" -ForegroundColor Red
    exit 1
}
Write-Host "编译完成。" -ForegroundColor Green

$AdminJar = "$ProjectRoot\sparrow-admin\target\sparrow-admin.jar"
if (-not (Test-Path $AdminJar)) {
    Write-Host "找不到 sparrow-admin.jar，请检查编译结果。" -ForegroundColor Red
    exit 1
}

Write-Host "========== 步骤2：启动节点1（端口8080） ==========" -ForegroundColor Cyan
$node1Log = "$ProjectRoot\scripts\cluster-verify\logs\node1-8080.log"
$node1Dir = Split-Path $node1Log
if (-not (Test-Path $node1Dir)) { New-Item -ItemType Directory -Path $node1Dir -Force | Out-Null }

$proc1 = Start-Process -FilePath "java" `
    -ArgumentList "-Dnode.name=node-8080", "-jar", $AdminJar, `
        "--spring.profiles.active=dev", "--server.port=8080" `
    -RedirectStandardOutput $node1Log `
    -RedirectStandardError "$node1Dir\node1-8080.err.log" `
    -PassThru -WindowStyle Hidden

Write-Host "节点1 PID: $($proc1.Id)，等待启动..." -ForegroundColor Yellow
Start-Sleep -Seconds 15

Write-Host "========== 步骤3：启动节点2（端口8081） ==========" -ForegroundColor Cyan
$node2Log = "$ProjectRoot\scripts\cluster-verify\logs\node2-8081.log"

$proc2 = Start-Process -FilePath "java" `
    -ArgumentList "-Dnode.name=node-8081", "-jar", $AdminJar, `
        "--spring.profiles.active=dev", "--server.port=8081" `
    -RedirectStandardOutput $node2Log `
    -RedirectStandardError "$node1Dir\node2-8081.err.log" `
    -PassThru -WindowStyle Hidden

Write-Host "节点2 PID: $($proc2.Id)，等待启动..." -ForegroundColor Yellow
Start-Sleep -Seconds 15

Write-Host "========== 步骤4：健康检查 ==========" -ForegroundColor Cyan
$healthOk = $true
foreach ($port in @(8080, 8081)) {
    try {
        $resp = Invoke-RestMethod -Uri "http://localhost:$port/actuator/health" -Method Get -TimeoutSec 5
        if ($resp.status -eq "UP") {
            Write-Host "  端口 $port 健康检查: UP" -ForegroundColor Green
        } else {
            Write-Host "  端口 $port 健康检查: $($resp.status)" -ForegroundColor Red
            $healthOk = $false
        }
    } catch {
        Write-Host "  端口 $port 健康检查失败: $_" -ForegroundColor Red
        $healthOk = $false
    }
}

# 保存PID供后续脚本使用
$Pids = @{ Node1 = $proc1.Id; Node2 = $proc2.Id }
$Pids | ConvertTo-Json | Set-Content "$ProjectRoot\scripts\cluster-verify\cluster-pids.json"

if ($healthOk) {
    Write-Host ""
    Write-Host "========== 集群启动成功 ==========" -ForegroundColor Green
    Write-Host "  节点1: http://localhost:8080  (PID: $($proc1.Id))" -ForegroundColor White
    Write-Host "  节点2: http://localhost:8081  (PID: $($proc2.Id))" -ForegroundColor White
    Write-Host "  日志目录: $node1Dir" -ForegroundColor White
    Write-Host ""
    Write-Host "提示: 运行 stop-cluster.ps1 停止集群" -ForegroundColor Yellow
} else {
    Write-Host ""
    Write-Host "集群启动异常，请检查日志文件。" -ForegroundColor Red
}
