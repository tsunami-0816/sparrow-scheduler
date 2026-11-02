import { defineStore } from 'pinia'
import { login, getUserInfo, logout } from '@/api/user'
import router from '@/router'

export const useUserStore = defineStore('user', {
  state: () => ({
    token: localStorage.getItem('token') || '',
    userInfo: JSON.parse(localStorage.getItem('userInfo') || '{}'),
    roles: []
  }),

  getters: {
    isLogin: (state) => !!state.token,
    username: (state) => state.userInfo?.username || '',
    role: (state) => state.userInfo?.role || '',
    userId: (state) => state.userInfo?.userId || null
  },

  actions: {
    // 登录
    async loginAction(loginForm) {
      const data = await login(loginForm)
      this.token = data.token
      this.userInfo = data.userInfo
      this.roles = data.userInfo?.role ? [data.userInfo.role] : []
      localStorage.setItem('token', data.token)
      localStorage.setItem('userInfo', JSON.stringify(data.userInfo))
      return data
    },

    // 获取用户信息
    async getUserInfoAction() {
      const data = await getUserInfo()
      this.userInfo = data
      this.roles = data.role ? [data.role] : []
      localStorage.setItem('userInfo', JSON.stringify(data))
      return data
    },

    // 登出
    async logoutAction() {
      try {
        await logout()
      } catch (error) {
        console.error('登出失败:', error)
      } finally {
        this.clearAuth()
        router.push('/login')
      }
    },

    // 清除用户状态（不调用接口）
    clearAuth() {
      this.token = ''
      this.userInfo = {}
      this.roles = []
      localStorage.removeItem('token')
      localStorage.removeItem('userInfo')
    }
  }
})
