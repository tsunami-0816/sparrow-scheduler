<template>
  <div class="delay-message-container">
    <!-- 搜索栏 -->
    <el-card shadow="never" class="search-card">
      <el-form :model="queryParams" inline>
        <el-form-item label="Topic">
          <el-input v-model="queryParams.topic" placeholder="请输入Topic" clearable style="width: 180px" />
        </el-form-item>
        <el-form-item label="业务ID">
          <el-input v-model="queryParams.bizId" placeholder="请输入业务ID" clearable style="width: 180px" />
        </el-form-item>
        <el-form-item label="状态">
          <el-select v-model="queryParams.status" placeholder="请选择状态" clearable style="width: 140px">
            <el-option label="待触发" :value="0" />
            <el-option label="处理中" :value="1" />
            <el-option label="成功" :value="2" />
            <el-option label="失败" :value="3" />
            <el-option label="已取消" :value="-1" />
          </el-select>
        </el-form-item>
        <el-form-item label="创建时间">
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
          <el-button type="primary" @click="handleSearch">
            <el-icon><Search /></el-icon>搜索
          </el-button>
          <el-button @click="handleReset">
            <el-icon><Refresh /></el-icon>重置
          </el-button>
        </el-form-item>
      </el-form>
    </el-card>

    <!-- 表格 -->
    <el-card shadow="never" class="table-card">
      <template #header>
        <div class="table-header">
          <span class="table-title">延时消息列表</span>
          <el-button type="primary" @click="handleDeliver">
            <el-icon><Plus /></el-icon>投递测试
          </el-button>
        </div>
      </template>

      <PaginationTable
        :table-data="tableData"
        :loading="loading"
        :total="total"
        :page="queryParams.current"
        :limit="queryParams.size"
        show-index
        @pagination="handlePagination"
      >
        <el-table-column prop="msgId" label="消息ID" width="120" />
        <el-table-column prop="topic" label="Topic" min-width="140" show-overflow-tooltip />
        <el-table-column prop="bizId" label="业务ID" width="150" show-overflow-tooltip />
        <el-table-column label="延时时长" width="120">
          <template #default="{ row }">
            {{ formatDelay(row.delayMs) }}
          </template>
        </el-table-column>
        <el-table-column prop="expectTriggerTime" label="预期触发时间" width="180" />
        <el-table-column label="状态" width="100">
          <template #default="{ row }">
            <el-tag :type="getStatusType(row.status)" effect="light">
              {{ getStatusText(row.status) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="retryCount" label="重试次数" width="90">
          <template #default="{ row }">
            <span>{{ row.retryCount || 0 }}/{{ row.maxRetry || 3 }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="createTime" label="创建时间" width="180" />
        <template #operation="{ row }">
          <el-button type="primary" link @click="handleDetail(row)">详情</el-button>
          <el-button
            type="warning"
            link
            :disabled="row.status !== 0 && row.status !== 1"
            @click="handleCancel(row)"
          >
            取消
          </el-button>
        </template>
      </PaginationTable>
    </el-card>

    <!-- 投递消息弹窗 -->
    <FormDialog
      v-model="deliverDialogVisible"
      title="投递延时消息"
      :form-data="deliverForm"
      :rules="deliverRules"
      :submit-loading="submitLoading"
      @submit="handleDeliverSubmit"
    >
      <el-form-item label="Topic" prop="topic">
        <el-input v-model="deliverForm.topic" placeholder="请输入消息Topic，如：order.timeout" />
      </el-form-item>
      <el-form-item label="业务ID" prop="bizId">
        <el-input v-model="deliverForm.bizId" placeholder="请输入业务ID，如：ORDER_001" />
      </el-form-item>
      <el-form-item label="消息体" prop="body">
        <el-input
          v-model="deliverForm.body"
          type="textarea"
          :rows="3"
          placeholder="请输入消息体内容（JSON格式）"
        />
      </el-form-item>
      <el-form-item label="延时时长" prop="delayMs">
        <div style="display: flex; align-items: center; gap: 10px; width: 100%;">
          <el-input-number
            v-model="deliverForm.delayMs"
            :min="1"
            :step="1"
            :precision="0"
            style="flex: 1;"
          />
          <el-select v-model="deliverForm.delayUnit" style="width: 100px">
            <el-option label="毫秒" value="ms" />
            <el-option label="秒" value="s" />
            <el-option label="分钟" value="m" />
            <el-option label="小时" value="h" />
          </el-select>
        </div>
      </el-form-item>
      <el-form-item label="回调URL" prop="callbackUrl">
        <el-input v-model="deliverForm.callbackUrl" placeholder="请输入回调URL（可选）" />
      </el-form-item>
      <el-form-item label="最大重试" prop="maxRetry">
        <el-input-number v-model="deliverForm.maxRetry" :min="0" :max="10" />
      </el-form-item>
    </FormDialog>

    <!-- 消息详情弹窗 -->
    <el-dialog v-model="detailDialogVisible" title="消息详情" width="750px">
      <el-descriptions :column="2" border v-if="currentDetail" class="detail-descriptions">
        <el-descriptions-item label="消息ID" :span="2">
          {{ currentDetail.msgId }}
        </el-descriptions-item>
        <el-descriptions-item label="Topic">
          {{ currentDetail.topic }}
        </el-descriptions-item>
        <el-descriptions-item label="业务ID">
          {{ currentDetail.bizId }}
        </el-descriptions-item>
        <el-descriptions-item label="状态">
          <el-tag :type="getStatusType(currentDetail.status)" effect="light">
            {{ getStatusText(currentDetail.status) }}
          </el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="延时时长">
          {{ formatDelay(currentDetail.delayMs) }}
        </el-descriptions-item>
        <el-descriptions-item label="重试次数">
          {{ currentDetail.retryCount || 0 }}/{{ currentDetail.maxRetry || 3 }}
        </el-descriptions-item>
        <el-descriptions-item label="预期触发时间">
          {{ currentDetail.expectTriggerTime || '-' }}
        </el-descriptions-item>
        <el-descriptions-item label="实际触发时间">
          {{ currentDetail.actualTriggerTime || '-' }}
        </el-descriptions-item>
        <el-descriptions-item label="回调URL" :span="2">
          <span class="break-all">{{ currentDetail.callbackUrl || '-' }}</span>
        </el-descriptions-item>
        <el-descriptions-item label="消息体" :span="2">
          <pre class="body-pre">{{ currentDetail.body || '-' }}</pre>
        </el-descriptions-item>
        <el-descriptions-item label="创建时间">
          {{ currentDetail.createTime || '-' }}
        </el-descriptions-item>
        <el-descriptions-item label="更新时间">
          {{ currentDetail.updateTime || '-' }}
        </el-descriptions-item>
      </el-descriptions>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, reactive, onMounted, onUnmounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Search, Refresh, Plus } from '@element-plus/icons-vue'
import { PaginationTable, FormDialog } from '@/components'
import { getDelayMessageList, getDelayMessageDetail, cancelDelayMessage, deliverMessage } from '@/api/message'

const loading = ref(false)
const total = ref(0)
const tableData = ref([])
const dateRange = ref([])

const queryParams = reactive({
  current: 1,
  size: 10,
  topic: '',
  bizId: '',
  status: null,
  startTime: '',
  endTime: ''
})

// 投递弹窗
const deliverDialogVisible = ref(false)
const submitLoading = ref(false)
const deliverForm = reactive({
  topic: '',
  bizId: '',
  body: '',
  delayMs: 10,
  delayUnit: 's',
  callbackUrl: '',
  maxRetry: 3
})
const deliverRules = {
  topic: [{ required: true, message: '请输入Topic', trigger: 'blur' }],
  bizId: [{ required: true, message: '请输入业务ID', trigger: 'blur' }],
  body: [{ required: true, message: '请输入消息体', trigger: 'blur' }],
  delayMs: [{ required: true, message: '请输入延时时长', trigger: 'blur' }]
}

// 详情弹窗
const detailDialogVisible = ref(false)
const currentDetail = ref(null)

// 状态标签配置
const statusConfig = {
  '-1': { text: '已取消', type: 'info' },
  0: { text: '待触发', type: 'info' },
  1: { text: '处理中', type: 'warning' },
  2: { text: '成功', type: 'success' },
  3: { text: '失败', type: 'danger' }
}

const getStatusText = (status) => statusConfig[status]?.text || '未知'
const getStatusType = (status) => statusConfig[status]?.type || 'info'

// 格式化延时时间
const formatDelay = (ms) => {
  if (!ms) return '-'
  if (ms < 1000) return `${ms}ms`
  if (ms < 60000) return `${(ms / 1000).toFixed(1)}s`
  if (ms < 3600000) return `${(ms / 60000).toFixed(1)}m`
  return `${(ms / 3600000).toFixed(1)}h`
}

// 加载数据
const loadData = async () => {
  loading.value = true
  try {
    if (dateRange.value && dateRange.value.length === 2) {
      queryParams.startTime = dateRange.value[0]
      queryParams.endTime = dateRange.value[1]
    } else {
      queryParams.startTime = ''
      queryParams.endTime = ''
    }

    const data = await getDelayMessageList(queryParams)
    tableData.value = data.records || []
    total.value = data.total || 0
  } catch (error) {
    console.error('加载延时消息列表失败:', error)
  } finally {
    loading.value = false
  }
}

// 搜索
const handleSearch = () => {
  queryParams.current = 1
  loadData()
}

// 重置
const handleReset = () => {
  dateRange.value = []
  Object.assign(queryParams, {
    current: 1,
    size: 10,
    topic: '',
    bizId: '',
    status: null,
    startTime: '',
    endTime: ''
  })
  loadData()
}

// 分页变化
const handlePagination = ({ page, limit }) => {
  queryParams.current = page
  queryParams.size = limit
  loadData()
}

// 投递消息
const handleDeliver = () => {
  Object.assign(deliverForm, {
    topic: '',
    bizId: `TEST_${Date.now()}`,
    body: JSON.stringify({ test: true, timestamp: Date.now() }),
    delayMs: 10,
    delayUnit: 's',
    callbackUrl: '',
    maxRetry: 3
  })
  deliverDialogVisible.value = true
}

// 投递提交
const handleDeliverSubmit = async (formData) => {
  submitLoading.value = true
  try {
    // 根据单位转换为毫秒
    let delayMs = formData.delayMs
    if (formData.delayUnit === 's') delayMs *= 1000
    else if (formData.delayUnit === 'm') delayMs *= 60000
    else if (formData.delayUnit === 'h') delayMs *= 3600000

    const payload = {
      topic: formData.topic,
      bizId: formData.bizId,
      body: formData.body,
      delayMs: delayMs,
      callbackUrl: formData.callbackUrl || null,
      maxRetry: formData.maxRetry
    }

    await deliverMessage(payload)
    ElMessage.success('消息投递成功')
    deliverDialogVisible.value = false
    loadData()
  } catch (error) {
    console.error('投递消息失败:', error)
  } finally {
    submitLoading.value = false
  }
}

// 查看详情
const handleDetail = async (row) => {
  try {
    const data = await getDelayMessageDetail(row.msgId)
    currentDetail.value = data
    detailDialogVisible.value = true
  } catch (error) {
    console.error('查询消息详情失败:', error)
  }
}

// 取消消息
const handleCancel = (row) => {
  ElMessageBox.confirm(
    `确定要取消消息「${row.bizId}」吗？取消后不可恢复。`,
    '取消确认',
    {
      confirmButtonText: '确定取消',
      cancelButtonText: '再想想',
      type: 'warning'
    }
  ).then(async () => {
    try {
      await cancelDelayMessage(row.msgId)
      ElMessage.success('消息取消成功')
      loadData()
    } catch (error) {
      console.error('取消消息失败:', error)
    }
  }).catch(() => {})
}

// 自动刷新（5秒轮询，保证待触发消息状态及时更新）
let refreshTimer = null
onMounted(() => {
  loadData()
  refreshTimer = setInterval(() => {
    loadData()
  }, 5000)
})
onUnmounted(() => {
  if (refreshTimer) {
    clearInterval(refreshTimer)
    refreshTimer = null
  }
})
</script>

<style lang="scss" scoped>
.delay-message-container {
  padding: 0;
}

.search-card {
  margin-bottom: 16px;
}

.table-card {
  .table-header {
    display: flex;
    justify-content: space-between;
    align-items: center;
  }

  .table-title {
    font-size: 16px;
    font-weight: 600;
  }
}

.detail-descriptions {
  .break-all {
    word-break: break-all;
  }

  .body-pre {
    white-space: pre-wrap;
    word-break: break-all;
    margin: 0;
    max-height: 200px;
    overflow-y: auto;
  }
}
</style>
