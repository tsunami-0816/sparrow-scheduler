<template>
  <div class="system-container">
    <el-row :gutter="20">
      <el-col :span="12">
        <el-card shadow="never">
          <template #header>系统信息</template>
          <el-descriptions :column="1" border>
            <el-descriptions-item label="系统名称">Sparrow Scheduler</el-descriptions-item>
            <el-descriptions-item label="版本号">v1.0.0</el-descriptions-item>
            <el-descriptions-item label="运行环境">Production</el-descriptions-item>
            <el-descriptions-item label="服务端口">8080</el-descriptions-item>
          </el-descriptions>
        </el-card>
      </el-col>
      <el-col :span="12">
        <el-card shadow="never">
          <template #header>JVM信息</template>
          <el-descriptions :column="1" border>
            <el-descriptions-item label="Java版本">17.0.2</el-descriptions-item>
            <el-descriptions-item label="JVM内存">512MB</el-descriptions-item>
            <el-descriptions-item label="CPU核心数">8</el-descriptions-item>
            <el-descriptions-item label="启动时间">2024-03-15 08:00:00</el-descriptions-item>
          </el-descriptions>
        </el-card>
      </el-col>
    </el-row>
  </div>
</template>

<script setup>
</script>

<style scoped>
.system-container { padding: 0; }
.el-card { margin-bottom: 20px; }
</style>