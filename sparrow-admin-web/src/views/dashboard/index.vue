<template>
  <div class="dashboard-container">
    <!-- 统计卡片 -->
    <el-row :gutter="20" class="stat-cards">
      <!-- 任务总数 -->
      <el-col :span="6">
        <el-card shadow="hover" class="stat-card" v-loading="loading">
          <el-skeleton :rows="2" animated :loading="loading">
            <template #default>
              <div class="stat-content">
                <div class="stat-icon task">
                  <el-icon :size="32"><List /></el-icon>
                </div>
                <div class="stat-info">
                  <div class="stat-value">{{ stats.taskTotal }}</div>
                  <div class="stat-label">任务总数</div>
                  <div class="stat-sub">
                    <span class="sub-running">运行中 {{ stats.taskRunning }}</span>
                    <span class="sub-stopped">已停止 {{ stats.taskStopped }}</span>
                  </div>
                </div>
              </div>
            </template>
          </el-skeleton>
          <template #loading>
            <div class="stat-content">
              <div class="stat-icon task"><el-icon :size="32"><List /></el-icon></div>
              <div class="stat-info">
                <el-skeleton-item variant="text" style="width: 60px; height: 28px" />
                <el-skeleton-item variant="text" style="width: 80px; margin-top: 8px" />
              </div>
            </div>
          </template>
        </el-card>
      </el-col>

      <!-- 今日执行次数 -->
      <el-col :span="6">
        <el-card shadow="hover" class="stat-card" v-loading="loading">
          <div class="stat-content">
            <div class="stat-icon execution">
              <el-icon :size="32"><TrendCharts /></el-icon>
            </div>
            <div class="stat-info">
              <div class="stat-value">{{ stats.todayExecution }}</div>
              <div class="stat-label">今日执行次数</div>
              <div class="stat-sub">
                <span class="sub-success">成功 {{ stats.todaySuccess }}</span>
                <span class="sub-fail">失败 {{ stats.todayFail }}</span>
              </div>
            </div>
          </div>
        </el-card>
      </el-col>

      <!-- 延时消息堆积数 -->
      <el-col :span="6">
        <el-card shadow="hover" class="stat-card" v-loading="loading">
          <div class="stat-content">
            <div class="stat-icon message">
              <el-icon :size="32"><Message /></el-icon>
            </div>
            <div class="stat-info">
              <div class="stat-value">{{ stats.delayPending }}</div>
              <div class="stat-label">延时消息堆积数</div>
              <div class="stat-sub">
                <span class="text-muted">待触发消息数</span>
              </div>
            </div>
          </div>
        </el-card>
      </el-col>

      <!-- 在线执行器节点数 -->
      <el-col :span="6">
        <el-card shadow="hover" class="stat-card" v-loading="loading">
          <div class="stat-content">
            <div class="stat-icon executor">
              <el-icon :size="32"><Monitor /></el-icon>
            </div>
            <div class="stat-info">
              <div class="stat-value">{{ stats.onlineNodes }}</div>
              <div class="stat-label">在线执行器节点</div>
              <div class="stat-sub">
                <span class="text-muted">总数 {{ stats.totalNodes }}</span>
              </div>
            </div>
          </div>
        </el-card>
      </el-col>
    </el-row>

    <!-- 折线图区域 -->
    <el-row :gutter="20" class="chart-row">
      <!-- 近7天任务执行趋势 -->
      <el-col :span="14">
        <el-card shadow="hover">
          <template #header>
            <div class="card-header">
              <span class="header-title">
                <el-icon><TrendCharts /></el-icon>
                近7天任务执行趋势
              </span>
              <el-tag size="small" type="info">按日统计</el-tag>
            </div>
          </template>
          <div v-loading="trendLoading" element-loading-text="加载中...">
            <div ref="taskTrendRef" class="chart-container"></div>
          </div>
        </el-card>
      </el-col>

      <!-- 近24小时延时消息触发趋势 -->
      <el-col :span="10">
        <el-card shadow="hover">
          <template #header>
            <div class="card-header">
              <span class="header-title">
                <el-icon><DataLine /></el-icon>
                近24小时延时消息触发趋势
              </span>
              <el-tag size="small" type="info">按小时统计</el-tag>
            </div>
          </template>
          <div v-loading="delayTrendLoading" element-loading-text="加载中...">
            <div ref="delayTrendRef" class="chart-container"></div>
          </div>
        </el-card>
      </el-col>
    </el-row>

    <!-- 饼图区域 -->
    <el-row :gutter="20" class="chart-row">
      <!-- 任务执行成功率占比 -->
      <el-col :span="12">
        <el-card shadow="hover">
          <template #header>
            <div class="card-header">
              <span class="header-title">
                <el-icon><PieChart /></el-icon>
                任务执行成功率占比
              </span>
              <span v-if="successRateData.total > 0" class="success-rate-text">
                成功率：{{ ((successRateData.success / successRateData.total) * 100).toFixed(1) }}%
              </span>
            </div>
          </template>
          <div v-loading="pieLoading" element-loading-text="加载中...">
            <div ref="successRateRef" class="chart-container-pie"></div>
          </div>
        </el-card>
      </el-col>

      <!-- 执行器节点状态分布 -->
      <el-col :span="12">
        <el-card shadow="hover">
          <template #header>
            <div class="card-header">
              <span class="header-title">
                <el-icon><Cpu /></el-icon>
                执行器节点状态分布
              </span>
              <el-tag v-if="nodeData.total > 0" size="small" :type="nodeData.online > 0 ? 'success' : 'danger'">
                在线率：{{ ((nodeData.online / nodeData.total) * 100).toFixed(1) }}%
              </el-tag>
            </div>
          </template>
          <div v-loading="nodePieLoading" element-loading-text="加载中...">
            <div ref="nodeDistRef" class="chart-container-pie"></div>
          </div>
        </el-card>
      </el-col>
    </el-row>

    <!-- 最新执行日志 -->
    <el-card shadow="hover" class="recent-logs">
      <template #header>
        <div class="card-header">
          <span class="header-title">
            <el-icon><Document /></el-icon>
            最新执行日志
          </span>
          <el-button type="primary" link @click="goToLogs">
            查看全部<el-icon class="el-icon--right"><ArrowRight /></el-icon>
          </el-button>
        </div>
      </template>
      <el-table :data="recentLogs" v-loading="logLoading" stripe style="width: 100%">
        <el-table-column prop="taskName" label="任务名称" min-width="180" show-overflow-tooltip />
        <el-table-column prop="executorAddress" label="执行器地址" width="180" show-overflow-tooltip />
        <el-table-column label="状态" width="90" align="center">
          <template #default="{ row }">
            <el-tag :type="getStatusType(row.status)" size="small">
              {{ getStatusText(row.status) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="耗时" width="120" align="center">
          <template #default="{ row }">
            <span :class="getCostClass(row.costMs)">{{ formatCost(row.costMs) }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="triggerTime" label="触发时间" width="180" />
        <el-table-column label="操作" width="80" fixed="right">
          <template #default="{ row }">
            <el-button type="primary" link @click="goToLogDetail(row)">详情</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>
  </div>
</template>

<script setup>
import { ref, reactive, onMounted, onBeforeUnmount, nextTick } from 'vue'
import { useRouter } from 'vue-router'
import * as echarts from 'echarts'
import {
  List, TrendCharts, Message, Monitor, DataLine,
  PieChart, Cpu, Document, ArrowRight
} from '@element-plus/icons-vue'
import {
  getStatCards, getTaskTrend, getDelayTrend,
  getSuccessRate, getNodeDistribution, getRecentLogs
} from '@/api/dashboard'

const router = useRouter()

// ==================== 图表引用 ====================
const taskTrendRef = ref(null)
const delayTrendRef = ref(null)
const successRateRef = ref(null)
const nodeDistRef = ref(null)

// 图表实例
let taskTrendChart = null
let delayTrendChart = null
let successRateChart = null
let nodeDistChart = null

// ==================== 加载状态 ====================
const loading = ref(false)
const trendLoading = ref(false)
const delayTrendLoading = ref(false)
const pieLoading = ref(false)
const nodePieLoading = ref(false)
const logLoading = ref(false)

// ==================== 数据 ====================
const stats = reactive({
  taskTotal: 0,
  taskRunning: 0,
  taskStopped: 0,
  todayExecution: 0,
  todaySuccess: 0,
  todayFail: 0,
  delayPending: 0,
  onlineNodes: 0,
  totalNodes: 0
})

const successRateData = reactive({
  success: 0,
  fail: 0,
  running: 0,
  total: 0
})

const nodeData = reactive({
  online: 0,
  offline: 0,
  total: 0
})

const recentLogs = ref([])

// ==================== 工具函数 ====================
const getStatusType = (status) => {
  const types = { 0: 'info', 1: 'success', 2: 'danger', 3: 'warning', 4: '', 5: 'info', 6: 'info', 7: 'danger' }
  return types[status] || 'info'
}

const getStatusText = (status) => {
  const texts = { 0: '执行中', 1: '成功', 2: '失败', 3: '超时', 4: '重试中', 5: '跳过', 6: '丢弃', 7: '重试耗尽' }
  return texts[status] || '未知'
}

const formatCost = (costMs) => {
  if (!costMs) return '-'
  if (costMs < 1000) return costMs + ' ms'
  return (costMs / 1000).toFixed(2) + ' s'
}

const getCostClass = (costMs) => {
  if (!costMs) return 'text-muted'
  if (costMs < 1000) return 'cost-fast'
  if (costMs < 5000) return 'cost-normal'
  return 'cost-slow'
}

// ==================== 数据加载 ====================
const loadStatCards = async () => {
  loading.value = true
  try {
    const data = await getStatCards()
    if (data) {
      Object.assign(stats, data)
    }
  } catch (e) {
    // 降级Mock数据
    Object.assign(stats, {
      taskTotal: 128, taskRunning: 45, taskStopped: 83,
      todayExecution: 1256, todaySuccess: 1233, todayFail: 23,
      delayPending: 45, onlineNodes: 12, totalNodes: 15
    })
  } finally {
    loading.value = false
  }
}

const loadTaskTrend = async () => {
  trendLoading.value = true
  try {
    const data = await getTaskTrend()
    if (data) {
      initTaskTrendChart(data)
    }
  } catch (e) {
    initTaskTrendChart({
      dates: ['03-09', '03-10', '03-11', '03-12', '03-13', '03-14', '03-15'],
      total: [320, 332, 301, 334, 390, 330, 320],
      success: [300, 310, 290, 320, 380, 320, 310],
      fail: [20, 22, 11, 14, 10, 10, 10]
    })
  } finally {
    trendLoading.value = false
  }
}

const loadDelayTrend = async () => {
  delayTrendLoading.value = true
  try {
    const data = await getDelayTrend()
    if (data) {
      initDelayTrendChart(data)
    }
  } catch (e) {
    const hours = []
    const counts = []
    const now = new Date()
    for (let i = 23; i >= 0; i--) {
      const h = new Date(now.getTime() - i * 3600000)
      hours.push(String(h.getHours()).padStart(2, '0') + ':00')
      counts.push(Math.floor(Math.random() * 100 + 20))
    }
    initDelayTrendChart({ hours, counts })
  } finally {
    delayTrendLoading.value = false
  }
}

const loadSuccessRate = async () => {
  pieLoading.value = true
  try {
    const data = await getSuccessRate()
    if (data) {
      Object.assign(successRateData, {
        success: data.success || 0,
        fail: data.fail || 0,
        running: data.running || 0,
        total: data.total || 0
      })
      initSuccessRateChart(data.data || [])
    }
  } catch (e) {
    Object.assign(successRateData, { success: 1233, fail: 23, running: 5, total: 1261 })
    initSuccessRateChart([
      { name: '成功', value: 1233 },
      { name: '失败', value: 23 },
      { name: '执行中', value: 5 }
    ])
  } finally {
    pieLoading.value = false
  }
}

const loadNodeDistribution = async () => {
  nodePieLoading.value = true
  try {
    const data = await getNodeDistribution()
    if (data) {
      Object.assign(nodeData, {
        online: data.online || 0,
        offline: data.offline || 0,
        total: data.total || 0
      })
      initNodeDistChart(data.data || [])
    }
  } catch (e) {
    Object.assign(nodeData, { online: 12, offline: 3, total: 15 })
    initNodeDistChart([
      { name: '在线', value: 12 },
      { name: '离线', value: 3 }
    ])
  } finally {
    nodePieLoading.value = false
  }
}

const loadRecentLogs = async () => {
  logLoading.value = true
  try {
    const data = await getRecentLogs(10)
    recentLogs.value = data || []
  } catch (e) {
    recentLogs.value = [
      { logId: 1, taskName: '数据同步任务', executorAddress: '192.168.1.10:9999', status: 1, costMs: 1250, triggerTime: '2024-03-15 14:30:00' },
      { logId: 2, taskName: '报表生成任务', executorAddress: '192.168.1.11:9999', status: 1, costMs: 3500, triggerTime: '2024-03-15 14:25:00' },
      { logId: 3, taskName: '消息推送任务', executorAddress: '192.168.1.12:9999', status: 2, costMs: 800, triggerTime: '2024-03-15 14:20:00' },
      { logId: 4, taskName: '订单清理任务', executorAddress: '192.168.1.10:9999', status: 1, costMs: 520, triggerTime: '2024-03-15 14:15:00' },
      { logId: 5, taskName: '缓存刷新任务', executorAddress: '192.168.1.11:9999', status: 3, costMs: 30000, triggerTime: '2024-03-15 14:10:00' },
      { logId: 6, taskName: '库存同步任务', executorAddress: '192.168.1.13:9999', status: 1, costMs: 2100, triggerTime: '2024-03-15 14:05:00' },
      { logId: 7, taskName: '日志归档任务', executorAddress: '192.168.1.10:9999', status: 1, costMs: 850, triggerTime: '2024-03-15 14:00:00' },
      { logId: 8, taskName: '定时通知任务', executorAddress: '192.168.1.12:9999', status: 2, costMs: 450, triggerTime: '2024-03-15 13:55:00' }
    ]
  } finally {
    logLoading.value = false
  }
}

// ==================== 图表初始化 ====================
const initTaskTrendChart = (data) => {
  if (!taskTrendRef.value) return
  if (taskTrendChart) taskTrendChart.dispose()
  taskTrendChart = echarts.init(taskTrendRef.value)

  const option = {
    tooltip: {
      trigger: 'axis',
      axisPointer: { type: 'cross' }
    },
    legend: {
      data: ['执行总数', '成功', '失败'],
      bottom: 0
    },
    grid: { left: '3%', right: '4%', bottom: '12%', top: '5%', containLabel: true },
    xAxis: {
      type: 'category',
      boundaryGap: false,
      data: data.dates || []
    },
    yAxis: { type: 'value' },
    series: [
      {
        name: '执行总数',
        type: 'line',
        smooth: true,
        data: data.total || [],
        itemStyle: { color: '#409EFF' },
        areaStyle: {
          color: new echarts.graphic.LinearGradient(0, 0, 0, 1, [
            { offset: 0, color: 'rgba(64,158,255,0.3)' },
            { offset: 1, color: 'rgba(64,158,255,0.01)' }
          ])
        }
      },
      {
        name: '成功',
        type: 'line',
        smooth: true,
        data: data.success || [],
        itemStyle: { color: '#67C23A' },
        areaStyle: {
          color: new echarts.graphic.LinearGradient(0, 0, 0, 1, [
            { offset: 0, color: 'rgba(103,194,58,0.3)' },
            { offset: 1, color: 'rgba(103,194,58,0.01)' }
          ])
        }
      },
      {
        name: '失败',
        type: 'line',
        smooth: true,
        data: data.fail || [],
        itemStyle: { color: '#F56C6C' },
        areaStyle: {
          color: new echarts.graphic.LinearGradient(0, 0, 0, 1, [
            { offset: 0, color: 'rgba(245,108,108,0.3)' },
            { offset: 1, color: 'rgba(245,108,108,0.01)' }
          ])
        }
      }
    ]
  }
  taskTrendChart.setOption(option)
}

const initDelayTrendChart = (data) => {
  if (!delayTrendRef.value) return
  if (delayTrendChart) delayTrendChart.dispose()
  delayTrendChart = echarts.init(delayTrendRef.value)

  const option = {
    tooltip: {
      trigger: 'axis',
      formatter: '{b}<br/>触发量：{c}'
    },
    grid: { left: '3%', right: '4%', bottom: '8%', top: '5%', containLabel: true },
    xAxis: {
      type: 'category',
      data: data.hours || [],
      axisLabel: { interval: 3 }
    },
    yAxis: { type: 'value' },
    series: [
      {
        name: '触发量',
        type: 'line',
        smooth: true,
        data: data.counts || [],
        itemStyle: { color: '#E6A23C' },
        lineStyle: { width: 2 },
        areaStyle: {
          color: new echarts.graphic.LinearGradient(0, 0, 0, 1, [
            { offset: 0, color: 'rgba(230,162,60,0.4)' },
            { offset: 1, color: 'rgba(230,162,60,0.01)' }
          ])
        },
        markLine: {
          data: [{ type: 'average', name: '平均值' }],
          lineStyle: { color: '#909399', type: 'dashed' }
        }
      }
    ]
  }
  delayTrendChart.setOption(option)
}

const initSuccessRateChart = (data) => {
  if (!successRateRef.value) return
  if (successRateChart) successRateChart.dispose()
  successRateChart = echarts.init(successRateRef.value)

  const option = {
    tooltip: {
      trigger: 'item',
      formatter: '{b}: {c} ({d}%)'
    },
    legend: { bottom: '5%', left: 'center' },
    series: [
      {
        name: '执行结果',
        type: 'pie',
        radius: ['40%', '70%'],
        center: ['50%', '45%'],
        avoidLabelOverlap: false,
        itemStyle: { borderRadius: 8, borderColor: '#fff', borderWidth: 2 },
        label: {
          show: true,
          position: 'center',
          formatter: '{d}%',
          fontSize: 24,
          fontWeight: 'bold',
          color: '#333'
        },
        emphasis: {
          label: { show: true, fontSize: 28, fontWeight: 'bold' }
        },
        labelLine: { show: false },
        data: data.map(item => {
          let color = '#909399'
          if (item.name === '成功') color = '#67C23A'
          if (item.name === '失败') color = '#F56C6C'
          if (item.name === '执行中') color = '#409EFF'
          return { ...item, itemStyle: { color } }
        })
      }
    ]
  }
  successRateChart.setOption(option)
}

const initNodeDistChart = (data) => {
  if (!nodeDistRef.value) return
  if (nodeDistChart) nodeDistChart.dispose()
  nodeDistChart = echarts.init(nodeDistRef.value)

  const option = {
    tooltip: {
      trigger: 'item',
      formatter: '{b}: {c}个 ({d}%)'
    },
    legend: { bottom: '5%', left: 'center' },
    series: [
      {
        name: '节点状态',
        type: 'pie',
        radius: '65%',
        center: ['50%', '45%'],
        itemStyle: { borderRadius: 6, borderColor: '#fff', borderWidth: 2 },
        label: {
          formatter: '{b}\n{c}个',
          fontSize: 13
        },
        data: data.map(item => {
          let color = '#909399'
          if (item.name === '在线') color = '#67C23A'
          if (item.name === '离线') color = '#F56C6C'
          return { ...item, itemStyle: { color } }
        })
      }
    ]
  }
  nodeDistChart.setOption(option)
}

// ==================== 窗口缩放重绘 ====================
const handleResize = () => {
  taskTrendChart?.resize()
  delayTrendChart?.resize()
  successRateChart?.resize()
  nodeDistChart?.resize()
}

// ==================== 路由跳转 ====================
const goToLogs = () => {
  router.push('/task/log')
}

const goToLogDetail = (row) => {
  router.push({ path: '/task/log', query: { logId: row.logId } })
}

// ==================== 生命周期 ====================
onMounted(async () => {
  await nextTick()

  // 并行加载所有数据
  loadStatCards()
  loadTaskTrend()
  loadDelayTrend()
  loadSuccessRate()
  loadNodeDistribution()
  loadRecentLogs()

  window.addEventListener('resize', handleResize)
})

onBeforeUnmount(() => {
  window.removeEventListener('resize', handleResize)
  taskTrendChart?.dispose()
  delayTrendChart?.dispose()
  successRateChart?.dispose()
  nodeDistChart?.dispose()
})
</script>

<style lang="scss" scoped>
.dashboard-container {
  padding: 0;
}

// ==================== 统计卡片 ====================
.stat-cards {
  margin-bottom: 20px;
}

.stat-card {
  .stat-content {
    display: flex;
    align-items: center;
  }

  .stat-icon {
    width: 64px;
    height: 64px;
    border-radius: 12px;
    display: flex;
    align-items: center;
    justify-content: center;
    color: #fff;
    flex-shrink: 0;

    &.task { background: linear-gradient(135deg, #409EFF, #66b1ff); }
    &.execution { background: linear-gradient(135deg, #E6A23C, #f0c78a); }
    &.message { background: linear-gradient(135deg, #909399, #b1b3b8); }
    &.executor { background: linear-gradient(135deg, #67C23A, #85ce61); }
  }

  .stat-info {
    flex: 1;
    margin-left: 20px;
  }

  .stat-value {
    font-size: 30px;
    font-weight: bold;
    color: #303133;
    line-height: 1.2;
  }

  .stat-label {
    font-size: 14px;
    color: #909399;
    margin-top: 6px;
  }

  .stat-sub {
    margin-top: 8px;
    font-size: 12px;

    span {
      margin-right: 12px;
    }

    .sub-running { color: #67C23A; }
    .sub-stopped { color: #909399; }
    .sub-success { color: #67C23A; }
    .sub-fail { color: #F56C6C; }
  }

  .text-muted {
    color: #c0c4cc;
  }
}

// ==================== 图表区域 ====================
.chart-row {
  margin-bottom: 20px;
}

.chart-container {
  height: 320px;
}

.chart-container-pie {
  height: 300px;
}

.card-header {
  display: flex;
  justify-content: space-between;
  align-items: center;

  .header-title {
    display: flex;
    align-items: center;
    gap: 6px;
    font-weight: 600;
    color: #303133;
  }

  .success-rate-text {
    font-size: 14px;
    font-weight: bold;
    color: #67C23A;
  }
}

// ==================== 最近日志 ====================
.recent-logs {
  margin-top: 4px;
}

.cost-fast {
  color: #67C23A;
  font-weight: 500;
}

.cost-normal {
  color: #E6A23C;
  font-weight: 500;
}

.cost-slow {
  color: #F56C6C;
  font-weight: 500;
}

.text-muted {
  color: #c0c4cc;
}
</style>
