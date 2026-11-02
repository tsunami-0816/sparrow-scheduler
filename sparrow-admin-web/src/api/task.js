import request from '@/utils/request'

// ==================== 任务管理 ====================

// 任务列表（分页）
export function getTaskList(params) {
  return request({
    url: '/tasks/page',
    method: 'get',
    params
  })
}

// 任务详情
export function getTaskDetail(taskId) {
  return request({
    url: `/tasks/${taskId}`,
    method: 'get'
  })
}

// 创建任务
export function createTask(data) {
  return request({
    url: '/tasks',
    method: 'post',
    data
  })
}

// 更新任务
export function updateTask(taskId, data) {
  return request({
    url: `/tasks/${taskId}`,
    method: 'put',
    data
  })
}

// 删除任务
export function deleteTask(taskId) {
  return request({
    url: `/tasks/${taskId}`,
    method: 'delete'
  })
}

// 启动任务
export function startTask(taskId) {
  return request({
    url: `/tasks/${taskId}/start`,
    method: 'post'
  })
}

// 停止任务
export function stopTask(taskId) {
  return request({
    url: `/tasks/${taskId}/stop`,
    method: 'post'
  })
}

// 手动执行一次
export function executeTask(taskId) {
  return request({
    url: `/tasks/${taskId}/execute`,
    method: 'post'
  })
}

// ==================== 执行日志 ====================

// 执行日志列表（分页）
export function getLogList(params) {
  return request({
    url: '/tasks/logs/page',
    method: 'get',
    params
  })
}

// 执行日志详情
export function getLogDetail(logId) {
  return request({
    url: `/tasks/logs/${logId}`,
    method: 'get'
  })
}

// 重跑失败任务
export function rerunLog(logId) {
  return request({
    url: `/tasks/logs/${logId}/rerun`,
    method: 'post'
  })
}

// 批量重跑失败任务
export function batchRerunLogs(logIds) {
  return request({
    url: '/tasks/logs/rerun/batch',
    method: 'post',
    data: { logIds }
  })
}

// ==================== 执行器 ====================

// 获取执行器列表（下拉选择用）
export function getExecutorList() {
  return request({
    url: '/executors/apps/list',
    method: 'get'
  })
}

// 获取执行器应用上注册的Job列表（下拉选择用）
export function getExecutorJobs(appId) {
  return request({
    url: `/executors/apps/${appId}/jobs`,
    method: 'get'
  })
}

// ==================== Cron表达式 ====================

// 校验Cron表达式
export function validateCron(cronExpression) {
  return request({
    url: '/tasks/cron/validate',
    method: 'post',
    data: { cronExpression }
  })
}

// 获取Cron下次执行时间
export function getCronNextTime(cronExpression) {
  return request({
    url: '/tasks/cron/next',
    method: 'post',
    data: { cronExpression }
  })
}
