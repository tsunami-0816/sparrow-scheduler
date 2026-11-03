<#
.SYNOPSIS
    创建集群验证测试任务
.DESCRIPTION
    1. 登录获取 JWT Token
    2. 创建执行器应用（如不存在）
    3. 创建每秒执行一次的测试任务
#>

param(
    [string]$AdminUrl = "http://localhost:8080",
    [string]$Username = "admin",
    [string]$Password = "123456"  # ⚠️ 示例密码，请通过 -Password 参数传入实际密码
)

$ErrorActionPreference = "Stop"

Write-Host "========== 步骤1：登录获取Token ==========" -ForegroundColor Cyan

$loginBody = @{ username = $Username; password = $Password } | ConvertTo-Json
$loginResp = Invoke-RestMethod -Uri "$AdminUrl/api/auth/login" -Method Post -Body $loginBody -ContentType "application/json"
$token = $loginResp.data.token
Write-Host "登录成功，Token: $($token.Substring(0, 20))..." -ForegroundColor Green

$headers = @{ Authorization = "Bearer $token" }

Write-Host "========== 步骤2：创建执行器应用 ==========" -ForegroundColor Cyan

# 查询是否已有 test-executor 应用
try {
    $appsResp = Invoke-RestMethod -Uri "$AdminUrl/api/executor-app/page?current=1&size=100" -Method Get -Headers $headers
    $existing = $appsResp.data.records | Where-Object { $_.appName -eq "test-executor" } | Select-Object -First 1
    if ($existing) {
        $appId = $existing.appId
        Write-Host "执行器应用已存在: appId=$appId" -ForegroundColor Green
    }
} catch {
    Write-Host "查询执行器应用列表失败，尝试直接创建..." -ForegroundColor Yellow
}

if (-not $appId) {
    $appBody = @{
        appName         = "test-executor"
        appDesc         = "集群验证测试执行器"
        routeStrategy   = "ROUND_ROBIN"
        status          = 1
    } | ConvertTo-Json

    try {
        $appResp = Invoke-RestMethod -Uri "$AdminUrl/api/executor-app" -Method Post -Body $appBody -Headers $headers -ContentType "application/json"
        $appId = $appResp.data
        Write-Host "创建执行器应用成功: appId=$appId" -ForegroundColor Green
    } catch {
        Write-Host "创建执行器应用失败: $_" -ForegroundColor Yellow
        Write-Host "尝试查询已有应用..." -ForegroundColor Yellow
        $appsResp = Invoke-RestMethod -Uri "$AdminUrl/api/executor-app/page?current=1&size=100" -Method Get -Headers $headers
        $existing = $appsResp.data.records | Where-Object { $_.appName -eq "test-executor" } | Select-Object -First 1
        if ($existing) {
            $appId = $existing.appId
            Write-Host "找到已有应用: appId=$appId" -ForegroundColor Green
        }
    }
}

if (-not $appId) {
    # 手动指定 appId（创建后从数据库获取）
    Write-Host "无法自动获取 appId，请手动执行 SQL 查询:" -ForegroundColor Red
    Write-Host "  SELECT app_id FROM executor_app WHERE app_name='test-executor';" -ForegroundColor White
    Write-Host "然后重新运行此脚本并传入 -AppId 参数" -ForegroundColor White
    return
}

Write-Host "========== 步骤3：创建测试任务 ==========" -ForegroundColor Cyan

# 检查任务是否已存在
try {
    $tasksResp = Invoke-RestMethod -Uri "$AdminUrl/api/task/page?current=1&size=100" -Method Get -Headers $headers
    $existingTask = $tasksResp.data.records | Where-Object { $_.taskName -eq "cluster-test-second" } | Select-Object -First 1
    if ($existingTask) {
        Write-Host "测试任务已存在: taskId=$($existingTask.taskId)，跳过创建" -ForegroundColor Yellow
        Write-Host "如需重新创建，请先删除现有任务。" -ForegroundColor White
        return
    }
} catch {
    Write-Host "查询任务列表失败，继续尝试创建..." -ForegroundColor Yellow
}

# 创建每秒执行一次的 Cron 任务
# Quartz Cron: * * * * * ? 表示每秒执行
$taskBody = @{
    taskName        = "cluster-test-second"
    taskType        = "CRON"
    cronExpression  = "* * * * * ?"
    executorAppId   = $appId
    routeStrategy   = "ROUND_ROBIN"
    executeMode     = "SINGLE"
    blockStrategy   = "DISCARD"
    retryCount      = 0
    timeoutSeconds  = 10
    status          = 1
    remark          = "集群验证-每秒执行"
} | ConvertTo-Json

try {
    $taskResp = Invoke-RestMethod -Uri "$AdminUrl/api/task" -Method Post -Body $taskBody -Headers $headers -ContentType "application/json"
    Write-Host "创建测试任务成功！" -ForegroundColor Green
    Write-Host "  任务名称: cluster-test-second" -ForegroundColor White
    Write-Host "  Cron表达式: * * * * * ? (每秒执行)" -ForegroundColor White
    Write-Host "  执行器: test-executor (appId=$appId)" -ForegroundColor White
} catch {
    Write-Host "创建任务失败: $_" -ForegroundColor Red
    Write-Host "请检查 /api/task 接口是否存在以及参数是否正确。" -ForegroundColor Yellow
}

Write-Host ""
Write-Host "========== 完成 ==========" -ForegroundColor Green
Write-Host "任务已创建并启动，请观察两个节点的日志输出。" -ForegroundColor White
Write-Host "  节点1日志: scripts\cluster-verify\logs\node1-8080.log" -ForegroundColor Gray
Write-Host "  节点2日志: scripts\cluster-verify\logs\node2-8081.log" -ForegroundColor Gray
