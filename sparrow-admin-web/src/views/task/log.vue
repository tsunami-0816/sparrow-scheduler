<template>
  <div class="log-container">
    <!-- 搜索栏 -->
    <el-card shadow="never" class="search-card">
      <el-form :model="queryParams" inline>
        <el-form-item label="任务ID">
          <el-input v-model="queryParams.taskId" placeholder="请输入任务ID" clearable />
        </el-form-item>
        <el-form-item label="执行器">
          <el-input v-model="queryParams.executorAddress" placeholder="请输入执行器地址" clearable />
        </el-form-item>
        <el-form-item label="状态">
          <el-select v-model="queryParams.status" placeholder="请选择" clearable>
            <el-option label="执行中" :value="0" />
            <el-option label="成功" :value="1" />
            <el-option label="失败" :value="2" />
          </el-select>
        </el-form-item>
        <el-form-item label="触发时间">
          <el-date-picker
            v-model="dateRange"
            type="datetimerange"
            range-separator="至"
            start-placeholder="开始时间"
            end-placeholder="结束时间"
            value-format="YYYY-MM-DD HH:mm:ss"
            style="width: 380px"
          />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" @click="handleSearch">搜索</el-button>
          <el-button @click="handleReset">重置</el-button>
        </el-form-item>
      </el-form>
    </el-card>

    <!-- 操作栏 -->
    <el-card shadow="never" class="table-card">
      <template #header>
        <div class="table-header">
          <div>
            <el-button 
              type="success" 
              :disabled="!selectedLogs.length" 
              @click="handleBatchRerun"
            >
              <el-icon><RefreshRight /></el-icon>批量重跑
            </el-button>
            <span v-if="selectedLogs.length" class="selected-tip">
              已选择 {{ selectedLogs.length }} 条记录
            </span>
          </div>
          <el-button :icon="Refresh" circle @click="loadData" />
        </div>
      </template>

      <!-- 表格 -->
      <PaginationTable
        :table-data="tableData"
        :loading="loading"
        :total="total"
        :page="queryParams.current"
        :limit="queryParams.size"
        :selection="true"
        show-index
        @pagination="handlePagination"
        @selection-change="handleSelectionChange"
      >
        <el-table-column prop="logId" label="日志ID" width="120" />
        <el-table-column prop="taskId" label="任务ID" width="100" />
        <el-table-column label="任务名称" min-width="150" show-overflow-tooltip>
          <template #default="{ row }">
            {{ getTaskName(row.taskId) }}
          </template>
        </el-table-column>
        <el-table-column prop="executorAddress" label="执行器地址" width="180" show-overflow-tooltip>
          <template #default="{ row }">
            <span v-if="row.executorAddress">{{ row.executorAddress }}</span>
            <span v-else>-</span>
          </template>
        </el-table-column>
        <el-table-column prop="triggerTime" label="触发时间" width="170" />
        <el-table-column prop="costMs" label="耗时" width="100">
          <template #default="{ row }">
            <el-tag v-if="row.costMs" :type="getCostTagType(row.costMs)">
              {{ formatCostTime(row.costMs) }}
            </el-tag>
            <span v-else>-</span>
          </template>
        </el-table-column>
        <el-table-column prop="status" label="状态" width="80">
          <template #default="{ row }">
            <el-tag :type="getStatusTag(row.status)">
              {{ getStatusText(row.status) }}
            </el-tag>
          </template>
        </el-table-column>
        <template #operation="{ row }">
          <el-button type="primary" link @click="handleViewDetail(row)">详情</el-button>
          <el-button 
            v-if="row.status === 2" 
            type="warning" 
            link 
            @click="handleRerun(row)"
          >
            重跑
          </el-button>
        </template>
      </PaginationTable>
    </el-card>

    <!-- 日志详情弹窗 -->
    <el-dialog 
      v-model="detailVisible" 
      title="执行日志详情" 
      width="700px"
      :close-on-click-modal="false"
    >
      <div v-if="currentLog" class="log-detail">
        <el-descriptions :column="2" border>
          <el-descriptions-item label="日志ID">{{ currentLog.logId }}</el-descriptions-item>
          <el-descriptions-item label="任务ID">{{ currentLog.taskId }}</el-descriptions-item>
          <el-descriptions-item label="执行器地址">
            {{ currentLog.executorAddress || '-' }}
          </el-descriptions-item>
          <el-descriptions-item label="状态">
            <el-tag :type="getStatusTag(currentLog.status)">
              {{ getStatusText(currentLog.status) }}
            </el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="触发时间">{{ currentLog.triggerTime }}</el-descriptions-item>
          <el-descriptions-item label="完成时间">{{ currentLog.finishTime || '-' }}</el-descriptions-item>
          <el-descriptions-item label="耗时">{{ currentLog.costMs ? formatCostTime(currentLog.costMs) : '-' }}</el-descriptions-item>
          <el-descriptions-item label="分片信息">
            <span v-if="currentLog.shardTotal && currentLog.shardTotal > 1">
              分片 {{ currentLog.shardIndex }} / {{ currentLog.shardTotal }}
            </span>
            <span v-else>无分片</span>
          </el-descriptions-item>
        </el-descriptions>

        <el-divider content-position="left">执行结果</el-divider>
        <el-descriptions :column="1" border>
          <el-descriptions-item label="执行结果">
            <div v-if="currentLog.result" class="result-content">{{ currentLog.result }}</div>
            <span v-else>-</span>
          </el-descriptions-item>
          <el-descriptions-item label="错误信息">
            <div v-if="currentLog.errorMsg" class="error-content">
              <el-alert type="error" :closable="false" show-icon>
                <template #default>
                  <pre>{{ currentLog.errorMsg }}</pre>
                </template>
              </el-alert>
            </div>
            <span v-else>-</span>
          </el-descriptions-item>
        </el-descriptions>

        <div v-if="currentLog.exceptionStack" class="exception-section">
          <el-divider content-position="left">异常堆栈</el-divider>
          <div class="exception-content">
            <pre>{{ currentLog.exceptionStack }}</pre>
          </div>
        </div>
      </div>
      <template #footer>
        <el-button 
          v-if="currentLog && currentLog.status === 2" 
          type="warning" 
          @click="handleRerun(currentLog)"
        >
          重跑
        </el-button>
        <el-button @click="detailVisible = false">关闭</el-button>
      </template>
    </el-dialog>

    <!-- 重跑确认弹窗 -->
    <el-dialog 
      v-model="rerunDialogVisible" 
      title="重跑确认" 
      width="400px"
      :close-on-click-modal="false"
    >
      <div class="rerun-confirm">
        <el-alert type="warning" :closable="false" show-icon v-if="rerunLogs.length === 1">
          <p>确定要重跑以下任务吗？</p>
          <p class="rerun-task-name">任务ID：{{ rerunLogs[0].taskId }}</p>
          <p class="rerun-log-id">日志ID：{{ rerunLogs[0].logId }}</p>
        </el-alert>
        <el-alert type="warning" :closable="false" show-icon v-else>
          <p>确定要批量重跑 {{ rerunLogs.length }} 个失败任务吗？</p>
        </el-alert>
      </div>
      <template #footer>
        <el-button @click="rerunDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="rerunLoading" @click="confirmRerun">确认重跑</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, reactive, onMounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Refresh, RefreshRight } from '@element-plus/icons-vue'
import { PaginationTable } from '@/components'
import { getLogList, getLogDetail, rerunLog, batchRerunLogs } from '@/api/task'

// ==================== 基础数据 ====================
const loading = ref(false)
const total = ref(0)
const tableData = ref([])
const selectedLogs = ref([])
const dateRange = ref(null)

// ==================== 搜索参数 ====================
const queryParams = reactive({
  current: 1,
  size: 10,
  taskId: '',
  executorAddress: '',
  status: ''
})

// ==================== 弹窗状态 ====================
const detailVisible = ref(false)
const rerunDialogVisible = ref(false)
const rerunLoading = ref(false)
const currentLog = ref(null)
const rerunLogs = ref([])

// 任务名称映射（模拟，实际应从后端获取）
const taskNameMap = {
  1: '数据同步任务',
  2: '缓存刷新任务',
  3: '报表生成任务'
}

// ==================== 工具函数 ====================

// 获取任务名称
const getTaskName = (taskId) => {
  return taskNameMap[taskId] || `任务${taskId}`
}

// 获取状态标签
const getStatusTag = (status) => {
  const tags = { 0: 'info', 1: 'success', 2: 'danger' }
  return tags[status] || 'info'
}

// 获取状态文本
const getStatusText = (status) => {
  const texts = { 0: '执行中', 1: '成功', 2: '失败' }
  return texts[status] || '未知'
}

// 获取耗时标签类型
const getCostTagType = (costMs) => {
  if (costMs < 1000) return 'success'
  if (costMs < 5000) return 'warning'
  return 'danger'
}

// 格式化耗时
const formatCostTime = (ms) => {
  if (ms < 1000) {
    return `${ms}ms`
  } else if (ms < 60000) {
    return `${(ms / 1000).toFixed(2)}s`
  } else {
    return `${Math.floor(ms / 60000)}m ${Math.floor((ms % 60000) / 1000)}s`
  }
}

// ==================== 数据加载 ====================
const loadData = async () => {
  loading.value = true
  try {
    const params = { ...queryParams }
    // 添加时间范围
    if (dateRange.value && dateRange.value.length === 2) {
      params.startTime = dateRange.value[0]
      params.endTime = dateRange.value[1]
    }
    
    const data = await getLogList(params)
    if (data) {
      tableData.value = data.records || data.list || []
      total.value = data.total || 0
    }
  } catch (e) {
    loadMockData()
  } finally {
    loading.value = false
  }
}

// 模拟数据
const loadMockData = () => {
  tableData.value = [
    {
      logId: 1001, taskId: 1, executorAddress: '192.168.1.100:8080',
      triggerTime: '2024-03-15 10:00:00', finishTime: '2024-03-15 10:00:05',
      costMs: 5230, status: 1, result: '同步成功，共处理1000条数据',
      shardIndex: 0, shardTotal: 1
    },
    {
      logId: 1002, taskId: 2, executorAddress: '192.168.1.101:8080',
      triggerTime: '2024-03-15 10:00:00', finishTime: '2024-03-15 10:00:03',
      costMs: 3100, status: 1, result: '缓存刷新成功',
      shardIndex: 1, shardTotal: 3
    },
    {
      logId: 1003, taskId: 2, executorAddress: '192.168.1.102:8080',
      triggerTime: '2024-03-15 10:00:00', finishTime: '2024-03-15 10:00:04',
      costMs: 4200, status: 2, errorMsg: '连接超时：无法访问缓存服务器',
      shardIndex: 2, shardTotal: 3,
      exceptionStack: 'java.net.SocketTimeoutException: Connect timed out\n\tat java.net.PlainSocketImpl.socketConnect(Native Method)\n\tat java.net.PlainSocketImpl.doConnect(PlainSocketImpl.java:199)'
    },
    {
      logId: 1004, taskId: 3, executorAddress: '192.168.1.103:8080',
      triggerTime: '2024-03-15 08:00:00', finishTime: '2024-03-15 08:05:12',
      costMs: 312000, status: 1, result: '报表生成成功',
      shardIndex: 0, shardTotal: 8
    },
    {
      logId: 1005, taskId: 3, executorAddress: '192.168.1.104:8080',
      triggerTime: '2024-03-15 08:00:00', finishTime: '2024-03-15 08:05:30',
      costMs: 330000, status: 2, errorMsg: 'SQL执行超时：查询数据量过大',
      shardIndex: 5, shardTotal: 8,
      exceptionStack: 'java.sql.SQLTimeoutException: Timeout after 300 seconds\n\tat com.mysql.cj.jdbc.exceptions.SQLError.createSQLException(SQLError.java:1107)'
    }
  ]
  total.value = 5
}

// ==================== 事件处理 ====================

const handleSearch = () => {
  queryParams.current = 1
  loadData()
}

const handleReset = () => {
  Object.assign(queryParams, {
    current: 1, size: 10, taskId: '', executorAddress: '', status: ''
  })
  dateRange.value = null
  loadData()
}

const handlePagination = ({ page, limit }) => {
  queryParams.current = page
  queryParams.size = limit
  loadData()
}

// 选择变化
const handleSelectionChange = (selection) => {
  selectedLogs.value = selection
}

// 查看详情
const handleViewDetail = async (row) => {
  try {
    // 尝试获取详情
    const detail = await getLogDetail(row.logId)
    currentLog.value = detail || row
  } catch (e) {
    // 离线状态直接使用行数据
    currentLog.value = row
  }
  detailVisible.value = true
}

// 单条重跑
const handleRerun = async (row) => {
  rerunLogs.value = [row]
  rerunDialogVisible.value = true
}

// 批量重跑
const handleBatchRerun = () => {
  const failedLogs = selectedLogs.value.filter(log => log.status === 2)
  if (failedLogs.length === 0) {
    ElMessage.warning('请选择状态为"失败"的日志进行重跑')
    return
  }
  rerunLogs.value = failedLogs
  rerunDialogVisible.value = true
}

// 确认重跑
const confirmRerun = async () => {
  rerunLoading.value = true
  try {
    if (rerunLogs.value.length === 1) {
      await rerunLog(rerunLogs.value[0].logId)
    } else {
      const logIds = rerunLogs.value.map(log => log.logId)
      await batchRerunLogs(logIds)
    }
    ElMessage.success(`已提交 ${rerunLogs.value.length} 个任务重跑`)
    rerunDialogVisible.value = false
    loadData()
  } catch (e) {
    // 错误已在拦截器处理
  } finally {
    rerunLoading.value = false
  }
}

// ==================== 初始化 ====================
onMounted(() => {
  loadData()
})
</script>

<style lang="scss" scoped>
.search-card {
  margin-bottom: 16px;
}

.table-card {
  .table-header {
    display: flex;
    justify-content: space-between;
    align-items: center;
  }
  
  .selected-tip {
    margin-left: 10px;
    font-size: 13px;
    color: #909399;
  }
}

.log-detail {
  .result-content {
    white-space: pre-wrap;
    word-break: break-all;
    max-height: 100px;
    overflow-y: auto;
  }
  
  .error-content {
    pre {
      margin: 0;
      white-space: pre-wrap;
      word-break: break-all;
      font-family: Consolas, Monaco, monospace;
      font-size: 12px;
    }
  }
}

.exception-section {
  .exception-content {
    background: #2d2d2d;
    color: #f8f8f2;
    padding: 16px;
    border-radius: 4px;
    max-height: 300px;
    overflow-y: auto;
    
    pre {
      margin: 0;
      white-space: pre-wrap;
      word-break: break-all;
      font-family: Consolas, Monaco, monospace;
      font-size: 12px;
      line-height: 1.6;
    }
  }
}

.rerun-confirm {
  .rerun-task-name,
  .rerun-log-id {
    margin: 4px 0;
    font-size: 13px;
  }
}

.result-content {
  pre {
    margin: 0;
  }
}
</style>
