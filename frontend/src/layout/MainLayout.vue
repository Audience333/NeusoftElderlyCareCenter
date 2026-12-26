<template>
  <div class="layout">
    <aside class="sidebar">
      <div class="logo">
        <el-icon :size="24"><OfficeBuilding /></el-icon>
        <div class="logo-text">
          <div class="logo-title">东软颐养中心</div>
          <div class="logo-sub">后台管理系统</div>
        </div>
      </div>
      <el-scrollbar class="menu-scroll">
        <el-menu
          :default-active="route.path"
          :default-openeds="openMenus"
          router
          background-color="#1f2d3d"
          text-color="#cfd8e3"
          active-text-color="#ffd04b"
          class="side-menu"
        >
          <template v-for="menu in visibleMenus" :key="menu.id">
            <el-sub-menu v-if="menu.children && menu.children.length" :index="String(menu.id)">
              <template #title>
                <el-icon v-if="menu.icon"><component :is="menu.icon" /></el-icon>
                <span>{{ menu.title }}</span>
              </template>
              <el-menu-item v-for="child in menu.children" :key="child.id" :index="child.path">
                <el-icon v-if="child.icon"><component :is="child.icon" /></el-icon>
                <span>{{ child.title }}</span>
              </el-menu-item>
            </el-sub-menu>
            <el-menu-item v-else-if="menu.path" :index="menu.path">
              <el-icon v-if="menu.icon"><component :is="menu.icon" /></el-icon>
              <span>{{ menu.title }}</span>
            </el-menu-item>
          </template>
        </el-menu>
      </el-scrollbar>
      <div class="sidebar-footer">东软颐养中心 · v1.0.0</div>
    </aside>

    <section class="main-area">
      <header class="topbar">
        <div class="topbar-left">
          <el-icon class="fold-icon"><Menu /></el-icon>
          <span class="page-title">{{ route.meta.title || '东软颐养中心' }}</span>
        </div>
        <div class="topbar-right">
          <el-tag type="success" effect="plain" round>{{ store.state.roleName }}</el-tag>
          <el-dropdown trigger="click" @command="handleCommand">
            <span class="user-trigger">
              <el-avatar :size="30" class="user-avatar"><el-icon><UserFilled /></el-icon></el-avatar>
              <span class="user-name">{{ user.nickname || user.username }}</span>
              <el-icon><ArrowDown /></el-icon>
            </span>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item disabled>账号：{{ user.username }}</el-dropdown-item>
                <el-dropdown-item divided command="logout" :icon="SwitchButton">退出登录</el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </div>
      </header>
      <main class="content">
        <router-view />
      </main>
    </section>
  </div>
</template>

<script setup>
import { computed, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useStore } from 'vuex'
import { ElMessage, ElMessageBox } from 'element-plus'
import { OfficeBuilding, UserFilled, ArrowDown, SwitchButton, Menu } from '@element-plus/icons-vue'

const route = useRoute()
const router = useRouter()
const store = useStore()
const user = computed(() => store.state.user || {})

// 数据库菜单中额外存在的膳食模块不在需求规格说明书范围内，这里仅展示已实现的页面菜单
const supportedPaths = new Set([
  '/bed/bedMap', '/bed/bedManage',
  '/customer/checkIn', '/customer/checkOut', '/customer/outRecords',
  '/nurse/nurseLevel', '/nurse/nurseItem', '/nurse/nurseSetting', '/nurse/nurseRecords', '/nurse/nurseRecordsToUser',
  '/health/serviceCustomerSetting', '/health/serviceCare',
  '/health/dailyNurse', '/user/listUser',
  '/nurse/workbench', '/director/dashboard', '/reception/workbench',
  '/diet/manage', '/finance/bills', '/assessor/workbench', '/pharmacist/workbench', '/audit/workbench', '/volunteer/activities',
  '/ops/center'
])

const visibleMenus = computed(() => {
  return (store.state.menus || [])
    .map((menu) => {
      const children = (menu.children || []).filter((child) => supportedPaths.has(child.path))
      return { ...menu, children }
    })
    .filter((menu) => (menu.children && menu.children.length > 0) || (menu.path && supportedPaths.has(menu.path)))
})

const openMenus = computed(() => visibleMenus.value.map((menu) => String(menu.id)))

const handleCommand = (command) => {
  if (command !== 'logout') return
  ElMessageBox.confirm('确定要退出登录吗？', '提示', {
    confirmButtonText: '确定',
    cancelButtonText: '取消',
    type: 'warning'
  }).then(() => {
    store.dispatch('logout')
    ElMessage.success('已退出登录')
    router.replace('/login')
  }).catch(() => {})
}

onMounted(() => {
  store.dispatch('fetchMe').catch(() => {})
})
</script>

<style scoped>
.layout {
  display: flex;
  height: 100vh;
  width: 100%;
  overflow: hidden;
}
.sidebar {
  width: 228px;
  flex-shrink: 0;
  background: #1f2d3d;
  display: flex;
  flex-direction: column;
  box-shadow: 2px 0 8px rgba(0, 0, 0, 0.15);
  z-index: 10;
}
.logo {
  height: 66px;
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 0 18px;
  color: #fff;
  background: #182431;
  border-bottom: 1px solid rgba(255, 255, 255, 0.06);
}
.logo-text {
  line-height: 1.25;
}
.logo-title {
  font-size: 17px;
  font-weight: 600;
  letter-spacing: 1px;
}
.logo-sub {
  font-size: 11px;
  color: #8fa4b8;
  letter-spacing: 2px;
  margin-top: 3px;
}
.menu-scroll {
  flex: 1;
}
.side-menu {
  border-right: none;
}
.side-menu :deep(.el-menu-item.is-active) {
  background-color: #2b3d52 !important;
  border-right: 3px solid #ffd04b;
}
.sidebar-footer {
  height: 34px;
  line-height: 34px;
  text-align: center;
  font-size: 11px;
  color: #6c7f93;
  border-top: 1px solid rgba(255, 255, 255, 0.06);
}
.main-area {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
}
.topbar {
  height: 60px;
  flex-shrink: 0;
  background: #fff;
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0 24px;
  box-shadow: 0 1px 4px rgba(0, 21, 41, 0.08);
  z-index: 5;
}
.topbar-left {
  display: flex;
  align-items: center;
  gap: 10px;
}
.fold-icon {
  color: #606266;
  font-size: 18px;
}
.page-title {
  font-size: 17px;
  font-weight: 600;
  color: #1d2b3a;
}
.topbar-right {
  display: flex;
  align-items: center;
  gap: 16px;
}
.user-trigger {
  display: flex;
  align-items: center;
  gap: 8px;
  cursor: pointer;
  color: #303133;
  outline: none;
}
.user-avatar {
  background: #1b6b7a;
  color: #fff;
}
.user-name {
  font-size: 14px;
}
.content {
  flex: 1;
  overflow: auto;
  padding: 18px;
  background: #f0f2f5;
}
</style>
