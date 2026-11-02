import { defineStore } from 'pinia'

export const useMenuStore = defineStore('menu', {
  state: () => ({
    isCollapse: false,
    activeMenu: '',
    breadcrumbs: []
  }),

  actions: {
    // 切换侧边栏折叠状态
    toggleCollapse() {
      this.isCollapse = !this.isCollapse
    },

    // 设置当前激活菜单
    setActiveMenu(path) {
      this.activeMenu = path
    },

    // 设置面包屑
    setBreadcrumbs(breadcrumbs) {
      this.breadcrumbs = breadcrumbs
    },

    // 根据路由生成面包屑
    generateBreadcrumbs(route) {
      const breadcrumbs = []
      if (route.meta && route.meta.title) {
        breadcrumbs.push({
          title: route.meta.title,
          path: route.path
        })
      }
      if (route.matched) {
        route.matched.forEach(item => {
          if (item.meta && item.meta.title && item.path !== route.path) {
            breadcrumbs.push({
              title: item.meta.title,
              path: item.path
            })
          }
        })
      }
      this.breadcrumbs = breadcrumbs
    }
  }
})