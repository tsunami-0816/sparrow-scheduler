import request from '@/utils/request'

// ==================== 执行器应用 ====================

// 执行器应用列表（分页）
export function getExecutorAppList(params) {
  return request({
    url: '/executors/apps/page',
    method: 'get',
    params
  })
}

// 执行器应用列表（不分页，下拉用）
export function getExecutorAppAll() {
  return request({
    url: '/executors/apps/list',
    method: 'get'
  })
}

// 执行器应用详情
export function getExecutorAppDetail(appId) {
  return request({
    url: `/executors/apps/${appId}`,
    method: 'get'
  })
}

// 创建执行器应用
export function createExecutorApp(data) {
  return request({
    url: '/executors/apps',
    method: 'post',
    data
  })
}

// 更新执行器应用
export function updateExecutorApp(appId, data) {
  return request({
    url: `/executors/apps/${appId}`,
    method: 'put',
    data
  })
}

// 删除执行器应用
export function deleteExecutorApp(appId) {
  return request({
    url: `/executors/apps/${appId}`,
    method: 'delete'
  })
}

// ==================== 执行器节点 ====================

// 根据应用ID获取节点列表
export function getExecutorNodeList(appId, params) {
  return request({
    url: `/executors/apps/${appId}/nodes`,
    method: 'get',
    params
  })
}

// 执行器节点详情
export function getExecutorNodeDetail(nodeId) {
  return request({
    url: `/executors/nodes/${nodeId}`,
    method: 'get'
  })
}

// 手动添加节点
export function addExecutorNode(appId, data) {
  return request({
    url: `/executors/apps/${appId}/nodes`,
    method: 'post',
    data
  })
}

// 移除执行器节点
export function removeExecutorNode(nodeId) {
  return request({
    url: `/executors/nodes/${nodeId}`,
    method: 'delete'
  })
}

// 更新节点权重
export function updateExecutorNode(nodeId, data) {
  return request({
    url: `/executors/nodes/${nodeId}`,
    method: 'put',
    data
  })
}
