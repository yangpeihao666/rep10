<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { api } from '../api/hr'
import { useAuthStore } from '../stores/auth'
import { addDays, mondayOf, todayStr, weekDates } from '../utils/format'
import { coverageColor, coverageRate, shiftColor, shiftLabel, shiftsOf, splitViolations } from '../utils/shift'
import type { Coverage, DayoffRequest, Employee, Shift, Violation } from '../types'
import DemoBadge from '../components/DemoBadge.vue'

const auth = useAuthStore()
const loading = ref(true)
const weekStart = ref(mondayOf())
const employees = ref<Employee[]>([])
const shifts = ref<Shift[]>([])
const violations = ref<Violation[]>([])
const coverage = ref<Coverage[]>([])
const dayoffs = ref<DayoffRequest[]>([])
const published = ref(false)
const dialog = ref(false)
const form = reactive<Shift>({ employeeId: 0, date: todayStr(), startTime: '09:00', endTime: '17:00' })

const days = computed(() => weekDates(weekStart.value))
const empName = (id?: number) => employees.value.find(e => e.id === id)?.name || `#${id}`
const split = computed(() => splitViolations(violations.value))
const covHours = computed(() => [...new Set(coverage.value.map(c => c.hour))].sort((a, b) => a - b))
const covCell = (date: string, hour: number) => coverage.value.find(c => c.date === date && c.hour === hour)

async function load() {
  loading.value = true
  try {
    employees.value = await api.employees(auth.storeCode)
    shifts.value = await api.shifts(auth.storeCode, weekStart.value)
    dayoffs.value = await api.dayoffRequests()
  } finally { loading.value = false }
}
onMounted(load)
function moveWeek(n: number) { weekStart.value = addDays(weekStart.value, n * 7); published.value = false; load() }

function openCreate(employeeId: number, date: string) {
  Object.assign(form, { id: undefined, employeeId, date, startTime: '09:00', endTime: '17:00', storeCode: auth.storeCode })
  dialog.value = true
}
function openEdit(s: Shift) { Object.assign(form, { ...s }); dialog.value = true }
async function save() {
  if (form.endTime <= form.startTime) { ElMessage.warning('结束时间须晚于开始时间（跨夜班次请拆分）'); return }
  try {
    if (form.id) {
      const r = await api.updateShift({ ...form })
      const i = shifts.value.findIndex(s => s.id === form.id)
      if (i >= 0) shifts.value[i] = { ...form, ...r }
    } else {
      const r = await api.createShift({ ...form })
      shifts.value.push({ ...form, id: r.id ?? Date.now() })
    }
    ElMessage.success('班次已保存'); dialog.value = false
  } catch (e) { ElMessage.error(e instanceof Error ? e.message : '保存失败') }
}
async function remove() {
  if (!form.id) return
  await ElMessageBox.confirm('删除该班次？', '确认', { type: 'warning' })
  await api.deleteShift(form.id)
  shifts.value = shifts.value.filter(s => s.id !== form.id)
  dialog.value = false; ElMessage.success('已删除')
}
async function validate() {
  loading.value = true
  try {
    const r = await api.validateShifts(auth.storeCode, weekStart.value)
    violations.value = r.violations || []; coverage.value = r.coverage || []
    const { errors, warns } = splitViolations(violations.value)
    ElMessage[errors.length ? 'error' : warns.length ? 'warning' : 'success'](
      `校验完成：红 ${errors.length} / 黄 ${warns.length}`)
  } finally { loading.value = false }
}
async function publish() {
  if (split.value.errors.length) {
    await ElMessageBox.confirm(`存在 ${split.value.errors.length} 条红色违规（如36協定），仍要发布？`, '发布确认', { type: 'error' })
  }
  await api.publishShifts(auth.storeCode, weekStart.value)
  published.value = true
  ElMessage.success('シフト已发布，员工H5可见')
}
</script>
<template>
  <div class="page" v-loading="loading">
    <div class="page-head"><h2>排班（シフト作成）</h2><DemoBadge />
      <el-tag v-if="published" type="success">已发布（公開済み）</el-tag>
    </div>
    <div class="card">
      <div class="toolbar">
        <el-button @click="moveWeek(-1)">← 上周</el-button>
        <el-date-picker v-model="weekStart" type="date" value-format="YYYY-MM-DD" @change="weekStart = mondayOf(new Date(weekStart)); load()" />
        <el-button @click="moveWeek(1)">下周 →</el-button>
        <span class="muted">{{ days[0].date }} ～ {{ days[6].date }}（点击空格新增、点击色块编辑）</span>
        <span style="flex:1" />
        <el-button type="warning" @click="validate">约束校验（チェック）</el-button>
        <el-button type="primary" @click="publish">发布（公開）</el-button>
      </div>
      <div class="grid-wrap">
        <table class="grid">
          <thead><tr><th class="emp">员工</th>
            <th v-for="d in days" :key="d.date" :class="{ today: d.date === todayStr() }">{{ d.label }}（{{ d.ja }}）</th>
          </tr></thead>
          <tbody>
            <tr v-for="e in employees" :key="e.id">
              <td class="emp">{{ e.name }}<div class="muted">{{ e.department }}</div></td>
              <td v-for="d in days" :key="d.date" class="cell" @click="openCreate(e.id!, d.date)">
                <div v-for="s in shiftsOf(shifts, e.id!, d.date)" :key="s.id" class="chip"
                  :style="{ background: shiftColor(s) }" @click.stop="openEdit(s)">{{ shiftLabel(s) }}</div>
                <div v-if="dayoffs.some(x => x.employeeId === e.id && x.date === d.date)" class="dayoff">希望休</div>
              </td>
            </tr>
          </tbody>
        </table>
      </div>
      <div class="muted" style="margin-top:8px">
        <span class="dot" style="background:#2e7d32" />早班 <span class="dot" style="background:#1f5fa8" />中班
        <span class="dot" style="background:#e65100" />晚班 <span class="dot" style="background:#4a148c" />夜班
      </div>
    </div>

    <el-row :gutter="14">
      <el-col :span="13">
        <div class="card">
          <h3>约束校验结果（36協定・連続勤務・希望休）</h3>
          <el-empty v-if="!violations.length" description="点击「约束校验」查看红/黄违规" />
          <div v-for="(v, i) in split.errors" :key="'e' + i" class="viol error">
            🔴 {{ v.date }} {{ v.employeeName || empName(v.employeeId) }}【{{ v.rule }}】{{ v.message }}
          </div>
          <div v-for="(v, i) in split.warns" :key="'w' + i" class="viol warn">
            🟡 {{ v.date }} {{ v.employeeName || empName(v.employeeId) }}【{{ v.rule }}】{{ v.message }}
          </div>
        </div>
        <div class="card">
          <h3>希望休申请（希望休一覧）</h3>
          <el-table :data="dayoffs" stripe>
            <el-table-column label="员工"><template #default="{ row }">{{ row.employeeName || empName(row.employeeId) }}</template></el-table-column>
            <el-table-column prop="date" label="日期" width="120" />
            <el-table-column prop="reason" label="理由" />
            <el-table-column prop="status" label="状态" width="110" />
          </el-table>
        </div>
      </el-col>
      <el-col :span="11">
        <div class="card">
          <h3>时段覆盖率（カバー率 实际/需求）</h3>
          <el-empty v-if="!coverage.length" description="校验后显示覆盖率热力表" />
          <table v-else class="cov">
            <thead><tr><th>时段</th><th v-for="d in days" :key="d.date">{{ d.label }}</th></tr></thead>
            <tbody>
              <tr v-for="h in covHours" :key="h"><td>{{ h }}:00</td>
                <td v-for="d in days" :key="d.date"
                  :style="{ background: covCell(d.date, h) ? coverageColor(covCell(d.date, h)!) : '#eee' }">
                  {{ covCell(d.date, h) ? coverageRate(covCell(d.date, h)!) : '-' }}
                </td></tr>
            </tbody>
          </table>
          <div class="muted" style="margin-top:6px">绿=充足 黄=≥80% 红=不足（人員不足）</div>
        </div>
      </el-col>
    </el-row>

    <el-dialog v-model="dialog" :title="form.id ? '编辑班次' : '新增班次（シフト追加）'" width="440px">
      <el-form label-width="90px">
        <el-form-item label="员工"><el-select v-model="form.employeeId" style="width:100%">
          <el-option v-for="e in employees" :key="e.id" :label="e.name" :value="e.id!" /></el-select></el-form-item>
        <el-form-item label="日期"><el-date-picker v-model="form.date" type="date" value-format="YYYY-MM-DD" style="width:100%" /></el-form-item>
        <el-form-item label="开始"><el-time-picker v-model="form.startTime" format="HH:mm" value-format="HH:mm" style="width:100%" /></el-form-item>
        <el-form-item label="结束"><el-time-picker v-model="form.endTime" format="HH:mm" value-format="HH:mm" style="width:100%" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button v-if="form.id" type="danger" style="float:left" @click="remove">删除</el-button>
        <el-button @click="dialog = false">取消</el-button>
        <el-button type="primary" @click="save">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>
<style scoped>
h3 { margin:0 0 12px; }
.grid-wrap { overflow-x:auto; }
.grid { border-collapse:collapse; width:100%; min-width:860px; }
.grid th, .grid td { border:1px solid #e4e9f0; padding:6px; vertical-align:top; font-size:13px; }
.grid th { background:#f2f5f9; } .grid th.today { background:#dbeafe; }
.grid td.emp, .grid th.emp { width:130px; background:#fafcfe; font-weight:600; }
.grid td.cell { min-width:104px; height:52px; cursor:pointer; }
.grid td.cell:hover { background:#f5f9ff; }
.chip { color:#fff; border-radius:6px; padding:3px 6px; margin-bottom:4px; font-size:12px; text-align:center; cursor:pointer; }
.dayoff { color:#e65100; font-size:12px; text-align:center; border:1px dashed #e65100; border-radius:6px; padding:2px; }
.dot { display:inline-block; width:10px; height:10px; border-radius:3px; margin:0 4px 0 10px; }
.viol { padding:8px 10px; border-radius:8px; margin-bottom:8px; font-size:13px; }
.viol.error { background:#fdecea; color:#b71c1c; } .viol.warn { background:#fff8e1; color:#8d6e00; }
.cov { border-collapse:collapse; width:100%; font-size:12px; text-align:center; }
.cov th, .cov td { border:1px solid #e4e9f0; padding:5px 2px; }
</style>
