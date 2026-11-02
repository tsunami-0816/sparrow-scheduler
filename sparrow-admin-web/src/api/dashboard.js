import request from '@/utils/request'

// 获取统计卡片数据
export function getStatCards() {
  return request({
    url: '/dashboard/stat-cards',
    method: 'get'
  })
}

// 近7天任务执行趋势
export function getTaskTrend() {
  return request({
    url: '/dashboard/task-trend',
    method: 'get'
  })
}

// 近24小时延时消息触发趋势
export function getDelayTrend() {
  return request({
    url: '/dashboard/delay-trend',
    method: 'get'
  })
}

// 任务执行成功率占比
export function getSuccessRate() {
  return request({
    url: '/dashboard/success-rate',
    method: 'get'
  })
}

// 执行器节点状态分布
export function getNodeDistribution() {
  return request({
    url: '/dashboard/node-distribution',
    method: 'get'
  })
}

// 最近执行日志
export function getRecentLogs(limit = 10) {
  return request({
    url: '/dashboard/recent-logs',
    method: 'get',
    params: { limit }
  })
}

// 获取仪表盘全部数据（一次请求）
export function getOverview() {
  return request({
    url: '/dashboard/overview',
    method: 'get'
  })
}
