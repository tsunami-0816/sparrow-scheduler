<template>
  <div class="executor-container">
    <!-- 搜索栏 -->
    <el-card shadow="never" class="search-card">
      <el-form :model="queryParams" inline>
        <el-form-item label="应用名称">
          <el-input v-model="queryParams.appName" placeholder="请输入应用名称" clearable />
        </el-form-item>
        <el-form-item label="状态">
          <el-select v-model="queryParams.status" placeholder="请选择" clearable style="width: 120px">
            <el-option label="启用" :value="1" />
            <el-option label="禁用" :value="0" />
          </el-select>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" @click="handleSearch">搜索</el-button>
          <el-button @click="handleReset">重置</el-button>
        </el-form-item>
      </el-form>
    </el-card>

    <!-- 应用列表 -->
    <el-card shadow="never" class="table-card">
      <template #header>
        <div class="table-header">
          <el-button type="primary" @click="handleAdd">
            <el-icon><Plus /></el-icon>新增应用
          </el-button>
          <el-button :icon="Refresh" circle @click="loadData" />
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
        <el-table-column prop="appId" label="应用ID" width="100" />
        <el-table-column prop="appName" label="应用名称" min-width="150" show-overflow-tooltip />
        <el-table-column prop="appDesc" label="描述" min-width="200" show-overflow-tooltip>
          <template #default="{ row }">
            {{ row.appDesc || '-' }}
          </template>
        </el-table-column>
        <el-table-column prop="routeStrategy" label="默认路由策略" width="130">
          <template #default="{ row }">
            <el-tag :type="getRouteStrategyTag(row.routeStrategy)">
              {{ getRouteStrategyText(row.routeStrategy) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="在线节点数" width="110" align="center">
          <template #default="{ row }">
            <el-tag :type="getOnlineCountTag(row.onlineNodeCount)" effect="dark">
              {{ row.onlineNodeCount || 0 }} / {{ row.totalNodeCount || 0 }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="status" label="状态" width="80">
          <template #default="{ row }">
            <el-tag :type="row.status === 1 ? 'success' : 'info'">
              {{ row.status === 1 ? '启用' : '禁用' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="createTime" label="创建时间" width="170" />
        <el-table-column label="操作" width="200" fixed="right">
          <template #default="{ row }">
            <el-button type="primary" link @click="handleEdit(row)">编辑</el-button>
            <el-button type="success" link @click="handleViewNodes(row)">查看节点</el-button>
            <el-button type="danger" link @click="handleDelete(row)">删除</el-button>
          </template>
        </el-table-column>
      </PaginationTable>
    </el-card>

    <!-- 新增/编辑应用弹窗 -->
    <el-dialog
      v-model="dialogVisible"
      :title="dialogTitle"
      width="500px"
      :close-on-click-modal="false"
    >
      <el-form ref="appFormRef" :model="appForm" :rules="appRules" label-width="100px">
        <el-form-item label="应用名称" prop="appName">
          <el-input v-model="appForm.appName" placeholder="请输入应用名称" />
        </el-form-item>
        <el-form-item label="应用描述" prop="appDesc">
          <el-input v-model="appForm.appDesc" type="textarea" :rows="2" placeholder="请输入应用描述" />
        </el-form-item>
        <el-form-item label="路由策略" prop="routeStrategy">
          <el-select v-model="appForm.routeStrategy" placeholder="请选择路由策略" style="width: 100%">
            <el-option
              v-for="item in routeStrategyOptions"
              :key="item.value"
              :label="item.label"
              :value="item.value"
            >
              <span>{{ item.label }}</span>
              <span class="option-desc">{{ item.desc }}</span>
            </el-option>
          </el-select>
        </el-form-item>
        <el-form-item label="状态" prop="status">
          <el-radio-group v-model="appForm.status">
            <el-radio :value="1">启用</el-radio>
            <el-radio :value="0">禁用</el-radio>
          </el-radio-group>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitLoading" @click="handleSubmitApp">确定</el-button>
      </template>
    </el-dialog>

    <!-- 节点详情弹窗 -->
    <el-dialog
      v-model="nodeDialogVisible"
      :title="`节点详情 - ${currentApp?.appName || ''}`"
      width="800px"
      :close-on-click-modal="false"
    >
      <!-- 节点统计 -->
      <el-row :gutter="16" class="node-stats">
        <el-col :span="8">
          <el-statistic title="总节点数" :value="nodeStats.total" />
        </el-col>
        <el-col :span="8">
          <el-statistic title="在线节点" :value="nodeStats.online" />
        </el-col>
        <el-col :span="8">
          <el-statistic title="离线节点" :value="nodeStats.offline" />
        </el-col>
      </el-row>

      <el-divider />

      <!-- 添加节点按钮 -->
      <div class="node-toolbar">
        <el-button type="primary" @click="handleAddNode">
          <el-icon><Plus /></el-icon>添加节点
        </el-button>
        <el-button :icon="Refresh" circle @click="loadNodes" />
      </div>

      <!-- 节点表格 -->
      <el-table :data="nodeData" v-loading="nodeLoading" border style="width: 100%">
        <el-table-column prop="nodeId" label="节点ID" width="80" />
        <el-table-column prop="address" label="节点地址" min-width="180">
          <template #default="{ row }">
            <el-link type="primary" :underline="false">{{ row.address }}</el-link>
          </template>
        </el-table-column>
        <el-table-column prop="weight" label="权重" width="80" align="center">
          <template #default="{ row }">
            <el-tag size="small">{{ row.weight || 1 }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="lastHeartbeat" label="最后心跳时间" width="170">
          <template #default="{ row }">
            <span v-if="row.lastHeartbeat">{{ row.lastHeartbeat }}</span>
            <span v-else class="text-muted">-</span>
          </template>
        </el-table-column>
        <el-table-column prop="status" label="状态" width="80" align="center">
          <template #default="{ row }">
            <el-tag :type="getNodeStatusTag(row.status)" effect="dark">
              {{ getNodeStatusText(row.status) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="200" fixed="right">
          <template #default="{ row }">
            <el-button
              :type="row.status === 1 ? 'danger' : 'success'"
              link
              @click="handleToggleNodeStatus(row)"
            >
              {{ row.status === 1 ? '下线' : '上线' }}
            </el-button>
            <el-button type="warning" link @click="handleEditWeight(row)">改权重</el-button>
            <el-button type="danger" link @click="handleRemoveNode(row)">移除</el-button>
          </template>
        </el-table-column>
      </el-table>

      <template #footer>
        <el-button @click="nodeDialogVisible = false">关闭</el-button>
      </template>
    </el-dialog>

    <!-- 添加节点弹窗 -->
    <el-dialog
      v-model="addNodeDialogVisible"
      title="添加节点"
      width="450px"
      :close-on-click-modal="false"
      append-to-body
    >
      <el-form ref="nodeFormRef" :model="nodeForm" :rules="nodeRules" label-width="80px">
        <el-form-item label="节点地址" prop="address">
          <el-input v-model="nodeForm.address" placeholder="IP:Port，如 192.168.1.100:9999" />
        </el-form-item>
        <el-form-item label="权重" prop="weight">
          <el-input-number v-model="nodeForm.weight" :min="1" :max="100" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="addNodeDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="addNodeLoading" @click="handleSubmitNode">确定</el-button>
      </template>
    </el-dialog>

    <!-- 修改权重弹窗 -->
    <el-dialog
      v-model="weightDialogVisible"
      title="修改节点权重"
      width="400px"
      :close-on-click-modal="false"
      append-to-body
    >
      <el-form label-width="80px">
        <el-form-item label="节点地址">
          <span>{{ currentNode?.address }}</span>
        </el-form-item>
        <el-form-item label="新权重">
          <el-input-number v-model="newWeight" :min="1" :max="100" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="weightDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="updateWeightLoading" @click="handleSubmitWeight">确定</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, reactive, computed } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus, Refresh } from '@element-plus/icons-vue'
import { PaginationTable } from '@/components'
import {
  getExecutorAppList,
  createExecutorApp,
  updateExecutorApp,
  deleteExecutorApp,
  getExecutorNodeList,
  addExecutorNode,
  removeExecutorNode,
  updateExecutorNode
} from '@/api/executor'

// ==================== 路由策略选项 ====================
const routeStrategyOptions = [
  { value: 'ROUND_ROBIN', label: '轮询策略', desc: '按顺序依次选择节点' },
  { value: 'RANDOM', label: '随机策略', desc: '随机选择一个在线节点' },
  { value: 'CONSISTENT_HASH', label: '一致性哈希', desc: '相同任务始终路由到同一节点' },
  { value: 'FAILOVER', label: '故障转移', desc: '依次尝试节点，直到找到可用节点' },
  { value: 'LEAST_BUSY', label: '忙碌转移', desc: '选择排队任务数最少的节点' }
]

const getRouteStrategyText = (strategy) => {
  const item = routeStrategyOptions.find(s => s.value === strategy)
  return item ? item.label : strategy || '-'
}

const getRouteStrategyTag = (strategy) => {
  const tagMap = {
    ROUND_ROBIN: '',
    RANDOM: 'success',
    CONSISTENT_HASH: 'warning',
    FAILOVER: 'danger',
    LEAST_BUSY: 'info'
  }
  return tagMap[strategy] || ''
}

// ==================== 应用列表 ====================
const loading = ref(false)
const total = ref(0)
const tableData = ref([])

const queryParams = reactive({
  current: 1,
  size: 10,
  appName: '',
  status: ''
})

const loadData = async () => {
  loading.value = true
  try {
    const data = await getExecutorAppList(queryParams)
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

const loadMockData = () => {
  tableData.value = [
    {
      appId: 1, appName: 'order-service', appDesc: '订单服务执行器',
      routeStrategy: 'ROUND_ROBIN', onlineNodeCount: 3, totalNodeCount: 3,
      status: 1, createTime: '2024-03-01 10:00:00'
    },
    {
      appId: 2, appName: 'payment-service', appDesc: '支付服务执行器',
      routeStrategy: 'CONSISTENT_HASH', onlineNodeCount: 2, totalNodeCount: 4,
      status: 1, createTime: '2024-03-02 14:30:00'
    },
    {
      appId: 3, appName: 'report-service', appDesc: '报表生成服务',
      routeStrategy: 'LEAST_BUSY', onlineNodeCount: 0, totalNodeCount: 2,
      status: 0, createTime: '2024-03-05 09:15:00'
    }
  ]
  total.value = 3
}

const handleSearch = () => {
  queryParams.current = 1
  loadData()
}

const handleReset = () => {
  Object.assign(queryParams, { current: 1, size: 10, appName: '', status: '' })
  loadData()
}

const handlePagination = ({ page, limit }) => {
  queryParams.current = page
  queryParams.size = limit
  loadData()
}

const getOnlineCountTag = (count) => {
  if (count > 0) return 'success'
  return 'danger'
}

// ==================== 新增/编辑应用 ====================
const dialogVisible = ref(false)
const dialogTitle = ref('')
const submitLoading = ref(false)
const appFormRef = ref(null)
const editingApp = ref(null)

const appForm = reactive({
  appName: '',
  appDesc: '',
  routeStrategy: 'ROUND_ROBIN',
  status: 1
})

const appRules = {
  appName: [{ required: true, message: '请输入应用名称', trigger: 'blur' }],
  routeStrategy: [{ required: true, message: '请选择路由策略', trigger: 'change' }]
}

const handleAdd = () => {
  editingApp.value = null
  dialogTitle.value = '新增执行器应用'
  Object.assign(appForm, {
    appName: '', appDesc: '', routeStrategy: 'ROUND_ROBIN', status: 1
  })
  dialogVisible.value = true
}

const handleEdit = (row) => {
  editingApp.value = row
  dialogTitle.value = '编辑执行器应用'
  Object.assign(appForm, {
    appName: row.appName,
    appDesc: row.appDesc || '',
    routeStrategy: row.routeStrategy || 'ROUND_ROBIN',
    status: row.status
  })
  dialogVisible.value = true
}

const handleSubmitApp = async () => {
  if (!appFormRef.value) return
  await appFormRef.value.validate(async (valid) => {
    if (!valid) return
    submitLoading.value = true
    try {
      if (editingApp.value) {
        await updateExecutorApp(editingApp.value.appId, { ...appForm })
        ElMessage.success('更新成功')
      } else {
        await createExecutorApp({ ...appForm })
        ElMessage.success('创建成功')
      }
      dialogVisible.value = false
      loadData()
    } catch (e) {
      // 错误已由拦截器处理
    } finally {
      submitLoading.value = false
    }
  })
}

const handleDelete = (row) => {
  ElMessageBox.confirm(
    `确定要删除应用「${row.appName}」吗？删除后关联的节点也将被移除。`,
    '删除确认',
    { type: 'warning', confirmButtonText: '确定删除', cancelButtonText: '取消' }
  ).then(async () => {
    try {
      await deleteExecutorApp(row.appId)
      ElMessage.success('删除成功')
      loadData()
    } catch (e) {
      // 错误已由拦截器处理
    }
  }).catch(() => {})
}

// ==================== 节点详情 ====================
const nodeDialogVisible = ref(false)
const nodeLoading = ref(false)
const currentApp = ref(null)
const nodeData = ref([])

const nodeStats = computed(() => {
  const total = nodeData.value.length
  const online = nodeData.value.filter(n => n.status === 1).length
  return { total, online, offline: total - online }
})

const handleViewNodes = (row) => {
  currentApp.value = row
  nodeDialogVisible.value = true
  loadNodes()
}

const loadNodes = async () => {
  if (!currentApp.value) return
  nodeLoading.value = true
  try {
    const data = await getExecutorNodeList(currentApp.value.appId)
    nodeData.value = data || []
  } catch (e) {
    loadMockNodes()
  } finally {
    nodeLoading.value = false
  }
}

const loadMockNodes = () => {
  const mockMap = {
    1: [
      { nodeId: 101, address: '192.168.1.10:9999', weight: 1, lastHeartbeat: '2024-03-15 14:30:00', status: 1 },
      { nodeId: 102, address: '192.168.1.11:9999', weight: 2, lastHeartbeat: '2024-03-15 14:30:01', status: 1 },
      { nodeId: 103, address: '192.168.1.12:9999', weight: 1, lastHeartbeat: '2024-03-15 14:28:00', status: 0 }
    ],
    2: [
      { nodeId: 201, address: '192.168.2.10:9999', weight: 1, lastHeartbeat: '2024-03-15 14:30:00', status: 1 },
      { nodeId: 202, address: '192.168.2.11:9999', weight: 1, lastHeartbeat: '2024-03-15 14:25:00', status: 0 },
      { nodeId: 203, address: '192.168.2.12:9999', weight: 3, lastHeartbeat: '2024-03-15 14:30:02', status: 1 },
      { nodeId: 204, address: '192.168.2.13:9999', weight: 1, lastHeartbeat: '2024-03-15 14:20:00', status: 0 }
    ],
    3: [
      { nodeId: 301, address: '192.168.3.10:9999', weight: 1, lastHeartbeat: '2024-03-15 12:00:00', status: 0 },
      { nodeId: 302, address: '192.168.3.11:9999', weight: 1, lastHeartbeat: '2024-03-15 12:01:00', status: 0 }
    ]
  }
  nodeData.value = mockMap[currentApp.value.appId] || [
    { nodeId: 999, address: '192.168.0.1:9999', weight: 1, lastHeartbeat: '-', status: 0 }
  ]
}

// ==================== 节点状态 ====================
const getNodeStatusTag = (status) => {
  return status === 1 ? 'success' : 'danger'
}

const getNodeStatusText = (status) => {
  return status === 1 ? '在线' : '离线'
}

// ==================== 添加节点 ====================
const addNodeDialogVisible = ref(false)
const addNodeLoading = ref(false)
const nodeFormRef = ref(null)

const nodeForm = reactive({
  address: '',
  weight: 1
})

const nodeRules = {
  address: [
    { required: true, message: '请输入节点地址', trigger: 'blur' },
    {
      pattern: /^(\d{1,3}\.){3}\d{1,3}:\d+$/,
      message: '地址格式不正确，应为 IP:Port',
      trigger: 'blur'
    }
  ]
}

const handleAddNode = () => {
  Object.assign(nodeForm, { address: '', weight: 1 })
  addNodeDialogVisible.value = true
}

const handleSubmitNode = async () => {
  if (!nodeFormRef.value) return
  await nodeFormRef.value.validate(async (valid) => {
    if (!valid) return
    addNodeLoading.value = true
    try {
      await addExecutorNode(currentApp.value.appId, { ...nodeForm })
      ElMessage.success('节点添加成功')
      addNodeDialogVisible.value = false
      loadNodes()
    } catch (e) {
      // 错误已由拦截器处理
    } finally {
      addNodeLoading.value = false
    }
  })
}

// ==================== 上线/下线节点 ====================
const handleToggleNodeStatus = (row) => {
  const isOnline = row.status === 1
  const action = isOnline ? '下线' : '上线'
  ElMessageBox.confirm(
    `确定要将节点「${row.address}」${action}吗？${isOnline ? '下线后该节点将不再参与路由选择，且不会被心跳自动恢复。' : ''}`,
    `${action}确认`,
    { type: 'warning', confirmButtonText: `确定${action}`, cancelButtonText: '取消' }
  ).then(async () => {
    try {
      // 下线时设置 manualOffline=1（心跳不自动恢复）；上线时设置 manualOffline=0
      await updateExecutorNode(row.nodeId, {
        status: isOnline ? 0 : 1,
        manualOffline: isOnline ? 1 : 0
      })
      ElMessage.success(`节点已${action}`)
      loadNodes()
    } catch (e) {
      // 错误已由拦截器处理
    }
  }).catch(() => {})
}

// ==================== 移除节点 ====================
const handleRemoveNode = (row) => {
  ElMessageBox.confirm(
    `确定要移除节点「${row.address}」吗？`,
    '移除确认',
    { type: 'warning', confirmButtonText: '确定移除', cancelButtonText: '取消' }
  ).then(async () => {
    try {
      await removeExecutorNode(row.nodeId)
      ElMessage.success('节点已移除')
      loadNodes()
    } catch (e) {
      // 错误已由拦截器处理
    }
  }).catch(() => {})
}

// ==================== 修改权重 ====================
const weightDialogVisible = ref(false)
const updateWeightLoading = ref(false)
const currentNode = ref(null)
const newWeight = ref(1)

const handleEditWeight = (row) => {
  currentNode.value = row
  newWeight.value = row.weight || 1
  weightDialogVisible.value = true
}

const handleSubmitWeight = async () => {
  updateWeightLoading.value = true
  try {
    await updateExecutorNode(currentNode.value.nodeId, { weight: newWeight.value })
    ElMessage.success('权重修改成功')
    weightDialogVisible.value = false
    loadNodes()
  } catch (e) {
    // 错误已由拦截器处理
  } finally {
    updateWeightLoading.value = false
  }
}

// ==================== 初始化 ====================
loadData()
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

.option-desc {
  float: right;
  color: #909399;
  font-size: 12px;
}

.node-stats {
  margin-bottom: 10px;
}

.node-toolbar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 16px;
}

.text-muted {
  color: #c0c4cc;
}
</style>
