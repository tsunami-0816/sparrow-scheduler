<template>
  <div class="alarm-config-container">
    <!-- 搜索栏 -->
    <el-card shadow="never" class="search-card">
      <el-form :model="queryParams" inline>
        <el-form-item label="规则名称">
          <el-input v-model="queryParams.configName" placeholder="请输入规则名称" clearable />
        </el-form-item>
        <el-form-item label="告警场景">
          <el-select v-model="queryParams.scenario" placeholder="请选择" clearable style="width: 160px">
            <el-option
              v-for="item in scenarioOptions"
              :key="item.value"
              :label="item.label"
              :value="item.value"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="通知渠道">
          <el-select v-model="queryParams.channel" placeholder="请选择" clearable style="width: 130px">
            <el-option label="钉钉机器人" value="DINGTALK" />
            <el-option label="邮件" value="EMAIL" />
          </el-select>
        </el-form-item>
        <el-form-item label="状态">
          <el-select v-model="queryParams.enabled" placeholder="请选择" clearable style="width: 100px">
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

    <!-- 规则列表 -->
    <el-card shadow="never" class="table-card">
      <template #header>
        <div class="table-header">
          <el-button type="primary" @click="handleAdd">
            <el-icon><Plus /></el-icon>新增规则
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
        <el-table-column prop="configName" label="规则名称" min-width="150" show-overflow-tooltip />
        <el-table-column label="告警场景" min-width="200">
          <template #default="{ row }">
            <el-tag
              v-for="s in (row.scenario || '').split(',')"
              :key="s"
              class="scenario-tag"
              :type="getScenarioTag(s)"
              size="small"
            >
              {{ getScenarioText(s) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="通知渠道" width="130" align="center">
          <template #default="{ row }">
            <el-tag :type="row.channel === 'DINGTALK' ? 'warning' : 'primary'" effect="dark">
              <el-icon style="vertical-align: -2px; margin-right: 4px">
                <ChatDotRound v-if="row.channel === 'DINGTALK'" />
                <Message v-else />
              </el-icon>
              {{ row.channel === 'DINGTALK' ? '钉钉' : '邮件' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="接收人" min-width="200" show-overflow-tooltip>
          <template #default="{ row }">
            <span v-if="row.channel === 'DINGTALK'">
              <span v-if="row.atMobiles" class="receiver-text">{{ row.atMobiles }}</span>
              <span v-else class="text-muted">@所有人</span>
            </span>
            <span v-else>
              <span v-if="row.emailTo" class="receiver-text">{{ row.emailTo }}</span>
              <span v-else class="text-muted">未配置</span>
            </span>
          </template>
        </el-table-column>
        <el-table-column prop="silencePeriod" label="静默期" width="100" align="center">
          <template #default="{ row }">
            {{ formatSilencePeriod(row.silencePeriod) }}
          </template>
        </el-table-column>
        <el-table-column label="状态" width="90" align="center">
          <template #default="{ row }">
            <el-switch
              v-model="row.enabled"
              :active-value="1"
              :inactive-value="0"
              :loading="switchLoading[row.configId]"
              @change="(val) => handleToggle(row)"
            />
          </template>
        </el-table-column>
        <el-table-column label="操作" width="220" fixed="right">
          <template #default="{ row }">
            <el-button type="primary" link @click="handleEdit(row)">编辑</el-button>
            <el-button type="success" link @click="handleTest(row)">测试</el-button>
            <el-button type="danger" link @click="handleDelete(row)">删除</el-button>
          </template>
        </el-table-column>
      </PaginationTable>
    </el-card>

    <!-- 新增/编辑弹窗 -->
    <el-dialog
      v-model="dialogVisible"
      :title="dialogTitle"
      width="680px"
      :close-on-click-modal="false"
    >
      <el-form ref="formRef" :model="form" :rules="formRules" label-width="110px">
        <el-form-item label="规则名称" prop="configName">
          <el-input v-model="form.configName" placeholder="请输入规则名称" maxlength="100" show-word-limit />
        </el-form-item>

        <el-row :gutter="16">
          <el-col :span="12">
            <el-form-item label="告警场景" prop="scenario">
              <el-select v-model="form.scenario" multiple collapse-tags collapse-tags-tooltip placeholder="请选择告警场景" style="width: 100%">
                <el-option-group label="任务相关">
                  <el-option label="任务失败" value="TASK_FAILURE" />
                  <el-option label="任务超时" value="TASK_TIMEOUT" />
                  <el-option label="重试耗尽" value="MAX_RETRY_EXHAUSTED" />
                </el-option-group>
                <el-option-group label="执行器相关">
                  <el-option label="执行器离线" value="EXECUTOR_OFFLINE" />
                  <el-option label="执行器不可用" value="EXECUTOR_UNAVAILABLE" />
                </el-option-group>
                <el-option-group label="消息相关">
                  <el-option label="消息死信" value="DEAD_MESSAGE" />
                </el-option-group>
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="通知渠道" prop="channel">
              <el-radio-group v-model="form.channel" @change="handleChannelChange">
                <el-radio value="DINGTALK">
                  <el-icon><ChatDotRound /></el-icon>钉钉机器人
                </el-radio>
                <el-radio value="EMAIL">
                  <el-icon><Message /></el-icon>邮件
                </el-radio>
              </el-radio-group>
            </el-form-item>
          </el-col>
        </el-row>

        <!-- 钉钉配置 -->
        <template v-if="form.channel === 'DINGTALK'">
          <el-form-item label="Webhook地址" prop="webhookUrl">
            <el-input v-model="form.webhookUrl" placeholder="请输入钉钉机器人Webhook URL" />
          </el-form-item>
          <el-row :gutter="16">
            <el-col :span="16">
              <el-form-item label="加签密钥">
                <el-input v-model="form.secret" placeholder="开启加签安全时填写（可选）" show-password />
              </el-form-item>
            </el-col>
            <el-col :span="8">
              <el-form-item label="静默周期" prop="silencePeriod">
                <el-input-number v-model="form.silencePeriod" :min="0" :max="86400" style="width: 100%" />
                <div class="form-tip">单位：秒，默认300秒</div>
              </el-form-item>
            </el-col>
          </el-row>
          <el-form-item label="@成员手机号">
            <el-select v-model="atMobiles" multiple filterable allow-create default-first-option placeholder="输入手机号后回车添加" style="width: 100%">
            </el-select>
            <div class="form-tip">不填或勾选【@所有人】则@所有人</div>
          </el-form-item>
        </template>

        <!-- 邮件配置 -->
        <template v-else>
          <el-form-item label="收件人" prop="emailTo">
            <el-select v-model="emailToList" multiple filterable allow-create default-first-option placeholder="输入邮箱地址后回车添加，多个收件人用逗号分隔" style="width: 100%">
            </el-select>
          </el-form-item>
          <el-form-item label="抄送">
            <el-select v-model="emailCcList" multiple filterable allow-create default-first-option placeholder="输入邮箱地址后回车添加（可选）" style="width: 100%">
            </el-select>
          </el-form-item>
          <el-row :gutter="16">
            <el-col :span="16">
              <el-form-item label="主题前缀">
                <el-input v-model="form.emailSubject" placeholder="邮件主题前缀，如【调度中心】（可选）" />
              </el-form-item>
            </el-col>
            <el-col :span="8">
              <el-form-item label="静默周期" prop="silencePeriod">
                <el-input-number v-model="form.silencePeriod" :min="0" :max="86400" style="width: 100%" />
                <div class="form-tip">单位：秒，默认300秒</div>
              </el-form-item>
            </el-col>
          </el-row>
        </template>

        <el-row :gutter="16">
          <el-col :span="8">
            <el-form-item label="关联类型" prop="targetType">
              <el-select v-model="form.targetType" style="width: 100%">
                <el-option label="全局配置" value="GLOBAL" />
                <el-option label="按应用配置" value="EXECUTOR_APP" />
                <el-option label="按任务配置" value="TASK" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="8" v-if="form.targetType !== 'GLOBAL'">
            <el-form-item label="关联ID" prop="targetId">
              <el-input-number v-model="form.targetId" :min="0" style="width: 100%" />
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="状态">
              <el-radio-group v-model="form.enabled">
                <el-radio :value="1">启用</el-radio>
                <el-radio :value="0">禁用</el-radio>
              </el-radio-group>
            </el-form-item>
          </el-col>
        </el-row>

        <el-form-item label="备注">
          <el-input v-model="form.remark" type="textarea" :rows="2" placeholder="请输入备注信息（可选）" maxlength="500" show-word-limit />
        </el-form-item>
      </el-form>

      <template #footer>
        <div class="dialog-footer">
          <el-button @click="dialogVisible = false">取消</el-button>
          <el-button @click="handleTestCurrent" :disabled="!isFormValidForTest">
            <el-icon><Promotion /></el-icon>测试渠道
          </el-button>
          <el-button type="primary" :loading="submitLoading" @click="handleSubmit">确定</el-button>
        </div>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, reactive, computed, onMounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus, Refresh, ChatDotRound, Message, Promotion } from '@element-plus/icons-vue'
import { PaginationTable } from '@/components'
import {
  getAlarmConfigs,
  createAlarmConfig,
  updateAlarmConfig,
  deleteAlarmConfig,
  toggleAlarmConfig,
  testAlarmChannel
} from '@/api/alarm'

// ==================== 场景选项 ====================
const scenarioOptions = [
  { value: 'TASK_FAILURE', label: '任务失败', tag: 'danger' },
  { value: 'TASK_TIMEOUT', label: '任务超时', tag: 'warning' },
  { value: 'EXECUTOR_OFFLINE', label: '执行器离线', tag: 'info' },
  { value: 'MAX_RETRY_EXHAUSTED', label: '重试耗尽', tag: 'danger' },
  { value: 'DEAD_MESSAGE', label: '消息死信', tag: 'warning' },
  { value: 'EXECUTOR_UNAVAILABLE', label: '执行器不可用', tag: 'danger' }
]

const getScenarioText = (value) => {
  const item = scenarioOptions.find(s => s.value === value)
  return item ? item.label : value
}

const getScenarioTag = (value) => {
  const item = scenarioOptions.find(s => s.value === value)
  return item ? item.tag : ''
}

const formatSilencePeriod = (period) => {
  if (!period) return '不静默'
  if (period < 60) return period + '秒'
  if (period < 3600) return Math.floor(period / 60) + '分钟'
  return Math.floor(period / 3600) + '小时'
}

// ==================== 列表数据 ====================
const loading = ref(false)
const total = ref(0)
const tableData = ref([])
const switchLoading = reactive({})

const queryParams = reactive({
  current: 1,
  size: 10,
  configName: '',
  scenario: '',
  channel: '',
  enabled: ''
})

const loadData = async () => {
  loading.value = true
  try {
    const data = await getAlarmConfigs(queryParams)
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
      configId: 1, configName: '核心任务失败告警', scenario: 'TASK_FAILURE,TASK_TIMEOUT',
      channel: 'DINGTALK', webhookUrl: 'https://oapi.dingtalk.com/robot/send?access_token=xxx',
      secret: '', atMobiles: '13800138000,13900139000', emailTo: '', emailCc: '',
      emailSubject: '', silencePeriod: 300, enabled: 1, targetType: 'GLOBAL', targetId: 0,
      remark: '所有核心任务'
    },
    {
      configId: 2, configName: '执行器离线邮件', scenario: 'EXECUTOR_OFFLINE',
      channel: 'EMAIL', webhookUrl: '', secret: '', atMobiles: '',
      emailTo: 'admin@example.com,ops@example.com', emailCc: 'manager@example.com',
      emailSubject: '【调度中心告警】', silencePeriod: 600, enabled: 1, targetType: 'EXECUTOR_APP',
      targetId: 1, remark: ''
    },
    {
      configId: 3, configName: '死信队列告警', scenario: 'DEAD_MESSAGE',
      channel: 'DINGTALK', webhookUrl: 'https://oapi.dingtalk.com/robot/send?access_token=yyy',
      secret: 'SECxxx', atMobiles: '', emailTo: '', emailCc: '',
      emailSubject: '', silencePeriod: 1800, enabled: 0, targetType: 'GLOBAL', targetId: 0,
      remark: ''
    }
  ]
  total.value = 3
}

const handleSearch = () => {
  queryParams.current = 1
  loadData()
}

const handleReset = () => {
  Object.assign(queryParams, {
    current: 1, size: 10, configName: '', scenario: '', channel: '', enabled: ''
  })
  loadData()
}

const handlePagination = ({ page, limit }) => {
  queryParams.current = page
  queryParams.size = limit
  loadData()
}

const handleToggle = async (row) => {
  switchLoading[row.configId] = true
  try {
    await toggleAlarmConfig(row.configId)
    ElMessage.success(row.enabled === 1 ? '已启用' : '已禁用')
  } catch (e) {
    row.enabled = row.enabled === 1 ? 0 : 1
  } finally {
    switchLoading[row.configId] = false
  }
}

const handleDelete = (row) => {
  ElMessageBox.confirm(
    `确定要删除规则「${row.configName}」吗？`,
    '删除确认',
    { type: 'warning', confirmButtonText: '确定删除', cancelButtonText: '取消' }
  ).then(async () => {
    try {
      await deleteAlarmConfig(row.configId)
      ElMessage.success('删除成功')
      loadData()
    } catch (e) {
      // 错误已由拦截器处理
    }
  }).catch(() => {})
}

// ==================== 新增/编辑 ====================
const dialogVisible = ref(false)
const dialogTitle = ref('')
const submitLoading = ref(false)
const formRef = ref(null)
const editingRow = ref(null)

const form = reactive({
  configId: null,
  configName: '',
  scenario: [],
  channel: 'DINGTALK',
  webhookUrl: '',
  secret: '',
  atMobiles: '',
  emailTo: '',
  emailCc: '',
  emailSubject: '',
  silencePeriod: 300,
  enabled: 1,
  targetType: 'GLOBAL',
  targetId: 0,
  remark: ''
})

// 拆分字符串为数组，便于select组件显示
const atMobiles = computed({
  get: () => form.atMobiles ? form.atMobiles.split(/[,;]/).filter(Boolean) : [],
  set: (val) => { form.atMobiles = (val || []).join(',') }
})

const emailToList = computed({
  get: () => form.emailTo ? form.emailTo.split(/[,;]/).filter(Boolean) : [],
  set: (val) => { form.emailTo = (val || []).join(',') }
})

const emailCcList = computed({
  get: () => form.emailCc ? form.emailCc.split(/[,;]/).filter(Boolean) : [],
  set: (val) => { form.emailCc = (val || []).join(',') }
})

const formRules = {
  configName: [{ required: true, message: '请输入规则名称', trigger: 'blur' }],
  scenario: [{ required: true, message: '请选择告警场景', trigger: 'change' }],
  channel: [{ required: true, message: '请选择通知渠道', trigger: 'change' }],
  targetType: [{ required: true, message: '请选择关联类型', trigger: 'change' }],
  silencePeriod: [{ required: true, message: '请输入静默周期', trigger: 'blur' }],
  webhookUrl: [
    { required: true, message: '请输入Webhook地址', trigger: 'blur' }
  ],
  emailTo: [
    { required: true, message: '请输入收件人邮箱', trigger: 'blur' },
    {
      validator: (rule, value, callback) => {
        if (!value) callback(new Error('请输入收件人邮箱'))
        const emails = value.split(/[,;]/).filter(Boolean)
        const emailReg = /^[\w-]+(\.[\w-]+)*@[\w-]+(\.[\w-]+)+$/
        const invalid = emails.find(e => !emailReg.test(e.trim()))
        invalid ? callback(new Error(`邮箱格式不正确：${invalid}`)) : callback()
      },
      trigger: 'blur'
    }
  ]
}

const handleAdd = () => {
  editingRow.value = null
  dialogTitle.value = '新增告警规则'
  Object.assign(form, {
    configId: null, configName: '', scenario: [], channel: 'DINGTALK',
    webhookUrl: '', secret: '', atMobiles: '', emailTo: '', emailCc: '',
    emailSubject: '', silencePeriod: 300, enabled: 1,
    targetType: 'GLOBAL', targetId: 0, remark: ''
  })
  dialogVisible.value = true
}

const handleEdit = (row) => {
  editingRow.value = row
  dialogTitle.value = '编辑告警规则'
  Object.assign(form, {
    configId: row.configId,
    configName: row.configName,
    scenario: (row.scenario || '').split(',').filter(Boolean),
    channel: row.channel,
    webhookUrl: row.webhookUrl || '',
    secret: row.secret || '',
    atMobiles: row.atMobiles || '',
    emailTo: row.emailTo || '',
    emailCc: row.emailCc || '',
    emailSubject: row.emailSubject || '',
    silencePeriod: row.silencePeriod != null ? row.silencePeriod : 300,
    enabled: row.enabled,
    targetType: row.targetType || 'GLOBAL',
    targetId: row.targetId != null ? row.targetId : 0,
    remark: row.remark || ''
  })
  dialogVisible.value = true
}

const handleChannelChange = () => {
  // 切换渠道时清空对方的配置，避免误保存
  if (form.channel === 'DINGTALK') {
    form.emailTo = ''
    form.emailCc = ''
    form.emailSubject = ''
  } else {
    form.webhookUrl = ''
    form.secret = ''
    form.atMobiles = ''
  }
}

const isFormValidForTest = computed(() => {
  if (form.channel === 'DINGTALK') {
    return !!form.webhookUrl
  } else {
    return !!form.emailTo
  }
})

const buildConfigForSubmit = () => {
  const config = { ...form }
  // scenario数组转字符串
  if (Array.isArray(config.scenario)) {
    config.scenario = config.scenario.join(',')
  }
  // GLOBAL时targetId为0
  if (config.targetType === 'GLOBAL') {
    config.targetId = 0
  }
  // 去除remark空值
  if (config.remark && config.remark.trim() === '') {
    config.remark = ''
  }
  return config
}

const handleSubmit = async () => {
  if (!formRef.value) return
  await formRef.value.validate(async (valid) => {
    if (!valid) return
    submitLoading.value = true
    try {
      const config = buildConfigForSubmit()
      if (editingRow.value) {
        await updateAlarmConfig(config)
        ElMessage.success('更新成功')
      } else {
        await createAlarmConfig(config)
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

// ==================== 测试渠道 ====================
const handleTest = async (row) => {
  try {
    const result = await testAlarmChannel(row)
    if (result && result.success) {
      ElMessage.success('测试消息发送成功')
    } else {
      ElMessage.error(result?.message || '测试失败，请检查配置')
    }
  } catch (e) {
    ElMessage.error('测试失败：' + (e?.message || '未知错误'))
  }
}

const handleTestCurrent = async () => {
  const config = buildConfigForSubmit()
  try {
    const result = await testAlarmChannel(config)
    if (result && result.success) {
      ElMessage.success('测试消息发送成功，请查看钉钉/邮件')
    } else {
      ElMessage.error(result?.message || '测试失败，请检查配置')
    }
  } catch (e) {
    ElMessage.error('测试失败：' + (e?.message || '未知错误'))
  }
}

// ==================== 初始化 ====================
onMounted(loadData)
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

.scenario-tag {
  margin-right: 4px;
  margin-bottom: 2px;
}

.receiver-text {
  color: #303133;
  font-size: 13px;
}

.text-muted {
  color: #c0c4cc;
}

.dialog-footer {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
}

.form-tip {
  font-size: 12px;
  color: #909399;
  line-height: 1.4;
  margin-top: 4px;
}
</style>
