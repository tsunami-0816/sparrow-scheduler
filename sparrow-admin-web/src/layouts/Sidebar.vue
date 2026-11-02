<template>
  <el-menu
    :default-active="activeMenu"
    :collapse="menuStore.isCollapse"
    :collapse-transition="false"
    :unique-opened="true"
    background-color="#304156"
    text-color="#bfcbd9"
    active-text-color="#409EFF"
    router
  >
    <el-menu-item
      v-for="item in menuItems"
      :key="item.path"
      :index="item.path"
    >
      <el-icon>
        <component :is="item.icon" />
      </el-icon>
      <span>{{ item.title }}</span>
    </el-menu-item>
  </el-menu>
</template>

<script setup>
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useMenuStore } from '@/stores/menu'

const route = useRoute()
const router = useRouter()
const menuStore = useMenuStore()

// 当前激活菜单
const activeMenu = computed(() => {
  return route.path
})

// 生成菜单项
// 布局根路由（path='/'）的 children 作为顶级菜单项，路径为 `/${child.path}`
// 其他非 hidden 顶级路由作为独立菜单项
const menuItems = computed(() => {
  const items = []
  router.options.routes.forEach(r => {
    if (r.meta?.hidden) return
    if (r.path === '/' && r.children?.length) {
      r.children.forEach(child => {
        if (child.meta?.hidden) return
        items.push({
          path: `/${child.path}`,
          title: child.meta?.title || child.name,
          icon: child.meta?.icon
        })
      })
    } else if (!r.children?.length) {
      items.push({
        path: r.path,
        title: r.meta?.title || r.name,
        icon: r.meta?.icon
      })
    }
  })
  return items
})
</script>

<style lang="scss" scoped>
.el-menu {
  border-right: none;
}

.el-menu:not(.el-menu--collapse) {
  width: 220px;
}

.el-menu-item.is-active {
  background-color: #263445 !important;
}

.el-menu-item:hover {
  background-color: #263445 !important;
}

.el-sub-menu__title:hover {
  background-color: #263445 !important;
}
</style>