<script setup lang="ts">
// 员工 H5（移動優先）：大按钮打卡四键 / 今日记录 / 本周シフト / 希望休 / 工资明细。只看本人。
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { api } from '../api/hr'
import { useAuthStore } from '../stores/auth'
import { PUNCH_LABEL, hhmm, mondayOf, monthStr, todayStr, weekDates, yen } from '../utils/format'
import { shiftColor, shiftLabel, shiftsOf } from '../utils/shift'
import type { Payslip, PunchRecord, PunchType, Shift } from '../types'
import DemoBadge from '../components/DemoBadge.vue'

const router = useRouter(); const auth = useAuthStore()
const employeeId = computed(() => auth.user?.employeeId || 3)
const punches = ref<PunchRecord[]>([])
const weekShifts = ref<Shift[]>([])
const slip = ref<Payslip | null>(null)
const tab = ref('punch')
const dayoffDate = ref(''); const dayoffReason = ref('')
const swapDate = ref(''); const swapNote = ref('')
const now = ref(new Date())
setInterval(() => { now.value = new Date() }, 1000)
const clock = computed(() => now.value.toLocaleTimeString('ja-JP', { hour12: false }))

async function load() {
  punches.value = await api.todayPunches(employeeId.value)
  weekShifts.value = await api.shifts(auth.storeCode, mondayOf())
}
onMounted(load)
async function punch(type: PunchType) {
  try {
    const r = await api.punch(employeeId.value, type)
    punches.value.push(r)
    ElMessage.success(`${PUNCH_LABEL[type]} ${hhmm(r.punchTime || r.time)}`)
  } catch (e) { ElMessage.error(e instanceof Error ? e.message : '打卡失败') }
}
async function submitDayoff() {
  if (!dayoffDate.value) { ElMessage.warning('请选择希望休日期'); return }
  await api.createDayoff({ employeeId: employeeId.value, date: dayoffDate.value, reason: dayoffReason.value })
  ElMessage.success('希望休已申请（申請完了）'); dayoffDate.value = ''; dayoffReason.value = ''
}
async function submitSwap() {
  if (!swapDate.value) { ElMessage.warning('请选择换班日期'); return }
  await api.createSwap({ employeeId: employeeId.value, date: swapDate.value, reason: swapNote.value })
  ElMessage.success('换班申请已提交（シフト交換申請）'); swapDate.value = ''; swapNote.value = ''
}
async function loadSlip() { slip.value = await api.payslip(employeeId.value, monthStr()) }
function logout() { auth.logout(); router.push('/login') }
</script>
<template>
  <div class="h5">
    <header>
      <div><b>{{ auth.user?.name }}</b> <span class="muted">{{ auth.storeCode }}</span></div>
      <DemoBadge />
      <el-button size="small" text @click="logout">退出</el-button>
    </header>

    <section v-show="tab === 'punch'">
      <div class="clock">{{ clock }}</div>
      <div class="muted center">{{ todayStr() }} · 打刻（打卡）</div>
      <div class="punch-grid">
        <button class="punch in" @click="punch('CLOCK_IN')">出勤<br /><small>上班打卡</small></button>
        <button class="punch out" @click="punch('CLOCK_OUT')">退勤<br /><small>下班打卡</small></button>
        <button class="punch brk" @click="punch('BREAK_START')">休憩開始<br /><small>休息开始</small></button>
        <button class="punch brk2" @click="punch('BREAK_END')">休憩終了<br /><small>休息结束</small></button>
      </div>
      <div class="card">
        <h3>今日打卡记录（本日の打刻）</h3>
        <el-empty v-if="!punches.length" description="今日尚未打卡" />
        <div v-for="(p, i) in punches" :key="i" class="row">
          <span>{{ PUNCH_LABEL[p.type] || p.type }}</span><b>{{ hhmm(p.punchTime || p.time) }}</b>
        </div>
      </div>
    </section>

    <section v-show="tab === 'shift'">
      <div class="card">
        <h3>本周排班（今週のシフト）</h3>
        <div v-for="d in weekDates(mondayOf())" :key="d.date" class="row">
          <span>{{ d.label }}（{{ d.ja }}）</span>
          <span>
            <span v-for="s in shiftsOf(weekShifts, employeeId, d.date)" :key="s.id" class="chip"
              :style="{ background: shiftColor(s) }">{{ shiftLabel(s) }}</span>
            <span v-if="!shiftsOf(weekShifts, employeeId, d.date).length" class="muted">休（休息）</span>
          </span>
        </div>
      </div>
      <div class="card">
        <h3>希望休申请</h3>
        <el-date-picker v-model="dayoffDate" type="date" value-format="YYYY-MM-DD" placeholder="选择日期" style="width:100%;margin-bottom:10px" />
        <el-input v-model="dayoffReason" placeholder="理由（任意）" style="margin-bottom:10px" />
        <el-button type="primary" style="width:100%" @click="submitDayoff">提交希望休</el-button>
      </div>
      <div class="card">
        <h3>换班申请（シフト交換）</h3>
        <el-date-picker v-model="swapDate" type="date" value-format="YYYY-MM-DD" placeholder="选择日期" style="width:100%;margin-bottom:10px" />
        <el-input v-model="swapNote" placeholder="希望交换对象/理由" style="margin-bottom:10px" />
        <el-button style="width:100%" @click="submitSwap">提交换班申请</el-button>
      </div>
    </section>

    <section v-show="tab === 'pay'">
      <div class="card">
        <h3>工资明细（給与明細）{{ monthStr() }}</h3>
        <el-button v-if="!slip" type="primary" style="width:100%" @click="loadSlip">查看本月工资条</el-button>
        <template v-else>
          <div v-for="(it, i) in slip.items || []" :key="i" class="row">
            <span>{{ it.label }}</span><b>{{ yen(it.amount) }}</b>
          </div>
          <div class="row total"><span>差引支給（手取り）</span><b>{{ yen(slip.netPay) }}</b></div>
        </template>
      </div>
    </section>

    <nav class="tabbar">
      <button :class="{ on: tab === 'punch' }" @click="tab = 'punch'">打刻<br /><small>打卡</small></button>
      <button :class="{ on: tab === 'shift' }" @click="tab = 'shift'">シフト<br /><small>排班/希望休</small></button>
      <button :class="{ on: tab === 'pay' }" @click="tab = 'pay'">給与<br /><small>工资</small></button>
      <button v-if="!auth.isEmployee" @click="router.push('/dashboard')">管理<br /><small>回管理端</small></button>
    </nav>
  </div>
</template>
<style scoped>
.h5 { max-width:520px; margin:0 auto; padding:12px 12px 92px; }
header { display:flex; align-items:center; gap:10px; margin-bottom:8px; }
header .el-button { margin-left:auto; }
.clock { font-size:52px; font-weight:700; text-align:center; color:#16324f; margin-top:10px; font-variant-numeric:tabular-nums; }
.center { text-align:center; margin-bottom:14px; }
.punch-grid { display:grid; grid-template-columns:1fr 1fr; gap:12px; margin-bottom:14px; }
.punch { border:none; border-radius:16px; color:#fff; font-size:24px; font-weight:700; padding:26px 0; cursor:pointer; }
.punch small { font-size:13px; font-weight:400; opacity:.9; }
.punch:active { transform:scale(.97); }
.in { background:#2e7d32; } .out { background:#c62828; } .brk { background:#e65100; } .brk2 { background:#1f5fa8; }
.row { display:flex; justify-content:space-between; align-items:center; padding:9px 2px; border-bottom:1px solid #eef2f7; }
.row.total { font-size:17px; color:#1f5fa8; border-bottom:none; }
.chip { color:#fff; border-radius:6px; padding:3px 8px; font-size:13px; margin-left:6px; }
h3 { margin:0 0 10px; }
.tabbar { position:fixed; left:0; right:0; bottom:0; display:flex; background:#fff; box-shadow:0 -2px 10px rgba(0,0,0,.08); padding-bottom:env(safe-area-inset-bottom); }
.tabbar button { flex:1; border:none; background:none; padding:10px 0; font-size:16px; color:#8492a6; cursor:pointer; }
.tabbar button small { font-size:11px; }
.tabbar button.on { color:#1f5fa8; font-weight:700; }
</style>
