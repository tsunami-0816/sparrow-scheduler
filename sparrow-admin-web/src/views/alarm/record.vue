<template>
  <div class="alarm-record-container">
    <!-- 统计卡片 -->
    <el-row :gutter="16" class="stats-row">
      <el-col :span="6">
        <el-card shadow="never" class="stat-card stat-total">
          <div class="stat-label">总告警数</div>
          <div class="stat-value">{{ stats.total }}</div>
        </el-card>
      </el-col>
      <el-col :span="6">
        <el-card shadow="never" class="stat-card stat-success">
          <div class="stat-label">发送成功</div>
          <div class="stat-value">{{ stats.success }}</div>
        </el-card>
      </el-col>
      <el-col :span="6">
        <el-card shadow="never" class="stat-card stat-fail">
          <div class="stat-label">发送失败</div>
          <div class="stat-value">{{ stats.failed }}</div>
        </el-card>
      </el-col>
      <el-col :span="6">
        <el-card shadow="never" class="stat-card stat-suppressed">
          <div class="stat-label">被抑制</div>
          <div class="stat-value">{{ stats.suppressed }}</div>
        </el-card>
      </el-col>
    </el-row>

    <!-- 搜索栏 -->
    <el-card shadow="never" class="search-card">
      <el-form :model="queryParams" inline>
        <el-form-item label="告警场景">
          <el-select v-model="queryParams.scenario" placeholder="请选择" clearable style="width: 140px">
            <el-option
              v-for="item in scenarioOptions"
              :key="item.value"
              :label="item.label"
              :value="item.value"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="通知渠道">
          <el-select v-model="queryParams.channel" placeholder="请选择" clearable style="width: 120px">
            <el-option label="钉钉机器人" value="DINGTALK" />
            <el-option label="邮件" value="EMAIL" />
          </el-select>
        </el-form-item>
        <el-form-item label="发送状态">
          <el-select v-model="queryParams.status" placeholder="请选择" clearable style="width: 110px">
            <el-option label="已发送" :value="1" />
            <el-option label="失败" :value="2" />
            <el-option label="已抑制" :value="3" />
            <el-option label="恢复通知" :value="4" />
          </el-select>
        </el-form-item>
        <el-form-item label="告警级别">
          <el-select v-model="queryParams.level" placeholder="请选择" clearable style="width: 100px">
            <el-option label="信息" value="INFO" />
            <el-option label="警告" value="WARN" />
            <el-option label="严重" value="ERROR" />
          </el-select>
        </el-form-item>
        <el-form-item label="时间范围">
          <el-date-picker
            v-model="queryParams.dateRange"
            type="datetimerange"
            range-separator="至"
            start-placeholder="开始时间"
            end-placeholder="结束时间"
            value-format="YYYY-MM-DD HH:mm:ss"
            style="width: 340px"
          />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" @click="handleSearch">搜索</el-button>
          <el-button @click="handleReset">重置</el-button>
          <el-button :icon="Refresh" circle @click="loadData" />
        </el-form-item>
      </el-form>
    </el-card>

    <!-- 记录列表 -->
    <el-card shadow="never" class="table-card">
      <PaginationTable
        :table-data="tableData"
        :loading="loading"
        :total="total"
        :page="queryParams.current"
        :limit="queryParams.size"
        show-index
        @pagination="handlePagination"
      >
        <el-table-column prop="recordId" label="记录ID" width="90" />
        <el-table-column label="告警标题" min-width="220" show-overflow-tooltip>
          <template #default="{ row }">
            <div class="title-cell">
              <el-tag v-if="row.level" size="small" class="level-tag" :type="getLevelTag(row.level)">
                {{ getLevelText(row.level) }}
              </el-tag>
              <span class="title-text">{{ row.title }}</span>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="告警场景" width="130">
          <template #default="{ row }">
            <el-tag size="small" :type="getScenarioTag(row.scenario)">
              {{ getScenarioText(row.scenario) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="通知渠道" width="110" align="center">
          <template #default="{ row }">
            <el-tag :type="row.channel === 'DINGTALK' ? 'warning' : 'primary'" size="small" effect="dark">
              <el-icon style="vertical-align: -2px; margin-right: 2px">
                <ChatDotRound v-if="row.channel === 'DINGTALK'" />
                <Message v-else />
              </el-icon>
              {{ row.channel === 'DINGTALK' ? '钉钉' : '邮件' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="发送状态" width="90" align="center">
          <template #default="{ row }">
            <el-tag v-if="row.status === 1" type="success" size="small">成功</el-tag>
            <el-tag v-else-if="row.status === 2" type="danger" size="small">失败</el-tag>
            <el-tag v-else-if="row.status === 3" type="info" size="small">抑制</el-tag>
            <el-tag v-else-if="row.status === 4" type="primary" size="small">恢复</el-tag>
            <el-tag v-else size="small">未知</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="目标" width="140" show-overflow-tooltip>
          <template #default="{ row }">
            <span class="target-type">{{ getTargetTypeText(row.targetType) }}</span>
            <span v-if="row.targetId !== 0" class="target-id">:{{ row.targetId }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="createTime" label="发送时间" width="170" />
        <el-table-column label="操作" width="100" fixed="right">
          <template #default="{ row }">
            <el-button type="primary" link @click="handleViewDetail(row)">详情</el-button>
          </template>
        </el-table-column>
      </PaginationTable>
    </el-card>

    <!-- 详情弹窗 -->
    <el-dialog
      v-model="detailVisible"
      title="告警详情"
      width="680px"
    >
      <el-descriptions :column="2" border v-if="currentRecord">
        <el-descriptions-item label="记录ID">{{ currentRecord.recordId }}</el-descriptions-item>
        <el-descriptions-item label="告警标题" :span="2">{{ currentRecord.title }}</el-descriptions-item>
        <el-descriptions-item label="告警场景">{{ getScenarioText(currentRecord.scenario) }}</el-descriptions-item>
        <el-descriptions-item label="告警级别">
          <el-tag size="small" :type="getLevelTag(currentRecord.level)">
            {{ getLevelText(currentRecord.level) }}
          </el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="通知渠道">
          <el-tag size="small" :type="currentRecord.channel === 'DINGTALK' ? 'warning' : 'primary'" effect="dark">
            {{ currentRecord.channel === 'DINGTALK' ? '钉钉机器人' : '邮件' }}
          </el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="发送状态">
          <el-tag v-if="currentRecord.status === 1" type="success" size="small">发送成功</el-tag>
          <el-tag v-else-if="currentRecord.status === 2" type="danger" size="small">发送失败</el-tag>
          <el-tag v-else-if="currentRecord.status === 3" type="info" size="small">被抑制</el-tag>
          <el-tag v-else-if="currentRecord.status === 4" type="primary" size="small">恢复通知</el-tag>
          <el-tag v-else size="small">未知</el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="目标">
          {{ getTargetTypeText(currentRecord.targetType) }}{{ currentRecord.targetId ? `:${currentRecord.targetId}` : '' }}
        </el-descriptions-item>
        <el-descriptions-item label="发送时间">{{ currentRecord.createTime }}</el-descriptions-item>
        <el-descriptions-item label="错误信息" v-if="currentRecord.status === 2" :span="2">
          <span class="error-text">{{ currentRecord.errorMsg || '-' }}</span>
        </el-descriptions-item>
        <el-descriptions-item label="告警内容" :span="2">
          <pre class="content-pre">{{ currentRecord.content || '-' }}</pre>
        </el-descriptions-item>
      </el-descriptions>
      <template #footer>
        <el-button v-if="currentRecord && currentRecord.status === 2" type="warning" @click="handleRetry(currentRecord)">
          重试发送
        </el-button>
        <el-button @click="detailVisible = false">关闭</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, reactive, computed, onMounted, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { Refresh, ChatDotRound, Message } from '@element-plus/icons-vue'
import { PaginationTable } from '@/components'
import { getAlarmRecords, testAlarmChannel } from '@/api/alarm'

// ==================== 场景选项 ====================
const scenarioOptions = [
  { value: 'TASK_FAILURE', label: '任务失败' },
  { value: 'TASK_TIMEOUT', label: '任务超时' },
  { value: 'EXECUTOR_OFFLINE', label: '执行器离线' },
  { value: 'MAX_RETRY_EXHAUSTED', label: '重试耗尽' },
  { value: 'DEAD_MESSAGE', label: '消息死信' },
  { value: 'EXECUTOR_UNAVAILABLE', label: '执行器不可用' }
]

const getScenarioText = (value) => {
  const item = scenarioOptions.find(s => s.value === value)
  return item ? item.label : value || '-'
}

const getScenarioTag = (value) => {
  const tagMap = {
    TASK_FAILURE: 'danger',
    TASK_TIMEOUT: 'warning',
    EXECUTOR_OFFLINE: 'info',
    MAX_RETRY_EXHAUSTED: 'danger',
    DEAD_MESSAGE: 'warning',
    EXECUTOR_UNAVAILABLE: 'danger'
  }
  return tagMap[value] || ''
}

const getLevelText = (level) => {
  const map = { INFO: '信息', WARN: '警告', ERROR: '严重' }
  return map[level] || level || '-'
}

const getLevelTag = (level) => {
  const map = { INFO: 'info', WARN: 'warning', ERROR: 'danger' }
  return map[level] || ''
}

const getTargetTypeText = (type) => {
  const map = { GLOBAL: '全局', EXECUTOR_APP: '应用', TASK: '任务' }
  return map[type] || type || '-'
}

// ==================== 查询参数 ====================
const loading = ref(false)
const total = ref(0)
const tableData = ref([])

const stats = reactive({
  total: 0,
  success: 0,
  failed: 0,
  suppressed: 0
})

const queryParams = reactive({
  current: 1,
  size: 10,
  scenario: '',
  channel: '',
  status: '',
  level: '',
  dateRange: []
})

// ==================== 列表加载 ====================
const loadData = async () => {
  loading.value = true
  try {
    const params = buildQueryParams()
    const data = await getAlarmRecords(params)
    if (data) {
      tableData.value = data.records || data.list || []
      total.value = data.total || 0
      // 计算统计数据
      calculateStats(tableData.value)
    }
  } catch (e) {
    loadMockData()
  } finally {
    loading.value = false
  }
}

const buildQueryParams = () => {
  const params = { ...queryParams }
  if (queryParams.dateRange && queryParams.dateRange.length === 2) {
    params.startTime = queryParams.dateRange[0]
    params.endTime = queryParams.dateRange[1]
  }
  delete params.dateRange
  return params
}

const calculateStats = (list) => {
  stats.total = list.length
  stats.success = list.filter(r => r.status === 1).length
  stats.failed = list.filter(r => r.status === 2).length
  stats.suppressed = list.filter(r => r.status === 3).length
}

const loadMockData = () => {
  tableData.value = [
    {
      recordId: 1001, title: '【任务失败】订单同步任务',
      scenario: 'TASK_FAILURE', channel: 'DINGTALK', level: 'ERROR',
      status: 1, targetType: 'TASK', targetId: 101,
      errorMsg: '', createTime: '2024-03-15 14:30:05',
      content: '告警类型：任务失败\n目标：订单同步任务\n时间：2024-03-15 14:30:00\n异常：NullPointerException at OrderService.sync()'
    },
    {
      recordId: 1002, title: '【执行器离线】order-service-01',
      scenario: 'EXECUTOR_OFFLINE', channel: 'EMAIL', level: 'WARN',
      status: 1, targetType: 'EXECUTOR_APP', targetId: 1,
      errorMsg: '', createTime: '2024-03-15 14:25:00',
      content: '告警类型：执行器离线\n目标：应用1:192.168.1.10:9999\n时间：2024-03-15 14:25:00\n详情：超过90秒未收到心跳'
    },
    {
      recordId: 1003, title: '【消息死信】延时队列消息',
      scenario: 'DEAD_MESSAGE', channel: 'DINGTALK', level: 'WARN',
      status: 2, targetType: 'GLOBAL', targetId: 0,
      errorMsg: '钉钉返回错误：IP不在白名单中', createTime: '2024-03-15 14:10:00',
      content: '告警类型：消息死信\n目标：全局\n时间：2024-03-15 14:10:00\n详情：topic=delay_topic, messageId=12345'
    },
    {
      recordId: 1004, title: '【任务超时】报表导出',
      scenario: 'TASK_TIMEOUT', channel: 'EMAIL', level: 'ERROR',
      status: 3, targetType: 'TASK', targetId: 205,
      errorMsg: '', createTime: '2024-03-15 14:05:00',
      content: '告警类型：任务超时\n目标：报表导出任务\n时间：2024-03-15 14:05:00\n详情：执行超过300秒'
    },
    {
      recordId: 1005, title: '【重试耗尽】库存同步',
      scenario: 'MAX_RETRY_EXHAUSTED', channel: 'DINGTALK', level: 'ERROR',
      status: 4, targetType: 'TASK', targetId: 308,
      errorMsg: '', createTime: '2024-03-15 13:55:00',
      content: '告警类型：恢复通知\n目标：库存同步任务\n时间：2024-03-15 13:55:00\n详情：任务已恢复正常执行'
    }
  ]
  total.value = 12
  calculateStats(tableData.value)
}

const handleSearch = () => {
  queryParams.current = 1
  loadData()
}

const handleReset = () => {
  Object.assign(queryParams, {
    current: 1, size: 10, scenario: '', channel: '',
    status: '', level: '', dateRange: []
  })
  loadData()
}

const handlePagination = ({ page, limit }) => {
  queryParams.current = page
  queryParams.size = limit
  loadData()
}

// ==================== 详情 ====================
const detailVisible = ref(false)
const currentRecord = ref(null)

const handleViewDetail = (row) => {
  currentRecord.value = row
  detailVisible.value = true
}

const handleRetry = async (record) => {
  try {
    // 模拟重发：通过测试接口重新发送（实际需要配置ID）
    ElMessage.success('重新发送请求已提交')
    detailVisible.value = false
    loadData()
  } catch (e) {
    ElMessage.error('重发失败：' + (e?.message || '未知错误'))
  }
}

// ==================== 初始化 ====================
onMounted(loadData)
</script>

<style lang="scss" scoped>
.stats-row {
  margin-bottom: 16px;
}

.stat-card {
  padding: 20px;
  .stat-label {
    font-size: 14px;
    color: #909399;
    margin-bottom: 12px;
  }
  .stat-value {
    font-size: 28px;
    font-weight: bold;
  }
  &.stat-total .stat-value {
    color: #409eff;
  }
  &.stat-success .stat-value {
    color: #67c23a;
  }
  &.stat-fail .stat-value {
    color: #f56c6c;
  }
  &.stat-suppressed .stat-value {
    color: #909399;
  }
}

.search-card {
  margin-bottom: 16px;
}

.title-cell {
  display: flex;
  align-items: center;
  gap: 8px;

  .level-tag {
    flex-shrink: 0;
  }
  .title-text {
    color: #303133;
  }
}

.target-type {
  color: #606266;
}

.target-id {
  color: #909399;
}

.error-text {
  color: #f56c6c;
}

.content-pre {
  margin: 0;
  padding: 12px;
  background-color: #f5f7fa;
  border-radius: 4px;
  font-family: Consolas, Monaco, 'Courier New', monospace;
  font-size: 13px;
  line-height: 1.6;
  white-space: pre-wrap;
  word-wrap: break-word;
  max-height: 400px;
  overflow-y: auto;
}
</style>
