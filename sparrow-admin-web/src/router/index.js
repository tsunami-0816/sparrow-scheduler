import { createRouter, createWebHistory } from 'vue-router'
import NProgress from 'nprogress'
import { useUserStore } from '@/stores/user'

// 路由配置
const routes = [
  {
    path: '/login',
    name: 'Login',
    component: () => import('@/views/login/index.vue'),
    meta: { title: '登录', hidden: true }
  },
  {
    path: '/',
    component: () => import('@/layouts/MainLayout.vue'),
    redirect: '/dashboard',
    children: [
      {
        path: 'dashboard',
        name: 'Dashboard',
        component: () => import('@/views/dashboard/index.vue'),
        meta: { title: '仪表盘', icon: 'Odometer' }
      },
      {
        path: 'task',
        name: 'Task',
        component: () => import('@/views/task/index.vue'),
        meta: { title: '任务管理', icon: 'List' }
      },
      {
        path: 'task/log',
        name: 'TaskLog',
        component: () => import('@/views/task/log.vue'),
        meta: { title: '执行日志', icon: 'Document' }
      },
      {
        path: 'message/delay',
        name: 'DelayMessage',
        component: () => import('@/views/message/delay.vue'),
        meta: { title: '延时消息', icon: 'Clock' }
      },
      {
        path: 'message/dead',
        name: 'DeadMessage',
        component: () => import('@/views/message/dead.vue'),
        meta: { title: '死信消息', icon: 'Warning' }
      },
      {
        path: 'executor',
        name: 'Executor',
        component: () => import('@/views/executor/index.vue'),
        meta: { title: '执行器管理', icon: 'Monitor' }
      },
      {
        path: 'alarm',
        name: 'Alarm',
        component: () => import('@/views/alarm/index.vue'),
        meta: { title: '告警配置', icon: 'Bell' }
      },
      {
        path: 'alarm/record',
        name: 'AlarmRecord',
        component: () => import('@/views/alarm/record.vue'),
        meta: { title: '告警记录', icon: 'Tickets' }
      },
      {
        path: 'user',
        name: 'User',
        component: () => import('@/views/user/index.vue'),
        meta: { title: '用户管理', icon: 'UserFilled' }
      },
      {
        path: 'system',
        name: 'System',
        component: () => import('@/views/system/index.vue'),
        meta: { title: '系统设置', icon: 'Setting' }
      }
    ]
  },
  {
    path: '/:pathMatch(.*)*',
    name: 'NotFound',
    component: () => import('@/views/error/404.vue'),
    meta: { hidden: true }
  }
]

const router = createRouter({
  history: createWebHistory(),
  routes
})

// 白名单路由
const whiteList = ['/login', '/404']

// 路由守卫
router.beforeEach(async (to, from, next) => {
  NProgress.start()

  const userStore = useUserStore()
  const token = userStore.token

  if (token) {
    if (to.path === '/login') {
      // 已登录，跳转到首页
      next({ path: '/' })
      NProgress.done()
    } else {
      // 如果有 token 但没有用户信息，自动获取
      if (!userStore.userInfo || !userStore.userInfo.userId) {
        try {
          await userStore.getUserInfoAction()
        } catch (error) {
          // 获取用户信息失败（Token 过期等），清除登录状态
          userStore.clearAuth()
          next(`/login?redirect=${to.path}`)
          NProgress.done()
          return
        }
      }
      next()
    }
  } else {
    // 未登录
    if (whiteList.includes(to.path)) {
      next()
    } else {
      next(`/login?redirect=${to.path}`)
      NProgress.done()
    }
  }
})

router.afterEach(() => {
  NProgress.done()
})

export default router