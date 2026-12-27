<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { api } from '../api/hr'
import { hhmm, monthStr } from '../utils/format'
import type { IntegrationException, OutboxEvent } from '../types'
import DemoBadge from '../components/DemoBadge.vue'

const loading = ref(true)
const outbox = ref<OutboxEvent[]>([])
const exceptions = ref<IntegrationException[]>([])
const eventType = ref('ATTENDANCE_CLOSED')
const payload = ref(JSON.stringify({ month: monthStr() }, null, 2))

async function load() {
  loading.value = true
  try {
    outbox.value = await api.outbox()
    exceptions.value = await api.exceptions()
  } finally { loading.value = false }
}
onMounted(load)
async function simulate() {
  let body: Record<string, unknown>
  try { body = JSON.parse(payload.value) } catch { ElMessage.warning('Payload 不是合法 JSON'); return }
  try {
    await api.simulate({ type: eventType.value, ...body })
    ElMessage.success('模拟事件已发送（シミュレーション）')
    load()
  } catch (e) { ElMessage.error(e instanceof Error ? e.message : '发送失败') }
}
</script>
<template>
  <div class="page" v-loading="loading">
    <div class="page-head"><h2>系统联动（連携・Outbox）</h2><DemoBadge />
      <el-button size="small" @click="load">刷新</el-button></div>
    <div class="card">
      <h3>模拟事件（イベント送信テスト）</h3>
      <div class="toolbar">
        <el-select v-model="eventType" style="width:240px">
          <el-option label="考勤月结 ATTENDANCE_CLOSED" value="ATTENDANCE_CLOSED" />
          <el-option label="工资集计 PAYROLL_CALCULATED" value="PAYROLL_CALCULATED" />
          <el-option label="排班发布 SHIFT_PUBLISHED" value="SHIFT_PUBLISHED" />
        </el-select>
        <el-button type="primary" @click="simulate">发送模拟事件</el-button>
        <span class="muted">联动财务/门户（財務・ポータル連携）</span>
      </div>
      <el-input v-model="payload" type="textarea" :rows="3" />
    </div>
    <div class="card">
      <h3>Outbox 事件</h3>
      <el-table :data="outbox" stripe>
        <el-table-column prop="id" label="ID" width="70" />
        <el-table-column label="事件类型"><template #default="{ row }">{{ row.eventType || row.type }}</template></el-table-column>
        <el-table-column prop="aggregateId" label="聚合ID" />
        <el-table-column label="状态" width="120"><template #default="{ row }">
          <el-tag :type="row.status === 'SENT' ? 'success' : row.status === 'FAILED' ? 'danger' : 'warning'">{{ row.status }}</el-tag>
        </template></el-table-column>
        <el-table-column prop="retryCount" label="重试" width="80" />
        <el-table-column label="创建时间" width="110"><template #default="{ row }">{{ hhmm(row.createdAt) }}</template></el-table-column>
      </el-table>
    </div>
    <div class="card">
      <h3>联动异常（連携エラー）</h3>
      <el-empty v-if="!exceptions.length" description="暂无异常" />
      <el-table v-else :data="exceptions" stripe>
        <el-table-column prop="id" label="ID" width="70" />
        <el-table-column prop="eventType" label="事件类型" />
        <el-table-column label="错误"><template #default="{ row }">{{ row.message || row.error }}</template></el-table-column>
        <el-table-column prop="status" label="状态" width="110" />
        <el-table-column label="时间" width="110"><template #default="{ row }">{{ hhmm(row.createdAt) }}</template></el-table-column>
      </el-table>
    </div>
  </div>
</template>
<style scoped>h3 { margin:0 0 12px; }</style>
