import { createRouter, createWebHashHistory } from 'vue-router'
import store from '../store'
import MainLayout from '../layout/MainLayout.vue'

export const defaultPath = (roleId) => {
  switch (roleId) {
    case 2:
      return '/health/dailyNurse'
    case 3:
    case 13:
      return '/family/home'
    case 4:
      return '/nurse/workbench'
    case 5:
      return '/director/dashboard'
    case 6:
      return '/reception/workbench'
    case 7:
      return '/diet/manage'
    case 8:
      return '/finance/bills'
    case 9:
      return '/assessor/workbench'
    case 10:
      return '/pharmacist/workbench'
    case 11:
      return '/audit/workbench'
    case 12:
      return '/volunteer/activities'
    case 14:
      return '/ops/center'
    default:
      return '/bed/bedMap'
  }
}

const routes = [
  {
    path: '/login',
    name: 'Login',
    component: () => import('../views/Login.vue'),
    meta: { title: '登录' }
  },
  {
    path: '/family/home',
    name: 'FamilyPortal',
    component: () => import('../views/family/FamilyPortal.vue'),
    meta: { title: '家属端', roles: [3, 13] }
  },
  {
    path: '/',
    component: MainLayout,
    redirect: () => defaultPath(store.state.user && store.state.user.roleId),
    children: [
      { path: '/bed/bedMap', component: () => import('../views/BedMap.vue'), meta: { title: '床位示意图', roles: [1] } },
      { path: '/bed/bedManage', component: () => import('../views/BedManage.vue'), meta: { title: '床位管理', roles: [1] } },
      { path: '/customer/checkIn', component: () => import('../views/CheckIn.vue'), meta: { title: '入住登记', roles: [1] } },
      { path: '/customer/checkOut', component: () => import('../views/CheckOut.vue'), meta: { title: '退住登记', roles: [1, 2] } },
      { path: '/customer/outRecords', component: () => import('../views/OutRecords.vue'), meta: { title: '外出登记', roles: [1, 2] } },
      { path: '/nurse/nurseLevel', component: () => import('../views/NurseLevel.vue'), meta: { title: '护理级别', roles: [1] } },
      { path: '/nurse/nurseItem', component: () => import('../views/NurseItem.vue'), meta: { title: '护理项目', roles: [1] } },
      { path: '/nurse/nurseSetting', component: () => import('../views/NurseSetting.vue'), meta: { title: '客户护理设置', roles: [1] } },
      { path: '/nurse/nurseRecords', component: () => import('../views/NurseRecords.vue'), meta: { title: '护理记录', roles: [1] } },
      { path: '/health/serviceCustomerSetting', component: () => import('../views/ServiceSetting.vue'), meta: { title: '设置服务对象', roles: [1] } },
      { path: '/health/serviceCare', component: () => import('../views/ServiceCare.vue'), meta: { title: '服务关注', roles: [1] } },
      { path: '/user/listUser', component: () => import('../views/UserList.vue'), meta: { title: '基础数据维护', roles: [1] } },
      { path: '/health/dailyNurse', component: () => import('../views/DailyNurse.vue'), meta: { title: '日常护理', roles: [2] } },
      { path: '/nurse/nurseRecordsToUser', component: () => import('../views/WorkerRecords.vue'), meta: { title: '护理记录', roles: [2] } },
      { path: '/nurse/workbench', component: () => import('../views/NurseWorkbench.vue'), meta: { title: '护理工作台', roles: [4] } },
      { path: '/director/dashboard', component: () => import('../views/DirectorDashboard.vue'), meta: { title: '运营管理', roles: [5] } },
      { path: '/reception/workbench', component: () => import('../views/ReceptionWorkbench.vue'), meta: { title: '前台工作台', roles: [6] } },
      { path: '/diet/manage', component: () => import('../views/DietManage.vue'), meta: { title: '膳食管理', roles: [7] } },
      { path: '/finance/bills', component: () => import('../views/FinanceBills.vue'), meta: { title: '财务管理', roles: [8] } },
      { path: '/assessor/workbench', component: () => import('../views/AssessorWorkbench.vue'), meta: { title: '入住评估', roles: [9] } },
      { path: '/pharmacist/workbench', component: () => import('../views/PharmacistWorkbench.vue'), meta: { title: '药房管理', roles: [10] } },
      { path: '/audit/workbench', component: () => import('../views/AuditWorkbench.vue'), meta: { title: '审计监督', roles: [11] } },
      { path: '/volunteer/activities', component: () => import('../views/VolunteerActivities.vue'), meta: { title: '志愿服务', roles: [12] } },
      { path: '/ops/center', component: () => import('../views/OpsCenter.vue'), meta: { title: '运营中心', roles: [1, 4, 5, 6, 8, 11, 14] } },
      { path: '/medication/center', component: () => import('../views/MedicationCenter.vue'), meta: { title: '药事与给药', roles: [4, 10] } }
    ]
  },
  { path: '/:pathMatch(.*)*', redirect: '/' }
]

const router = createRouter({
  history: createWebHashHistory(),
  routes
})

router.beforeEach((to, from, next) => {
  const token = store.state.token
  const roleId = store.state.user && store.state.user.roleId
  if (to.path === '/login') {
    if (token) {
      next(defaultPath(roleId))
    } else {
      next()
    }
    return
  }
  if (!token) {
    next({ path: '/login', query: { redirect: to.fullPath } })
    return
  }
  const roles = to.meta && to.meta.roles
  if (roles && roleId && !roles.includes(roleId)) {
    next(defaultPath(roleId))
    return
  }
  next()
})

export default router
