import request from '@/utils/request'

// ==================== 认证相关 ====================

// 用户登录
export function login(data) {
  return request({
    url: '/auth/login',
    method: 'post',
    data
  })
}

// 获取当前登录用户信息
export function getUserInfo() {
  return request({
    url: '/auth/info',
    method: 'get'
  })
}

// 退出登录
export function logout() {
  return request({
    url: '/auth/logout',
    method: 'post'
  })
}

// 修改当前用户密码
export function changePassword(data) {
  return request({
    url: '/auth/change-password',
    method: 'post',
    data
  })
}

// ==================== 用户管理 ====================

// 分页查询用户列表
export function getUserPage(params) {
  return request({
    url: '/sys-user/page',
    method: 'get',
    params
  })
}

// 获取用户详情
export function getUserById(userId) {
  return request({
    url: `/sys-user/${userId}`,
    method: 'get'
  })
}

// 新增用户
export function addUser(data) {
  return request({
    url: '/sys-user',
    method: 'post',
    data
  })
}

// 编辑用户
export function updateUser(data) {
  return request({
    url: '/sys-user',
    method: 'put',
    data
  })
}

// 删除用户
export function deleteUser(userId) {
  return request({
    url: `/sys-user/${userId}`,
    method: 'delete'
  })
}

// 批量删除用户
export function deleteBatchUser(userIds) {
  return request({
    url: '/sys-user/batch',
    method: 'delete',
    data: userIds
  })
}

// 重置用户密码
export function resetPassword(data) {
  return request({
    url: '/sys-user/reset-password',
    method: 'post',
    data
  })
}

// 查询所有用户（下拉选择用）
export function listAllUsers() {
  return request({
    url: '/sys-user/all',
    method: 'get'
  })
}
