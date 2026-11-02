<#
.SYNOPSIS
    停止所有集群相关进程
#>

param(
    [string]$ProjectRoot = "d:\lg\project\SparrowScheduler"
)

$ErrorActionPreference = "SilentlyContinue"

# 读取PID文件
$pidFile = "$ProjectRoot\scripts\cluster-verify\cluster-pids.json"
if (Test-Path $pidFile) {
    $pids = Get-Content $pidFile | ConvertFrom-Json
    foreach ($prop in $pids.PSObject.Properties) {
        $pidVal = $prop.Value
        try {
            $proc = Get-Process -Id $pidVal -ErrorAction SilentlyContinue
            if ($proc) {
                Stop-Process -Id $pidVal -Force
                Write-Host "已停止 $($prop.Name): PID=$pidVal" -ForegroundColor Yellow
            }
        } catch {
            Write-Host "$($prop.Name) (PID=$pidVal) 已不在运行" -ForegroundColor Gray
        }
    }
    Remove-Item $pidFile -Force
}

# 查找并停止执行器进程
$executorProcs = Get-Process -Name "java" -ErrorAction SilentlyContinue | Where-Object {
    $_.CommandLine -match "sparrow-test-executor" -or $_.MainWindowTitle -match "executor"
}

foreach ($proc in $executorProcs) {
    Stop-Process -Id $proc.Id -Force
    Write-Host "已停止执行器进程: PID=$($proc.Id)" -ForegroundColor Yellow
}

# 兜底：按端口查找
foreach ($port in @(8080, 8081, 9999)) {
    $connections = Get-NetTCPConnection -LocalPort $port -State Listen -ErrorAction SilentlyContinue
    foreach ($conn in $connections) {
        try {
            Stop-Process -Id $conn.OwningProcess -Force
            Write-Host "已停止端口 $port 的进程: PID=$($conn.OwningProcess)" -ForegroundColor Yellow
        } catch {
            # 忽略
        }
    }
}

Write-Host ""
Write-Host "所有集群进程已停止。" -ForegroundColor Green
