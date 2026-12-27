<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { api } from '../api/hr'
import { useAuthStore } from '../stores/auth'
import { hours, monthStr } from '../utils/format'
import type { Correction, MonthlyAttendance } from '../types'
import DemoBadge from '../components/DemoBadge.vue'

const auth = useAuthStore()
const loading = ref(true)
const month = ref(monthStr())
const rows = ref<MonthlyAttendance[]>([])
const corrections = ref<Correction[]>([])
const lockedLocal = ref(false)

const locked = computed(() => lockedLocal.value || rows.value.some(r => r.locked || r.status === 'CLOSED' || r.status === 'LOCKED'))
async function load() {
  loading.value = true
  try {
    rows.value = await api.monthly(auth.storeCode, month.value)
    corrections.value = await api.corrections()
  } finally { loading.value = false }
}
onMounted(load)
async function decide(c: Correction, ok: boolean) {
  try {
    if (ok) await api.approveCorrection(c.id); else await api.rejectCorrection(c.id)
    c.status = ok ? 'APPROVED' : 'REJECTED'
    ElMessage.success(ok ? '已批准（承認）' : '已驳回（却下）')
  } catch (e) { ElMessage.error(e instanceof Error ? e.message : '操作失败') }
}
async function closeMonth() {
  await ElMessageBox.confirm(`锁定 ${month.value} 考勤（勤怠締め）后不可再修正，确认？`, '月结锁定', { type: 'warning' })
  try {
    await api.closeMonth(month.value)
    lockedLocal.value = true
    ElMessage.success('已锁定，可进入工资集计（給与計算）')
  } catch (e) { ElMessage.error(e instanceof Error ? e.message : '锁定失败') }
}
</script>
<template>
  <div class="page" v-loading="loading">
    <div class="page-head"><h2>考勤月报（勤怠月報）</h2><DemoBadge />
      <el-tag :type="locked ? 'danger' : 'success'">{{ locked ? '已锁定（締め済み）' : '未锁定（未締め）' }}</el-tag>
    </div>
    <div class="card">
      <div class="toolbar">
        <el-date-picker v-model="month" type="month" value-format="YYYY-MM" @change="lockedLocal = false; load()" />
        <el-button @click="load">刷新</el-button>
        <el-button type="warning" :disabled="locked" @click="closeMonth">月结锁定（勤怠締め）</el-button>
        <span class="muted">残業 &gt;45h/月 触发36協定红线</span>
      </div>
      <el-table :data="rows" stripe>
        <el-table-column prop="employeeCode" label="工号" width="90" />
        <el-table-column prop="employeeName" label="员工" />
        <el-table-column prop="workDays" label="出勤天数" />
        <el-table-column label="总工时"><template #default="{ row }">{{ hours(row.totalHours) }}</template></el-table-column>
        <el-table-column label="残業"><template #default="{ row }">
          <el-tag :type="row.overtimeHours > 45 ? 'danger' : row.overtimeHours > 30 ? 'warning' : 'info'">{{ hours(row.overtimeHours) }}</el-tag>
        </template></el-table-column>
        <el-table-column prop="lateCount" label="迟到（遅刻）" />
        <el-table-column prop="absentCount" label="缺勤（欠勤）" />
        <el-table-column label="状态"><template #default="{ row }">{{ locked ? '已锁定' : (row.status || 'OPEN') }}</template></el-table-column>
      </el-table>
    </div>
    <div class="card">
      <h3>考勤修正审批（勤怠修正・承認）</h3>
      <el-empty v-if="!corrections.length" description="暂无修正申请" />
      <el-table v-else :data="corrections" stripe>
        <el-table-column prop="employeeName" label="员工" />
        <el-table-column prop="date" label="日期" width="120" />
        <el-table-column prop="type" label="类型" />
        <el-table-column prop="reason" label="理由" />
        <el-table-column label="状态" width="110"><template #default="{ row }">
          <el-tag :type="row.status === 'PENDING' ? 'warning' : row.status === 'APPROVED' ? 'success' : 'danger'">
            {{ row.status === 'PENDING' ? '待审批' : row.status === 'APPROVED' ? '已批准' : '已驳回' }}</el-tag>
        </template></el-table-column>
        <el-table-column label="操作" width="170"><template #default="{ row }">
          <template v-if="row.status === 'PENDING'">
            <el-button size="small" type="success" :disabled="locked" @click="decide(row, true)">批准</el-button>
            <el-button size="small" type="danger" :disabled="locked" @click="decide(row, false)">驳回</el-button>
          </template>
        </template></el-table-column>
      </el-table>
    </div>
  </div>
</template>
<style scoped>h3 { margin:0 0 12px; }</style>
