<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { api } from '../api/hr'
import { useAuthStore } from '../stores/auth'
import { monthStr, yen } from '../utils/format'
import { downloadCsv, toCsv } from '../utils/shift'
import type { PayrollRow, Payslip } from '../types'
import DemoBadge from '../components/DemoBadge.vue'

const auth = useAuthStore()
const loading = ref(true)
const month = ref(monthStr())
const rows = ref<PayrollRow[]>([])
const drawer = ref(false)
const slip = ref<Payslip | null>(null)

async function load() {
  loading.value = true
  try { rows.value = await api.payroll(auth.storeCode, month.value) } finally { loading.value = false }
}
onMounted(load)
async function calculate() {
  loading.value = true
  try {
    await api.calculatePayroll(auth.storeCode, month.value)
    await load()
    ElMessage.success('工资集计完成（給与計算完了）')
  } catch (e) { ElMessage.error(e instanceof Error ? e.message : '集计失败') }
  finally { loading.value = false }
}
async function openSlip(row: PayrollRow) {
  slip.value = await api.payslip(row.employeeId, month.value)
  drawer.value = true
}
async function exportCsv() {
  // 优先后端导出；演示降级（空串）时用当前集计表本地生成 CSV
  const text = await api.exportPayroll(month.value).catch(() => '')
  if (text) { downloadCsv(`payroll-${month.value}.csv`, text); return }
  const csv = toCsv(
    ['工号', '员工', '基本給', '残業手当', '手当', '総支給', '控除', '差引支給（手取り）'],
    rows.value.map(r => [r.employeeCode || '', r.employeeName || '', r.basePay || 0, r.overtimePay || 0,
      r.allowances || 0, r.grossPay || 0, r.deductions || 0, r.netPay || 0]))
  downloadCsv(`payroll-${month.value}.csv`, csv)
  ElMessage.success('CSV已导出')
}
const total = (k: keyof PayrollRow) => rows.value.reduce((a, r) => a + (Number(r[k]) || 0), 0)
</script>
<template>
  <div class="page" v-loading="loading">
    <div class="page-head"><h2>工资集计（給与集計）</h2><DemoBadge /></div>
    <div class="card">
      <div class="toolbar">
        <el-date-picker v-model="month" type="month" value-format="YYYY-MM" @change="load" />
        <el-button type="primary" @click="calculate">执行集计（給与計算）</el-button>
        <el-button @click="exportCsv">CSV导出</el-button>
        <span class="muted">前提：当月考勤已锁定（勤怠締め済み）</span>
      </div>
      <el-table :data="rows" stripe show-summary
        :summary-method="() => ['合计', '', yen(total('basePay')), yen(total('overtimePay')), yen(total('allowances')), yen(total('grossPay')), yen(total('deductions')), yen(total('netPay')), '']">
        <el-table-column prop="employeeCode" label="工号" width="90" />
        <el-table-column prop="employeeName" label="员工" />
        <el-table-column label="基本給"><template #default="{ row }">{{ yen(row.basePay) }}</template></el-table-column>
        <el-table-column label="残業手当"><template #default="{ row }">{{ yen(row.overtimePay) }}</template></el-table-column>
        <el-table-column label="手当"><template #default="{ row }">{{ yen(row.allowances) }}</template></el-table-column>
        <el-table-column label="総支給"><template #default="{ row }">{{ yen(row.grossPay) }}</template></el-table-column>
        <el-table-column label="控除"><template #default="{ row }">{{ yen(row.deductions) }}</template></el-table-column>
        <el-table-column label="手取り"><template #default="{ row }"><b>{{ yen(row.netPay) }}</b></template></el-table-column>
        <el-table-column label="明细" width="90"><template #default="{ row }">
          <el-button size="small" @click="openSlip(row)">工资条</el-button>
        </template></el-table-column>
      </el-table>
    </div>
    <el-drawer v-model="drawer" :title="`工资明细（給与明細）${slip?.employeeName || ''} ${month}`" size="420px">
      <template v-if="slip">
        <el-table :data="slip.items || []">
          <el-table-column prop="label" label="项目" />
          <el-table-column prop="type" label="区分" width="70" />
          <el-table-column label="金额" width="130"><template #default="{ row }">{{ yen(row.amount) }}</template></el-table-column>
        </el-table>
        <el-descriptions :column="1" border style="margin-top:14px">
          <el-descriptions-item label="総支給">{{ yen(slip.grossPay) }}</el-descriptions-item>
          <el-descriptions-item label="控除合計">{{ yen(slip.deductions) }}</el-descriptions-item>
          <el-descriptions-item label="差引支給（手取り）"><b>{{ yen(slip.netPay) }}</b></el-descriptions-item>
        </el-descriptions>
      </template>
    </el-drawer>
  </div>
</template>
