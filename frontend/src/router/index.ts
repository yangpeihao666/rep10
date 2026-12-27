import { createRouter, createWebHashHistory } from 'vue-router'
import { useAuthStore } from '../stores/auth'

// hash 路由：静态部署/门户嵌入免服务端 rewrite。员工角色只进 H5（本人）。
const router = createRouter({
  history: createWebHashHistory(),
  routes: [
    { path: '/login', component: () => import('../views/LoginView.vue'), meta: { public: true } },
    {
      path: '/', component: () => import('../layouts/AdminLayout.vue'),
      children: [
        { path: '', redirect: '/dashboard' },
        { path: 'dashboard', component: () => import('../views/DashboardView.vue'), meta: { title: '仪表盘' } },
        { path: 'employees', component: () => import('../views/EmployeesView.vue'), meta: { title: '组织员工（組織・従業員）' } },
        { path: 'attendance', component: () => import('../views/AttendanceView.vue'), meta: { title: '考勤月报（勤怠月報）' } },
        { path: 'shifts', component: () => import('../views/ShiftsView.vue'), meta: { title: '排班（シフト）' } },
        { path: 'payroll', component: () => import('../views/PayrollView.vue'), meta: { title: '工资（給与）' } },
        { path: 'integration', component: () => import('../views/IntegrationView.vue'), meta: { title: '系统联动（連携）' } },
      ],
    },
    { path: '/h5', component: () => import('../views/H5View.vue'), meta: { title: '员工打卡（打刻）' } },
    { path: '/:pathMatch(.*)*', redirect: '/dashboard' },
  ],
})
router.beforeEach(to => {
  const auth = useAuthStore()
  if (!to.meta.public && !auth.isLoggedIn) return '/login'
  if (to.path === '/login' && auth.isLoggedIn) return auth.isEmployee ? '/h5' : '/dashboard'
  // 角色过滤：员工只见 H5+本人，管理端路由一律回 H5
  if (auth.isEmployee && to.path !== '/h5' && to.path !== '/login') return '/h5'
  return true
})
export default router
