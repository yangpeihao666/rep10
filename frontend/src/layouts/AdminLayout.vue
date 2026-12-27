<script setup lang="ts">
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Calendar, Connection, DataBoard, Money, Timer, User } from '@element-plus/icons-vue'
import { useAuthStore } from '../stores/auth'
import DemoBadge from '../components/DemoBadge.vue'

const route = useRoute(); const router = useRouter(); const auth = useAuthStore()
// 角色菜单过滤：员工不进管理端（路由守卫兜底），此处按角色组装菜单
const menus = computed(() => auth.isEmployee
  ? [{ path: '/h5', label: '我的打卡（打刻）', icon: Timer }]
  : [
      { path: '/dashboard', label: '仪表盘', icon: DataBoard },
      { path: '/employees', label: '组织员工（従業員）', icon: User },
      { path: '/attendance', label: '考勤月报（勤怠）', icon: Timer },
      { path: '/shifts', label: '排班（シフト）', icon: Calendar },
      { path: '/payroll', label: '工资（給与）', icon: Money },
      { path: '/integration', label: '系统联动（連携）', icon: Connection },
    ])
function logout() { auth.logout(); router.push('/login') }
</script>
<template>
  <el-container style="min-height:100vh">
    <el-aside width="210px" class="aside">
      <div class="logo">勤 人事考勤排班</div>
      <div class="logo-sub">勤怠・シフト・給与</div>
      <el-menu :default-active="route.path" router class="menu">
        <el-menu-item v-for="m in menus" :key="m.path" :index="m.path">
          <el-icon><component :is="m.icon" /></el-icon><span>{{ m.label }}</span>
        </el-menu-item>
      </el-menu>
      <div class="aside-foot">
        <el-button text @click="router.push('/h5')">员工H5预览</el-button>
      </div>
    </el-aside>
    <el-container>
      <el-header class="header">
        <span class="title">{{ route.meta.title || '' }}</span>
        <span class="spacer" />
        <DemoBadge />
        <span class="muted">{{ auth.user?.name }}（{{ auth.user?.role }} · {{ auth.storeCode }}）</span>
        <el-button size="small" @click="logout">退出登录</el-button>
      </el-header>
      <el-main class="main"><router-view /></el-main>
    </el-container>
  </el-container>
</template>
<style scoped>
.aside { background:#16324f; color:#fff; display:flex; flex-direction:column; }
.logo { font-size:18px; font-weight:700; padding:18px 16px 2px; }
.logo-sub { padding:0 16px 14px; font-size:12px; color:#9db8d2; }
.menu { background:transparent; border-right:none; flex:1; }
.menu :deep(.el-menu-item) { color:#cfe0f0; }
.menu :deep(.el-menu-item.is-active) { background:#1f5fa8; color:#fff; }
.menu :deep(.el-menu-item:hover) { background:#1d4066; }
.aside-foot { padding:12px; } .aside-foot .el-button { color:#9db8d2; }
.header { background:#fff; display:flex; align-items:center; gap:12px; box-shadow:0 1px 4px rgba(0,0,0,.06); }
.title { font-weight:600; } .spacer { flex:1; } .main { padding:0; }
@media (max-width: 768px) { .aside { width:64px !important; } .logo,.logo-sub,.menu :deep(span) { display:none; } }
</style>
