<script setup lang="ts">
import { demoState } from '../api/client'
</script>
<template>
  <el-tag v-if="demoState.active" type="warning" effect="dark" size="small" title="后端8085未就绪，当前为演示数据">
    演示数据（デモ）
  </el-tag>
</template>
