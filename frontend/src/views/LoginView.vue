<script setup lang="ts">
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useAuthStore } from '../stores/auth'
import { isEmployeeRole } from '../utils/format'

const router = useRouter(); const auth = useAuthStore()
const username = ref('admin'); const password = ref('Hr@123456'); const loading = ref(false)
async function submit() {
  loading.value = true
  try {
    const user = await auth.login(username.value.trim(), password.value)
    ElMessage.success(`欢迎，${user.name}`)
    router.push(isEmployeeRole(user.role) ? '/h5' : '/dashboard')
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '登录失败')
  } finally { loading.value = false }
}
function fill(u: string) { username.value = u; password.value = 'Hr@123456' }
</script>
<template>
  <div class="wrap">
    <el-card class="box">
      <h1>人事考勤排班</h1>
      <p class="muted">勤怠管理・シフト作成・給与計算</p>
      <el-form @submit.prevent="submit">
        <el-form-item><el-input v-model="username" placeholder="用户名" size="large" /></el-form-item>
        <el-form-item><el-input v-model="password" type="password" show-password placeholder="密码" size="large" @keyup.enter="submit" /></el-form-item>
        <el-button type="primary" size="large" style="width:100%" :loading="loading" @click="submit">登录（ログイン）</el-button>
      </el-form>
      <el-divider>演示账号（密码均为 Hr@123456）</el-divider>
      <div class="demo">
        <el-button size="small" @click="fill('admin')">admin 管理员</el-button>
        <el-button size="small" @click="fill('manager1')">manager1 店长</el-button>
        <el-button size="small" @click="fill('employee1')">employee1 员工→H5</el-button>
      </div>
      <p class="muted" style="margin-top:12px">后端(8085)未就绪时自动使用演示数据并标注。</p>
    </el-card>
  </div>
</template>
<style scoped>
.wrap { min-height:100vh; display:flex; align-items:center; justify-content:center; background:linear-gradient(135deg,#16324f,#1f5fa8); padding:16px; }
.box { width:400px; max-width:100%; text-align:center; }
h1 { margin:8px 0 4px; font-size:26px; }
.demo { display:flex; gap:8px; justify-content:center; flex-wrap:wrap; }
</style>
