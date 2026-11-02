import request from '@/utils/request'

// ==================== 延时消息接口 ====================

/**
 * 分页查询延时消息列表
 * @param {Object} params - 查询参数
 * @param {number} params.current - 当前页
 * @param {number} params.size - 每页大小
 * @param {string} [params.topic] - 消息Topic
 * @param {string} [params.bizId] - 业务ID
 * @param {number} [params.status] - 状态
 * @param {string} [params.startTime] - 开始时间
 * @param {string} [params.endTime] - 结束时间
 */
export function getDelayMessageList(params) {
  return request({
    url: '/delay-messages/page',
    method: 'get',
    params
  })
}

/**
 * 查询延时消息详情
 * @param {number} msgId - 消息ID
 */
export function getDelayMessageDetail(msgId) {
  return request({
    url: `/delay-messages/${msgId}`,
    method: 'get'
  })
}

/**
 * 投递延时消息
 * @param {Object} data - 消息数据
 * @param {string} data.topic - 消息Topic
 * @param {string} data.bizId - 业务ID
 * @param {string} data.body - 消息体
 * @param {number} data.delayMs - 延时毫秒数
 * @param {string} [data.callbackUrl] - 回调URL
 * @param {number} [data.maxRetry] - 最大重试次数
 */
export function deliverMessage(data) {
  return request({
    url: '/delay-messages',
    method: 'post',
    data
  })
}

/**
 * 取消延时消息
 * @param {number} msgId - 消息ID
 */
export function cancelDelayMessage(msgId) {
  return request({
    url: `/delay-messages/${msgId}/cancel`,
    method: 'post'
  })
}

// ==================== 死信消息接口 ====================

/**
 * 分页查询死信消息列表
 * @param {Object} params - 查询参数
 * @param {number} params.current - 当前页
 * @param {number} params.size - 每页大小
 * @param {string} [params.topic] - 消息Topic
 * @param {string} [params.bizId] - 业务ID
 * @param {number} [params.status] - 状态
 * @param {string} [params.deadReason] - 死信原因
 * @param {string} [params.startTime] - 开始时间
 * @param {string} [params.endTime] - 结束时间
 */
export function getDeadMessageList(params) {
  return request({
    url: '/notify/dead/list',
    method: 'get',
    params
  })
}

/**
 * 查询死信消息详情
 * @param {number} msgId - 消息ID
 */
export function getDeadMessageDetail(msgId) {
  return request({
    url: `/notify/dead/${msgId}`,
    method: 'get'
  })
}

/**
 * 按Topic查询死信消息列表
 * @param {string} topic - 消息Topic
 * @param {Object} params - 分页参数
 */
export function getDeadMessageListByTopic(topic, params) {
  return request({
    url: `/notify/dead/topic/${topic}`,
    method: 'get',
    params
  })
}

/**
 * 统计指定Topic的死信数量
 * @param {string} topic - 消息Topic
 */
export function countDeadMessageByTopic(topic) {
  return request({
    url: `/notify/dead/count/${topic}`,
    method: 'get'
  })
}

/**
 * 人工重发单条死信消息
 * @param {number} msgId - 死信消息ID
 * @param {Object} [data] - 重发参数
 */
export function resendDeadMessage(msgId, data) {
  return request({
    url: `/notify/dead/resend/${msgId}`,
    method: 'post',
    data: data || {}
  })
}

/**
 * 批量重发死信消息
 * @param {Array<number>} msgIds - 死信消息ID列表
 */
export function batchResendDeadMessages(msgIds) {
  return request({
    url: '/notify/dead/resend/batch',
    method: 'post',
    data: msgIds
  })
}

/**
 * 按Topic批量重发死信消息
 * @param {string} topic - 消息Topic
 */
export function resendDeadMessagesByTopic(topic) {
  return request({
    url: `/notify/dead/resend/topic/${topic}`,
    method: 'post'
  })
}

/**
 * 删除单条死信消息
 * @param {number} msgId - 死信消息ID
 */
export function deleteDeadMessage(msgId) {
  return request({
    url: `/notify/dead/${msgId}`,
    method: 'delete'
  })
}

/**
 * 批量删除死信消息
 * @param {Array<number>} msgIds - 死信消息ID列表
 */
export function batchDeleteDeadMessages(msgIds) {
  return request({
    url: '/notify/dead/batch',
    method: 'delete',
    data: msgIds
  })
}

/**
 * 按Topic删除所有死信消息
 * @param {string} topic - 消息Topic
 */
export function deleteDeadMessagesByTopic(topic) {
  return request({
    url: `/notify/dead/topic/${topic}`,
    method: 'delete'
  })
}
