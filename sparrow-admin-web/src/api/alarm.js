import request from '@/utils/request'

// ==================== 告警配置管理 ====================

// 获取告警配置列表（分页）
export function getAlarmConfigs(params) {
  return request({
    url: '/alarm/configs',
    method: 'get',
    params
  })
}

// 创建告警配置
export function createAlarmConfig(data) {
  return request({
    url: '/alarm/configs',
    method: 'post',
    data
  })
}

// 更新告警配置
export function updateAlarmConfig(data) {
  return request({
    url: '/alarm/configs',
    method: 'put',
    data
  })
}

// 删除告警配置
export function deleteAlarmConfig(configId) {
  return request({
    url: `/alarm/configs/${configId}`,
    method: 'delete'
  })
}

// 切换配置启用状态
export function toggleAlarmConfig(configId) {
  return request({
    url: `/alarm/configs/${configId}/toggle`,
    method: 'post'
  })
}

// 测试告警渠道
export function testAlarmChannel(data) {
  return request({
    url: '/alarm/configs/test',
    method: 'post',
    data
  })
}

// ==================== 告警记录 ====================

// 获取告警记录（分页）
export function getAlarmRecords(params) {
  return request({
    url: '/alarm/records',
    method: 'get',
    params
  })
}

// ==================== 枚举选项 ====================

// 获取告警相关枚举
export function getAlarmEnums() {
  return request({
    url: '/alarm/enums',
    method: 'get'
  })
}

// 手动触发告警（测试用）
export function triggerAlarm(data) {
  return request({
    url: '/alarm/trigger',
    method: 'post',
    data
  })
}

// 发送恢复通知
export function sendRecoveryNotice(data) {
  return request({
    url: '/alarm/recovery',
    method: 'post',
    data
  })
}
