<template>
  <div class="task-container">
    <!-- 搜索栏 -->
    <el-card shadow="never" class="search-card">
      <el-form :model="queryParams" inline>
        <el-form-item label="任务名称">
          <el-input v-model="queryParams.taskName" placeholder="请输入任务名称" clearable />
        </el-form-item>
        <el-form-item label="任务类型">
          <el-select v-model="queryParams.taskType" placeholder="请选择" clearable style="width: 160px">
            <el-option label="定时任务" value="CRON" />
            <el-option label="固定频率" value="FIXED_RATE" />
            <el-option label="延时任务" value="DELAY" />
          </el-select>
        </el-form-item>
        <el-form-item label="执行器">
          <el-select v-model="queryParams.executorAppId" placeholder="请选择" clearable style="width: 180px">
            <el-option v-for="app in executorList" :key="app.appId" :label="app.appName" :value="app.appId" />
          </el-select>
        </el-form-item>
        <el-form-item label="状态">
          <el-select v-model="queryParams.status" placeholder="请选择" clearable style="width: 140px">
            <el-option label="停止" :value="0" />
            <el-option label="运行中" :value="1" />
          </el-select>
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
          <el-button type="primary" @click="handleAdd">
            <el-icon><Plus /></el-icon>新增任务
          </el-button>
        </div>
      </template>

      <!-- 表格 -->
      <PaginationTable
        :table-data="tableData"
        :loading="loading"
        :total="total"
        :page="queryParams.current"
        :limit="queryParams.size"
        :operation-width="280"
        show-index
        @pagination="handlePagination"
      >
        <el-table-column prop="taskId" label="任务ID" width="100" />
        <el-table-column prop="taskName" label="任务名称" min-width="150" show-overflow-tooltip />
        <el-table-column prop="executorHandler" label="执行器Handler" width="150" show-overflow-tooltip>
          <template #default="{ row }">
            <el-tag v-if="row.executorHandler" type="warning" size="small">{{ row.executorHandler }}</el-tag>
            <span v-else>-</span>
          </template>
        </el-table-column>
        <el-table-column prop="taskType" label="任务类型" width="100">
          <template #default="{ row }">
            <el-tag :type="getTaskTypeTag(row.taskType)">{{ getTaskTypeText(row.taskType) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="Cron/频率" width="150" show-overflow-tooltip>
          <template #default="{ row }">
            <span v-if="row.taskType === 'CRON'">{{ row.cronExpression || '-' }}</span>
            <span v-else-if="row.taskType === 'FIXED_RATE'">{{ row.retryInterval }}秒</span>
            <span v-else>-</span>
          </template>
        </el-table-column>
        <el-table-column prop="executorAppId" label="执行器" width="120">
          <template #default="{ row }">
            {{ getExecutorName(row.executorAppId) }}
          </template>
        </el-table-column>
        <el-table-column prop="routeStrategy" label="路由策略" width="120">
          <template #default="{ row }">
            <el-tag :type="getRouteStrategyTag(row.routeStrategy)">
              {{ getRouteStrategyText(row.routeStrategy) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="status" label="状态" width="80">
          <template #default="{ row }">
            <el-tag :type="row.status === 1 ? 'success' : 'info'">
              {{ row.status === 1 ? '运行中' : '停止' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="createTime" label="创建时间" width="170" />
        <template #operation="{ row }">
          <el-button type="primary" link @click="handleEdit(row)">编辑</el-button>
          <el-button
            :type="row.status === 1 ? 'warning' : 'success'"
            link
            @click="handleToggleStatus(row)"
          >
            {{ row.status === 1 ? '停止' : '启动' }}
          </el-button>
          <el-button type="success" link @click="handleExecute(row)">执行</el-button>
          <el-button type="info" link @click="handleViewLog(row)">日志</el-button>
          <el-button type="danger" link @click="handleDelete(row)">删除</el-button>
        </template>
      </PaginationTable>
    </el-card>

    <!-- 新增/编辑弹窗 -->
    <FormDialog
      v-model="dialogVisible"
      :title="dialogTitle"
      :form-data="formData"
      :rules="formRules"
      :submit-loading="submitLoading"
      label-width="auto"
      width="700px"
      @submit="handleSubmit"
    >
      <el-form-item label="任务名称" prop="taskName">
        <el-input v-model="formData.taskName" placeholder="请输入任务名称" maxlength="100" show-word-limit />
      </el-form-item>

      <el-form-item label="任务类型" prop="taskType">
        <el-select v-model="formData.taskType" placeholder="请选择任务类型" style="width: 100%">
          <el-option label="定时任务 (Cron表达式)" value="CRON" />
          <el-option label="固定频率 (每隔N秒)" value="FIXED_RATE" />
          <el-option label="延时任务 (执行一次)" value="DELAY" />
        </el-select>
      </el-form-item>

      <el-form-item v-if="formData.taskType === 'CRON'" label="Cron表达式" prop="cronExpression">
        <el-input v-model="formData.cronExpression" placeholder="如：0 0/30 * * * ?" @blur="handleCronValidate">
          <template #append>
            <el-button :icon="Refresh" @click="handleCronValidate" />
          </template>
        </el-input>
        <div class="cron-help">
          <span>格式：秒 分 时 日 月 周</span>
          <el-tag v-if="cronValid" type="success" size="small">✓ 合法</el-tag>
          <el-tag v-else-if="cronValid === false" type="danger" size="small">✗ 非法</el-tag>
        </div>
        <div v-if="nextExecTime" class="cron-next">
          下次执行时间：<span>{{ nextExecTime }}</span>
        </div>
      </el-form-item>

      <el-form-item v-if="formData.taskType === 'FIXED_RATE'" label="执行间隔(秒)" prop="retryInterval">
        <el-input-number v-model="formData.retryInterval" :min="1" :max="86400" style="width: 100%" />
      </el-form-item>

      <el-form-item label="执行器" prop="executorAppId">
        <el-select v-model="formData.executorAppId" placeholder="请选择执行器应用" style="width: 100%" @change="handleExecutorChange">
          <el-option v-for="app in executorList" :key="app.appId" :label="app.appName" :value="app.appId" />
        </el-select>
      </el-form-item>

      <el-form-item label="执行器Handler" prop="executorHandler">
        <el-select
          v-model="formData.executorHandler"
          placeholder="请先选择执行器，再选择Handler"
          filterable
          allow-create
          :loading="jobListLoading"
          :disabled="!formData.executorAppId"
          style="width: 100%"
        >
          <el-option v-for="job in executorJobList" :key="job" :label="job" :value="job" />
        </el-select>
        <div class="form-tip">执行器上 @SparrowJob 注册的任务标识（支持手动输入）</div>
      </el-form-item>

      <el-form-item label="路由策略" prop="routeStrategy">
        <el-select v-model="formData.routeStrategy" placeholder="请选择执行模式" style="width: 100%">
          <el-option-group label="单节点模式">
            <el-option label="第一个节点" value="FIRST" />
            <el-option label="轮询" value="ROUND_ROBIN" />
            <el-option label="随机" value="RANDOM" />
            <el-option label="一致性哈希" value="CONSISTENT_HASH" />
            <el-option label="故障转移" value="FAILOVER" />
            <el-option label="忙碌转移" value="LEAST_BUSY" />
          </el-option-group>
          <el-option-group label="广播模式">
            <el-option label="广播（所有节点执行）" value="BROADCAST" />
          </el-option-group>
          <el-option-group label="分片模式">
            <el-option label="分片（按节点分配）" value="SHARDING" />
          </el-option-group>
        </el-select>
      </el-form-item>

      <template v-if="formData.routeStrategy === 'SHARDING'">
        <el-form-item label="分片数量" prop="shardCount">
          <el-input-number v-model="formData.shardCount" :min="0" :max="1000" style="width: 100%" />
          <div class="form-tip">0表示自动根据在线节点数分配</div>
        </el-form-item>
        <el-form-item label="权重分配">
          <el-switch v-model="formData.weightSharding" />
          <span class="switch-label">开启后按节点权重分配分片数量</span>
        </el-form-item>
      </template>

      <el-form-item label="阻塞策略" prop="blockStrategy">
        <el-select v-model="formData.blockStrategy" placeholder="请选择阻塞策略" style="width: 100%">
          <el-option label="丢弃" value="DISCARD" />
          <el-option label="执行" value="EXECUTE" />
          <el-option label="覆盖" value="OVERWRITE" />
        </el-select>
      </el-form-item>

      <el-form-item label="重试次数" prop="retryCount">
        <el-input-number v-model="formData.retryCount" :min="0" :max="10" style="width: 100%" />
        <div class="form-tip">执行失败后的重试次数</div>
      </el-form-item>

      <el-form-item label="超时时间(秒)" prop="timeoutSeconds">
        <el-input-number v-model="formData.timeoutSeconds" :min="1" :max="3600" style="width: 100%" />
      </el-form-item>

      <el-form-item label="任务参数" prop="taskParam">
        <el-input
          v-model="formData.taskParam"
          type="textarea"
          :rows="3"
          placeholder="JSON格式的任务参数，如：{&quot;key&quot;: &quot;value&quot;}"
        />
      </el-form-item>

      <el-form-item label="备注" prop="remark">
        <el-input v-model="formData.remark" type="textarea" :rows="2" placeholder="请输入备注" maxlength="200" show-word-limit />
      </el-form-item>
    </FormDialog>

    <!-- 确认执行弹窗 -->
    <el-dialog v-model="executeDialogVisible" title="手动执行任务" width="400px" :close-on-click-modal="false">
      <el-form label-position="top">
        <el-form-item label="任务名称">
          <span>{{ currentTask?.taskName }}</span>
        </el-form-item>
        <el-form-item label="是否立即执行">
          <el-alert type="warning" :closable="false" show-icon>
            <p>手动执行将立即触发任务调度，请确认是否继续？</p>
          </el-alert>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="executeDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="executeLoading" @click="confirmExecute">确认执行</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, reactive, computed, onMounted, markRaw } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Refresh } from '@element-plus/icons-vue'
import { PaginationTable, FormDialog } from '@/components'
import {
  getTaskList,
  createTask,
  updateTask,
  deleteTask,
  startTask,
  stopTask,
  executeTask,
  getExecutorList,
  getExecutorJobs,
  validateCron,
  getCronNextTime
} from '@/api/task'

// ==================== 基础数据 ====================
const loading = ref(false)
const total = ref(0)
const tableData = ref([])
const executorList = ref([])
const executorJobList = ref([])
const jobListLoading = ref(false)

// ==================== 搜索参数 ====================
const queryParams = reactive({
  current: 1,
  size: 10,
  taskName: '',
  taskType: '',
  executorAppId: null,
  status: ''
})

// ==================== 弹窗状态 ====================
const dialogVisible = ref(false)
const submitLoading = ref(false)
const executeDialogVisible = ref(false)
const executeLoading = ref(false)
const currentTask = ref(null)

// Cron校验状态
const cronValid = ref(null)
const nextExecTime = ref('')

const dialogTitle = computed(() => formData.taskId ? '编辑任务' : '新增任务')

// ==================== 表单数据 ====================
const formData = reactive({
  taskId: null,
  taskName: '',
  taskType: 'CRON',
  cronExpression: '',
  executorAppId: null,
  executorHandler: '',
  routeStrategy: 'FIRST',
  blockStrategy: 'DISCARD',
  retryCount: 0,
  retryInterval: 0,
  timeoutSeconds: 60,
  taskParam: '',
  remark: '',
  shardCount: 0,
  weightSharding: false
})

// ==================== 表单规则 ====================
const formRules = {
  taskName: [{ required: true, message: '请输入任务名称', trigger: 'blur' }],
  taskType: [{ required: true, message: '请选择任务类型', trigger: 'change' }],
  cronExpression: [{ required: true, message: '请输入Cron表达式', trigger: 'blur' }],
  executorAppId: [{ required: true, message: '请选择执行器', trigger: 'change' }],
  executorHandler: [{ required: true, message: '请选择执行器Handler', trigger: 'change' }],
  routeStrategy: [{ required: true, message: '请选择路由策略', trigger: 'change' }]
}

// ==================== 工具函数 ====================

// 获取任务类型标签
const getTaskTypeTag = (type) => {
  const tags = { CRON: 'primary', FIXED_RATE: 'success', DELAY: 'warning' }
  return tags[type] || 'info'
}

// 获取任务类型文本
const getTaskTypeText = (type) => {
  const texts = { CRON: '定时任务', FIXED_RATE: '固定频率', DELAY: '延时任务' }
  return texts[type] || '未知'
}

// 获取路由策略标签
const getRouteStrategyTag = (strategy) => {
  const tags = {
    FIRST: 'info', ROUND_ROBIN: 'info', RANDOM: 'info',
    CONSISTENT: 'info', CONSISTENT_HASH: 'info',
    FAILOVER: 'info', LEAST_BUSY: 'info',
    BROADCAST: 'warning', SHARDING: 'success'
  }
  return tags[strategy] || 'info'
}

// 获取路由策略文本
const getRouteStrategyText = (strategy) => {
  const texts = {
    FIRST: '第一个', ROUND_ROBIN: '轮询', RANDOM: '随机',
    CONSISTENT: '一致性HASH', CONSISTENT_HASH: '一致性哈希',
    FAILOVER: '故障转移', LEAST_BUSY: '忙碌转移',
    BROADCAST: '广播', SHARDING: '分片'
  }
  return texts[strategy] || '未知'
}

// 获取执行器名称
const getExecutorName = (appId) => {
  const app = executorList.value.find(item => item.appId === appId)
  return app ? app.appName : '-'
}

// ==================== Cron校验 ====================
const handleCronValidate = async () => {
  if (!formData.cronExpression) {
    cronValid.value = null
    nextExecTime.value = ''
    return
  }

  try {
    const result = await validateCron(formData.cronExpression)
    cronValid.value = result.valid
    
    if (result.valid) {
      const nextTime = await getCronNextTime(formData.cronExpression)
      nextExecTime.value = nextTime.nextTime || ''
    } else {
      nextExecTime.value = ''
    }
  } catch (e) {
    // 离线时前端简单校验
    cronValid.value = simpleCronValidate(formData.cronExpression)
    nextExecTime.value = cronValid.value ? '（请在后端查看详细时间）' : ''
  }
}

// 简单的Cron格式校验
const simpleCronValidate = (cron) => {
  if (!cron) return false
  const parts = cron.trim().split(/\s+/)
  return parts.length >= 5 && parts.length <= 6
}

// ==================== 数据加载 ====================
const loadData = async () => {
  loading.value = true
  try {
    const data = await getTaskList(queryParams)
    if (data) {
      tableData.value = data.records || data.list || []
      total.value = data.total || 0
    }
  } catch (e) {
    // 离线状态使用模拟数据
    loadMockData()
  } finally {
    loading.value = false
  }
}

// 加载执行器列表
const loadExecutorList = async () => {
  try {
    const data = await getExecutorList()
    executorList.value = data || []
  } catch (e) {
    // 离线状态使用模拟数据
    executorList.value = [
      { appId: 1, appName: '订单服务' },
      { appId: 2, appName: '用户服务' },
      { appId: 3, appName: '通知服务' }
    ]
  }
}

// 模拟数据
const loadMockData = () => {
  tableData.value = [
    { 
      taskId: 1, taskName: '数据同步任务', taskType: 'CRON', 
      cronExpression: '0 0/30 * * * ?', executorAppId: 1,
      routeStrategy: 'FIRST', blockStrategy: 'DISCARD',
      retryCount: 3, timeoutSeconds: 60, status: 1,
      createTime: '2024-03-15 10:00:00'
    },
    { 
      taskId: 2, taskName: '缓存刷新任务', taskType: 'CRON', 
      cronExpression: '0 */5 * * * ?', executorAppId: 2,
      routeStrategy: 'BROADCAST', blockStrategy: 'EXECUTE',
      retryCount: 0, timeoutSeconds: 30, status: 1,
      createTime: '2024-03-14 15:30:00'
    },
    { 
      taskId: 3, taskName: '报表生成任务', taskType: 'FIXED_RATE', 
      executorAppId: 3, retryInterval: 3600,
      routeStrategy: 'SHARDING', shardCount: 8, weightSharding: true,
      blockStrategy: 'OVERWRITE', retryCount: 2, timeoutSeconds: 120,
      status: 0, createTime: '2024-03-13 08:00:00'
    }
  ]
  total.value = 3
}

// ==================== 事件处理 ====================

const handleSearch = () => {
  queryParams.current = 1
  loadData()
}

const handleReset = () => {
  Object.assign(queryParams, {
    current: 1, size: 10, taskName: '', taskType: '',
    executorAppId: null, status: ''
  })
  loadData()
}

const handlePagination = ({ page, limit }) => {
  queryParams.current = page
  queryParams.size = limit
  loadData()
}

// 加载执行器应用的 Job 列表（供执行器Handler下拉选择）
const loadExecutorJobs = async (appId) => {
  if (!appId) {
    executorJobList.value = []
    return
  }
  jobListLoading.value = true
  try {
    const data = await getExecutorJobs(appId)
    executorJobList.value = data || []
  } catch (e) {
    executorJobList.value = []
  } finally {
    jobListLoading.value = false
  }
}

// 执行器选择变化时，重新拉取 Job 列表并清空已选 Handler
const handleExecutorChange = () => {
  formData.executorHandler = ''
  loadExecutorJobs(formData.executorAppId)
}

// 新增
const handleAdd = () => {
  Object.assign(formData, {
    taskId: null, taskName: '', taskType: 'CRON',
    cronExpression: '', executorAppId: null, executorHandler: '',
    routeStrategy: 'FIRST', blockStrategy: 'DISCARD',
    retryCount: 0, retryInterval: 0, timeoutSeconds: 60,
    taskParam: '', remark: '',
    shardCount: 0, weightSharding: false
  })
  executorJobList.value = []
  cronValid.value = null
  nextExecTime.value = ''
  dialogVisible.value = true
}

// 编辑
const handleEdit = (row) => {
  Object.assign(formData, {
    taskId: row.taskId,
    taskName: row.taskName,
    taskType: row.taskType,
    cronExpression: row.cronExpression || '',
    executorAppId: row.executorAppId,
    executorHandler: row.executorHandler || '',
    routeStrategy: row.routeStrategy || 'FIRST',
    blockStrategy: row.blockStrategy || 'DISCARD',
    retryCount: row.retryCount || 0,
    retryInterval: row.retryInterval || 0,
    timeoutSeconds: row.timeoutSeconds || 60,
    taskParam: row.taskParam || '',
    remark: row.remark || '',
    shardCount: row.shardCount || 0,
    weightSharding: row.weightSharding || false
  })
  // 编辑时拉取该执行器的 jobName 列表，用于下拉展示
  if (row.executorAppId) {
    loadExecutorJobs(row.executorAppId)
  }
  cronValid.value = null
  nextExecTime.value = ''
  dialogVisible.value = true
}

// 提交
const handleSubmit = async () => {
  submitLoading.value = true
  try {
    if (formData.taskId) {
      await updateTask(formData.taskId, formData)
      ElMessage.success('更新成功')
    } else {
      await createTask(formData)
      ElMessage.success('创建成功')
    }
    dialogVisible.value = false
    loadData()
  } catch (e) {
    // 错误已在拦截器处理
  } finally {
    submitLoading.value = false
  }
}

// 切换状态
const handleToggleStatus = (row) => {
  const isRunning = row.status === 1
  const action = isRunning ? '停止' : '启动'
  const api = isRunning ? stopTask : startTask
  
  ElMessageBox.confirm(`确定要${action}任务"${row.taskName}"吗？`, '提示', {
    type: 'warning',
    confirmButtonText: `确认${action}`,
    cancelButtonText: '取消'
  }).then(async () => {
    try {
      await api(row.taskId)
      ElMessage.success(`${action}成功`)
      loadData()
    } catch (e) {
      // 错误已在拦截器处理
    }
  }).catch(() => {})
}

// 手动执行
const handleExecute = (row) => {
  currentTask.value = row
  executeDialogVisible.value = true
}

const confirmExecute = async () => {
  executeLoading.value = true
  try {
    await executeTask(currentTask.value.taskId)
    ElMessage.success('任务已触发执行')
    executeDialogVisible.value = false
  } catch (e) {
    // 错误已在拦截器处理
  } finally {
    executeLoading.value = false
  }
}

// 查看日志
const handleViewLog = (row) => {
  window.open('/task/log', '_blank')
}

// 删除
const handleDelete = (row) => {
  ElMessageBox.confirm(`确定要删除任务"${row.taskName}"吗？此操作不可恢复。`, '删除确认', {
    type: 'error',
    confirmButtonText: '确认删除',
    cancelButtonText: '取消'
  }).then(async () => {
    try {
      await deleteTask(row.taskId)
      ElMessage.success('删除成功')
      loadData()
    } catch (e) {
      // 错误已在拦截器处理
    }
  }).catch(() => {})
}

// ==================== 初始化 ====================
onMounted(() => {
  loadExecutorList()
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
}

.form-tip {
  font-size: 12px;
  color: #909399;
  margin-top: 4px;
  line-height: 1.4;
}

.switch-label {
  margin-left: 10px;
  font-size: 12px;
  color: #909399;
}

.cron-help {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 4px;
  font-size: 12px;
  color: #909399;
}

.cron-next {
  margin-top: 4px;
  font-size: 12px;
  color: #409eff;
  
  span {
    font-weight: 500;
  }
}
</style>
