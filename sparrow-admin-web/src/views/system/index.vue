<template>
  <div class="system-container">
    <el-row :gutter="20">
      <el-col :span="12">
        <el-card shadow="never">
          <template #header>系统信息</template>
          <el-descriptions :column="1" border>
            <el-descriptions-item label="系统名称">{{ info.systemName || '-' }}</el-descriptions-item>
            <el-descriptions-item label="版本号">{{ info.version ? 'v' + info.version : '-' }}</el-descriptions-item>
            <el-descriptions-item label="运行环境">{{ info.profile || '-' }}</el-descriptions-item>
            <el-descriptions-item label="服务端口">{{ info.port || '-' }}</el-descriptions-item>
          </el-descriptions>
        </el-card>
      </el-col>
      <el-col :span="12">
        <el-card shadow="never">
          <template #header>JVM信息</template>
          <el-descriptions :column="1" border>
            <el-descriptions-item label="Java版本">{{ info.javaVersion || '-' }}</el-descriptions-item>
            <el-descriptions-item label="JVM内存">{{ info.jvmMaxMemoryMb ? info.jvmMaxMemoryMb + 'MB' : '-' }}</el-descriptions-item>
            <el-descriptions-item label="CPU核心数">{{ info.cpuCores || '-' }}</el-descriptions-item>
            <el-descriptions-item label="启动时间">{{ info.startTime || '-' }}</el-descriptions-item>
          </el-descriptions>
        </el-card>
      </el-col>
    </el-row>
  </div>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import request from '@/utils/request'

const info = ref({})

const loadInfo = async () => {
  try {
    // request 拦截器已解包，返回值即业务 data
    const data = await request.get('/system/info')
    info.value = data || {}
  } catch (e) {
    ElMessage.error('获取系统信息失败')
  }
}

onMounted(loadInfo)
</script>

<style scoped>
.system-container { padding: 0; }
.el-card { margin-bottom: 20px; }
</style>
