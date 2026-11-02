<template>
  <div class="dead-message-container">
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
            <el-option label="失败" :value="3" />
            <el-option label="已重发" :value="5" />
          </el-select>
        </el-form-item>
        <el-form-item label="死信时间">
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
          <span class="table-title">死信消息列表</span>
          <div class="table-actions">
            <el-button
              type="danger"
              :disabled="!selectedRows.length"
              @click="handleBatchDelete"
            >
              <el-icon><Delete /></el-icon>批量删除
            </el-button>
            <el-button
              type="warning"
              :disabled="!selectedRows.length"
              @click="handleBatchResend"
            >
              <el-icon><RefreshRight /></el-icon>批量重发
            </el-button>
          </div>
        </div>
      </template>

      <PaginationTable
        :table-data="tableData"
        :loading="loading"
        :total="total"
        :page="queryParams.current"
        :limit="queryParams.size"
        selection
        show-index
        @pagination="handlePagination"
        @selection-change="handleSelectionChange"
      >
        <el-table-column prop="msgId" label="消息ID" width="120" />
        <el-table-column prop="topic" label="Topic" min-width="140" show-overflow-tooltip />
        <el-table-column prop="bizId" label="业务ID" width="150" show-overflow-tooltip />
        <el-table-column label="重试次数" width="100">
          <template #default="{ row }">
            <span>{{ row.retryCount || 0 }}/{{ row.maxRetry || 3 }}</span>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="100">
          <template #default="{ row }">
            <el-tag :type="row.status === 5 ? 'success' : 'danger'" effect="light">
              {{ row.status === 5 ? '已重发' : '失败' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="deadReason" label="失败原因" min-width="200" show-overflow-tooltip />
        <el-table-column prop="deadTime" label="死信时间" width="180" />
        <template #operation="{ row }">
          <el-button type="primary" link @click="handleDetail(row)">详情</el-button>
          <el-button
            type="warning"
            link
            :disabled="row.status === 5"
            @click="handleResend(row)"
          >
            重发
          </el-button>
          <el-button type="danger" link @click="handleDelete(row)">删除</el-button>
        </template>
      </PaginationTable>
    </el-card>

    <!-- 消息详情弹窗 -->
    <el-dialog v-model="detailDialogVisible" title="死信消息详情" width="750px">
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
          <el-tag :type="currentDetail.status === 5 ? 'success' : 'danger'" effect="light">
            {{ currentDetail.status === 5 ? '已重发' : '失败' }}
          </el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="重试次数">
          {{ currentDetail.retryCount || 0 }}/{{ currentDetail.maxRetry || 3 }}
        </el-descriptions-item>
        <el-descriptions-item label="延时时长">
          {{ formatDelay(currentDetail.delayMs) }}
        </el-descriptions-item>
        <el-descriptions-item label="预期触发时间">
          {{ currentDetail.expectTriggerTime || '-' }}
        </el-descriptions-item>
        <el-descriptions-item label="实际触发时间">
          {{ currentDetail.actualTriggerTime || '-' }}
        </el-descriptions-item>
        <el-descriptions-item label="死信时间">
          {{ currentDetail.deadTime || '-' }}
        </el-descriptions-item>
        <el-descriptions-item label="回调URL" :span="2">
          <span class="break-all">{{ currentDetail.callbackUrl || '-' }}</span>
        </el-descriptions-item>
        <el-descriptions-item label="失败原因" :span="2">
          <span class="break-all">{{ currentDetail.deadReason || '-' }}</span>
        </el-descriptions-item>
        <el-descriptions-item label="消息体" :span="2">
          <pre class="body-pre">{{ currentDetail.body || '-' }}</pre>
        </el-descriptions-item>
      </el-descriptions>
    </el-dialog>

    <!-- 重发确认弹窗 -->
    <el-dialog v-model="resendDialogVisible" title="重发死信消息" width="500px">
      <el-form :model="resendForm" label-width="120px">
        <el-form-item label="延时方式">
          <el-radio-group v-model="resendForm.delayType">
            <el-radio value="original">使用原延时</el-radio>
            <el-radio value="custom">自定义延时</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item v-if="resendForm.delayType === 'custom'" label="自定义延时">
          <div style="display: flex; align-items: center; gap: 10px; width: 100%;">
            <el-input-number
              v-model="resendForm.delayMs"
              :min="1000"
              :step="1000"
              :precision="0"
              style="flex: 1;"
            />
            <el-select v-model="resendForm.delayUnit" style="width: 100px">
              <el-option label="毫秒" value="ms" />
              <el-option label="秒" value="s" />
              <el-option label="分钟" value="m" />
              <el-option label="小时" value="h" />
            </el-select>
          </div>
        </el-form-item>
        <el-form-item label="重置重试">
          <el-switch v-model="resendForm.resetRetry" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="resendDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="resendLoading" @click="handleResendSubmit">
          确认重发
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, reactive, onMounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Search, Refresh, Delete, RefreshRight } from '@element-plus/icons-vue'
import { PaginationTable } from '@/components'
import {
  getDeadMessageList,
  getDeadMessageDetail,
  resendDeadMessage,
  batchResendDeadMessages,
  deleteDeadMessage,
  batchDeleteDeadMessages
} from '@/api/message'

const loading = ref(false)
const total = ref(0)
const tableData = ref([])
const dateRange = ref([])
const selectedRows = ref([])

const queryParams = reactive({
  current: 1,
  size: 10,
  topic: '',
  bizId: '',
  status: null,
  startTime: '',
  endTime: ''
})

// 详情弹窗
const detailDialogVisible = ref(false)
const currentDetail = ref(null)

// 重发弹窗
const resendDialogVisible = ref(false)
const resendLoading = ref(false)
const resendTarget = ref(null)
const resendForm = reactive({
  delayType: 'original',
  delayMs: 10000,
  delayUnit: 'ms',
  resetRetry: true
})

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

    const data = await getDeadMessageList(queryParams)
    tableData.value = data.records || []
    total.value = data.total || 0
  } catch (error) {
    console.error('加载死信消息列表失败:', error)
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

// 选择变化
const handleSelectionChange = (rows) => {
  selectedRows.value = rows
}

// 查看详情
const handleDetail = async (row) => {
  try {
    const data = await getDeadMessageDetail(row.msgId)
    currentDetail.value = data
    detailDialogVisible.value = true
  } catch (error) {
    console.error('查询死信详情失败:', error)
  }
}

// 重发单条
const handleResend = (row) => {
  resendTarget.value = row
  Object.assign(resendForm, {
    delayType: 'original',
    delayMs: row.delayMs || 10000,
    delayUnit: 'ms',
    resetRetry: true
  })
  resendDialogVisible.value = true
}

// 重发提交
const handleResendSubmit = async () => {
  resendLoading.value = true
  try {
    const payload = {}
    if (resendForm.delayType === 'custom') {
      let delayMs = resendForm.delayMs
      if (resendForm.delayUnit === 's') delayMs *= 1000
      else if (resendForm.delayUnit === 'm') delayMs *= 60000
      else if (resendForm.delayUnit === 'h') delayMs *= 3600000
      payload.delayMs = delayMs
    }
    payload.resetRetryCount = resendForm.resetRetry

    await resendDeadMessage(resendTarget.value.msgId, payload)
    ElMessage.success('重发成功')
    resendDialogVisible.value = false
    loadData()
  } catch (error) {
    console.error('重发死信失败:', error)
  } finally {
    resendLoading.value = false
  }
}

// 批量重发
const handleBatchResend = () => {
  const msgIds = selectedRows.value.map(row => row.msgId)
  ElMessageBox.confirm(
    `确定要批量重选的 ${msgIds.length} 条死信消息吗？`,
    '批量重发确认',
    {
      confirmButtonText: '确认重发',
      cancelButtonText: '取消',
      type: 'warning'
    }
  ).then(async () => {
    try {
      const count = await batchResendDeadMessages(msgIds)
      ElMessage.success(`成功重发 ${count} 条消息`)
      selectedRows.value = []
      loadData()
    } catch (error) {
      console.error('批量重发失败:', error)
    }
  }).catch(() => {})
}

// 删除单条
const handleDelete = (row) => {
  ElMessageBox.confirm(
    `确定要删除消息「${row.bizId}」吗？删除后不可恢复。`,
    '删除确认',
    {
      confirmButtonText: '确定删除',
      cancelButtonText: '再想想',
      type: 'warning'
    }
  ).then(async () => {
    try {
      await deleteDeadMessage(row.msgId)
      ElMessage.success('删除成功')
      loadData()
    } catch (error) {
      console.error('删除死信失败:', error)
    }
  }).catch(() => {})
}

// 批量删除
const handleBatchDelete = () => {
  const msgIds = selectedRows.value.map(row => row.msgId)
  ElMessageBox.confirm(
    `确定要批量删除选中的 ${msgIds.length} 条死信消息吗？删除后不可恢复。`,
    '批量删除确认',
    {
      confirmButtonText: '确认删除',
      cancelButtonText: '取消',
      type: 'warning'
    }
  ).then(async () => {
    try {
      const count = await batchDeleteDeadMessages(msgIds)
      ElMessage.success(`成功删除 ${count} 条消息`)
      selectedRows.value = []
      loadData()
    } catch (error) {
      console.error('批量删除失败:', error)
    }
  }).catch(() => {})
}

onMounted(() => {
  loadData()
})
</script>

<style lang="scss" scoped>
.dead-message-container {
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

  .table-actions {
    display: flex;
    gap: 10px;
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
