<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { api } from '../api/hr'
import { useAuthStore } from '../stores/auth'
import { monthStr, todayStr } from '../utils/format'
import type { Correction, MonthlyAttendance, Todo } from '../types'
import DemoBadge from '../components/DemoBadge.vue'

const router = useRouter(); const auth = useAuthStore()
const loading = ref(true)
const monthly = ref<MonthlyAttendance[]>([])
const corrections = ref<Correction[]>([])
const todos = ref<Todo[]>([])
const empCount = ref(0)

onMounted(async () => {
  try {
    const [m, c, t, e] = await Promise.all([
      api.monthly(auth.storeCode, monthStr()), api.corrections(), api.todos(), api.employees(auth.storeCode),
    ])
    monthly.value = m; corrections.value = c; todos.value = t; empCount.value = e.length
  } finally { loading.value = false }
})
const pending = () => corrections.value.filter(c => c.status === 'PENDING').length
const anomalies = () => monthly.value.filter(m => (m.lateCount || 0) + (m.absentCount || 0) > 0)
const otRisk = () => monthly.value.filter(m => (m.overtimeHours || 0) > 45)
</script>
<template>
  <div class="page" v-loading="loading">
    <div class="page-head"><h2>仪表盘</h2><DemoBadge /><span class="muted">{{ todayStr() }} · 门店 {{ auth.storeCode }}</span></div>
    <el-row :gutter="14">
      <el-col :span="6"><el-card><div class="num">{{ empCount }}</div><div class="muted">在册员工（従業員）</div></el-card></el-col>
      <el-col :span="6"><el-card><div class="num">{{ monthly.reduce((a, m) => a + (m.workDays || 0), 0) }}</div><div class="muted">本月累计出勤人天（出勤日数）</div></el-card></el-col>
      <el-col :span="6"><el-card class="warn" @click="router.push('/attendance')"><div class="num">{{ anomalies().length }}</div><div class="muted">考勤异常人数（遅刻・欠勤）→</div></el-card></el-col>
      <el-col :span="6"><el-card class="warn" @click="router.push('/attendance')"><div class="num">{{ pending() }}</div><div class="muted">待审批修正（承認待ち）→</div></el-card></el-col>
    </el-row>
    <el-alert v-if="otRisk().length" type="error" show-icon style="margin:14px 0"
      :title="`36協定风险：${otRisk().map(m => `${m.employeeName || m.employeeId} 残業${m.overtimeHours}h`).join('、')} 已超月45h上限`" />
    <div class="card">
      <h3>待办（ポータルTODO）</h3>
      <el-empty v-if="!todos.length" description="暂无待办" />
      <el-table v-else :data="todos">
        <el-table-column prop="title" label="事项" />
        <el-table-column prop="type" label="类型" width="140" />
        <el-table-column prop="status" label="状态" width="120" />
      </el-table>
    </div>
    <div class="card">
      <h3>本月考勤概览（勤怠サマリ）</h3>
      <el-table :data="monthly" stripe>
        <el-table-column prop="employeeName" label="员工" />
        <el-table-column prop="workDays" label="出勤天数" />
        <el-table-column prop="totalHours" label="总工时(h)" />
        <el-table-column label="残業(h)"><template #default="{ row }">
          <el-tag :type="row.overtimeHours > 45 ? 'danger' : row.overtimeHours > 30 ? 'warning' : 'info'">{{ row.overtimeHours ?? '-' }}</el-tag>
        </template></el-table-column>
        <el-table-column prop="lateCount" label="迟到" />
        <el-table-column prop="absentCount" label="缺勤" />
      </el-table>
    </div>
  </div>
</template>
<style scoped>
.num { font-size:32px; font-weight:700; color:#1f5fa8; }
.warn { cursor:pointer; } h3 { margin:0 0 12px; }
</style>
