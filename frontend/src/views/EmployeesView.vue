<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { api } from '../api/hr'
import { employmentLabel, yen } from '../utils/format'
import type { Employee, OrgNode } from '../types'
import DemoBadge from '../components/DemoBadge.vue'

const loading = ref(true)
const tree = ref<OrgNode[]>([])
const employees = ref<Employee[]>([])
const storeFilter = ref('')
const dialog = ref(false)
const form = reactive<Employee>({ code: '', name: '', storeCode: 'S001', department: '', employmentType: 'PART_TIME', skills: [], status: 'ACTIVE' })
const skillsText = ref('')

async function load() {
  loading.value = true
  try {
    tree.value = await api.orgTree()
    employees.value = await api.employees(storeFilter.value || undefined)
  } finally { loading.value = false }
}
onMounted(load)
function onNodeClick(node: OrgNode) {
  if (node.storeCode) { storeFilter.value = node.storeCode; load() }
}
function openCreate() {
  Object.assign(form, { id: undefined, code: '', name: '', storeCode: storeFilter.value || 'S001', department: '', employmentType: 'PART_TIME', hourlyWage: undefined, monthlySalary: undefined, skills: [], hireDate: '', status: 'ACTIVE' })
  skillsText.value = ''; dialog.value = true
}
function openEdit(row: Employee) {
  Object.assign(form, JSON.parse(JSON.stringify(row)))
  skillsText.value = (row.skills || []).join(',')
  dialog.value = true
}
async function save() {
  if (!form.code || !form.name) { ElMessage.warning('工号与姓名必填'); return }
  form.skills = skillsText.value.split(/[,，]/).map(s => s.trim()).filter(Boolean)
  try {
    if (form.id) await api.updateEmployee({ ...form }); else await api.createEmployee({ ...form })
    ElMessage.success('已保存'); dialog.value = false; load()
  } catch (e) { ElMessage.error(e instanceof Error ? e.message : '保存失败') }
}
</script>
<template>
  <div class="page" v-loading="loading">
    <div class="page-head"><h2>组织员工（組織・従業員）</h2><DemoBadge /></div>
    <el-row :gutter="14">
      <el-col :span="6">
        <div class="card">
          <h3>组织树（組織図）</h3>
          <el-tree :data="tree" node-key="id" default-expand-all @node-click="onNodeClick"
            :props="{ label: 'name', children: 'children' }" />
          <el-button size="small" style="margin-top:10px" @click="storeFilter = ''; load()">全部员工</el-button>
        </div>
      </el-col>
      <el-col :span="18">
        <div class="card">
          <div class="toolbar">
            <el-select v-model="storeFilter" placeholder="全部门店" clearable style="width:160px" @change="load">
              <el-option label="赤羽店 S001" value="S001" /><el-option label="池袋店 S002" value="S002" />
            </el-select>
            <el-button type="primary" @click="openCreate">新增员工</el-button>
            <span class="muted">共 {{ employees.length }} 人</span>
          </div>
          <el-table :data="employees" stripe>
            <el-table-column prop="code" label="工号" width="90" />
            <el-table-column prop="name" label="姓名" />
            <el-table-column prop="storeCode" label="门店" width="90" />
            <el-table-column prop="department" label="部门" />
            <el-table-column label="雇佣形态"><template #default="{ row }">{{ employmentLabel(row.employmentType) }}</template></el-table-column>
            <el-table-column label="时薪/月薪"><template #default="{ row }">{{ row.monthlySalary ? yen(row.monthlySalary) + '/月' : yen(row.hourlyWage) + '/h' }}</template></el-table-column>
            <el-table-column label="技能（スキル）"><template #default="{ row }">
              <el-tag v-for="s in row.skills || []" :key="s" size="small" style="margin-right:4px">{{ s }}</el-tag>
            </template></el-table-column>
            <el-table-column prop="hireDate" label="入职日" width="110" />
            <el-table-column label="状态" width="90"><template #default="{ row }">
              <el-tag :type="row.status === 'ACTIVE' ? 'success' : 'info'">{{ row.status === 'ACTIVE' ? '在职' : row.status }}</el-tag>
            </template></el-table-column>
            <el-table-column label="操作" width="80"><template #default="{ row }">
              <el-button size="small" @click="openEdit(row)">编辑</el-button>
            </template></el-table-column>
          </el-table>
        </div>
      </el-col>
    </el-row>
    <el-dialog v-model="dialog" :title="form.id ? '编辑员工' : '新增员工'" width="560px">
      <el-form label-width="110px">
        <el-form-item label="工号"><el-input v-model="form.code" /></el-form-item>
        <el-form-item label="姓名"><el-input v-model="form.name" /></el-form-item>
        <el-form-item label="门店"><el-select v-model="form.storeCode" style="width:100%">
          <el-option label="赤羽店 S001" value="S001" /><el-option label="池袋店 S002" value="S002" /></el-select></el-form-item>
        <el-form-item label="部门"><el-input v-model="form.department" placeholder="キッチン / ホール" /></el-form-item>
        <el-form-item label="雇佣形态"><el-select v-model="form.employmentType" style="width:100%">
          <el-option label="正式员工（正社員）" value="FULL_TIME" /><el-option label="兼职（パート）" value="PART_TIME" />
          <el-option label="打工（アルバイト）" value="ARUBAITO" /><el-option label="合同工（契約社員）" value="CONTRACT" />
        </el-select></el-form-item>
        <el-form-item label="时薪(円)"><el-input-number v-model="form.hourlyWage" :min="0" style="width:100%" /></el-form-item>
        <el-form-item label="月薪(円)"><el-input-number v-model="form.monthlySalary" :min="0" style="width:100%" /></el-form-item>
        <el-form-item label="技能"><el-input v-model="skillsText" placeholder="逗号分隔，如 調理,レジ" /></el-form-item>
        <el-form-item label="入职日"><el-date-picker v-model="form.hireDate" type="date" value-format="YYYY-MM-DD" style="width:100%" /></el-form-item>
        <el-form-item label="状态"><el-select v-model="form.status" style="width:100%">
          <el-option label="在职" value="ACTIVE" /><el-option label="离职" value="LEFT" /></el-select></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialog = false">取消</el-button>
        <el-button type="primary" @click="save">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>
<style scoped>h3 { margin:0 0 12px; }</style>
