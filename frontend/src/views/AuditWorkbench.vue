<template>
  <div>
    <el-card shadow="never" class="page-card">
      <div class="page-banner">
        <div>
          <div class="banner-title">质量 / 审计 / 感控监督</div>
          <div class="banner-sub">只读查看操作日志、护理记录、审批记录与异常事件，支持导出审计报表（敏感信息查看均留痕）</div>
        </div>
        <el-tag type="info" effect="plain" round>只读监督账号</el-tag>
      </div>
    </el-card>

    <el-card shadow="never">
      <el-tabs v-model="activeTab" @tab-change="onTabChange">
        <!-- 操作日志 -->
        <el-tab-pane label="操作日志" name="logs">
          <div class="search-bar">
            <el-input v-model.trim="logQuery.keyword" placeholder="操作人 / 接口路径" clearable style="width: 180px" @keyup.enter="loadLogs" />
            <el-select v-model="logQuery.module" placeholder="全部模块" clearable style="width: 140px" @change="loadLogs">
              <el-option v-for="m in modules" :key="m" :label="m" :value="m" />
            </el-select>
            <el-select v-model="logQuery.method" placeholder="请求方式" clearable style="width: 110px" @change="loadLogs">
              <el-option v-for="m in ['POST','PUT','DELETE']" :key="m" :label="m" :value="m" />
            </el-select>
            <el-date-picker v-model="logQuery.startDate" type="date" value-format="YYYY-MM-DD" placeholder="开始日期" style="width: 135px" />
            <el-date-picker v-model="logQuery.endDate" type="date" value-format="YYYY-MM-DD" placeholder="结束日期" style="width: 135px" />
            <el-button type="primary" :icon="Search" @click="loadLogs">查询</el-button>
            <el-button :icon="Download" :loading="exporting" @click="exportCsv('logs')">导出操作日志</el-button>
          </div>
          <el-table v-loading="logLoading" :data="logs" stripe border>
            <el-table-column prop="id" label="编号" width="75" align="center" />
            <el-table-column prop="createTime" label="操作时间" width="165" align="center" />
            <el-table-column label="操作人" width="135"><template #default="{ row }">{{ row.nickname }}（{{ row.username }}）</template></el-table-column>
            <el-table-column prop="roleName" label="角色" width="125" />
            <el-table-column prop="method" label="方式" width="75" align="center"><template #default="{ row }"><el-tag :type="row.method === 'POST' ? 'success' : row.method === 'PUT' ? 'warning' : 'danger'" effect="plain" size="small">{{ row.method }}</el-tag></template></el-table-column>
            <el-table-column prop="module" label="模块" width="105" align="center" />
            <el-table-column prop="path" label="接口路径" min-width="220" show-overflow-tooltip />
            <el-table-column prop="status" label="状态码" width="80" align="center" />
            <el-table-column prop="ip" label="IP" width="130" />
            <template #empty><el-empty description="暂无操作日志" /></template>
          </el-table>
        </el-tab-pane>

        <!-- 护理记录抽查 -->
        <el-tab-pane label="护理记录抽查" name="records">
          <div class="search-bar">
            <el-input v-model.trim="recordQuery.customerName" placeholder="客户姓名（模糊查询）" clearable style="width: 180px" @keyup.enter="loadRecords" />
            <el-select v-model="recordQuery.auditStatus" placeholder="审核状态" clearable style="width: 130px" @change="loadRecords">
              <el-option label="待审核" :value="0" /><el-option label="通过" :value="1" /><el-option label="退回" :value="2" />
            </el-select>
            <el-button type="primary" :icon="Search" @click="loadRecords">查询</el-button>
            <el-button :icon="Download" :loading="exporting" @click="exportCsv('records')">导出护理记录</el-button>
          </div>
          <el-table v-loading="recordLoading" :data="records" stripe border>
            <el-table-column prop="id" label="编号" width="70" align="center" />
            <el-table-column prop="customerName" label="客户姓名" width="95" />
            <el-table-column prop="roomNo" label="房间号" width="80" align="center" />
            <el-table-column prop="itemName" label="护理项目" width="105" />
            <el-table-column prop="nursingTime" label="护理时间" width="160" align="center" />
            <el-table-column prop="nursingContent" label="护理内容" min-width="160" show-overflow-tooltip />
            <el-table-column prop="nursingCount" label="数量" width="65" align="center" />
            <el-table-column prop="userName" label="护工" width="85" align="center" />
            <el-table-column label="审核状态" width="90" align="center"><template #default="{ row }"><el-tag :type="auditTag(row.auditStatus)">{{ auditText(row.auditStatus) }}</el-tag></template></el-table-column>
            <el-table-column prop="auditBy" label="审核人" width="85" align="center"><template #default="{ row }">{{ row.auditBy || '-' }}</template></el-table-column>
            <el-table-column prop="auditRemark" label="审核意见" min-width="120" show-overflow-tooltip><template #default="{ row }">{{ row.auditRemark || '-' }}</template></el-table-column>
            <el-table-column label="记录状态" width="85" align="center"><template #default="{ row }"><el-tag :type="row.isDeleted === 1 ? 'info' : 'success'" effect="plain">{{ row.isDeleted === 1 ? '已隐藏' : '正常' }}</el-tag></template></el-table-column>
            <template #empty><el-empty description="暂无护理记录" /></template>
          </el-table>
        </el-tab-pane>

        <!-- 审批记录 -->
        <el-tab-pane label="审批记录" name="approvals">
          <el-table v-loading="approvalLoading" :data="approvals" stripe border>
            <el-table-column prop="approvalType" label="审批类型" width="100" align="center" />
            <el-table-column prop="customerName" label="客户姓名" width="100" />
            <el-table-column prop="summary" label="审批内容摘要" min-width="240" show-overflow-tooltip />
            <el-table-column label="审批结果" width="100" align="center"><template #default="{ row }"><el-tag :type="approvalTag(row)">{{ approvalText(row) }}</el-tag></template></el-table-column>
            <el-table-column prop="auditPerson" label="审批人" width="100" align="center"><template #default="{ row }">{{ row.auditPerson || '-' }}</template></el-table-column>
            <el-table-column prop="auditTime" label="审批时间" width="120" align="center"><template #default="{ row }">{{ row.auditTime || '-' }}</template></el-table-column>
            <template #empty><el-empty description="暂无审批记录" /></template>
          </el-table>
        </el-tab-pane>

        <!-- 异常事件 -->
        <el-tab-pane label="异常事件" name="events">
          <el-table v-loading="eventLoading" :data="events" stripe border>
            <el-table-column prop="id" label="编号" width="70" align="center" />
            <el-table-column prop="customerName" label="客户姓名" width="95" />
            <el-table-column prop="roomNo" label="房间号" width="80" align="center" />
            <el-table-column prop="eventType" label="事件类型" width="115" />
            <el-table-column prop="severity" label="程度" width="70" align="center" />
            <el-table-column prop="description" label="事件描述" min-width="180" show-overflow-tooltip />
            <el-table-column prop="status" label="状态" width="85" align="center" />
            <el-table-column prop="creatorName" label="上报人" width="85" align="center" />
            <el-table-column prop="handlerName" label="处理人" width="85" align="center"><template #default="{ row }">{{ row.handlerName || '-' }}</template></el-table-column>
            <el-table-column prop="handleResult" label="处理结果" min-width="140" show-overflow-tooltip />
            <el-table-column prop="auditBy" label="审核人" width="85" align="center"><template #default="{ row }">{{ row.auditBy || '-' }}</template></el-table-column>
            <template #empty><el-empty description="暂无异常事件" /></template>
          </el-table>
        </el-tab-pane>
      </el-tabs>
    </el-card>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { Search, Download } from '@element-plus/icons-vue'
import service, { get } from '../api/request'
import { cleanParams } from '../utils/format'

const activeTab = ref('logs')
const modules = ['管理员业务', '健康管家', '家属端', '护理工作台', '运营管理', '前台客服']
const exporting = ref(false)

const logLoading = ref(false)
const logs = ref([])
const logQuery = reactive({ keyword: '', module: '', method: '', startDate: '', endDate: '' })
const loadLogs = async () => {
  logLoading.value = true
  try { logs.value = await get('/audit/logs', cleanParams(logQuery)) } catch (e) { /* ignore */ } finally { logLoading.value = false }
}

const recordLoading = ref(false)
const records = ref([])
const recordQuery = reactive({ customerName: '', auditStatus: '' })
const loadRecords = async () => {
  recordLoading.value = true
  try { records.value = await get('/audit/nurse-records', cleanParams(recordQuery)) } catch (e) { /* ignore */ } finally { recordLoading.value = false }
}
const auditText = (s) => ({ 1: '通过', 2: '退回' }[s] ?? '待审核')
const auditTag = (s) => ({ 1: 'success', 2: 'danger' }[s] ?? 'warning')

const approvalLoading = ref(false)
const approvals = ref([])
const loadApprovals = async () => {
  approvalLoading.value = true
  try { approvals.value = await get('/audit/approvals') } catch (e) { /* ignore */ } finally { approvalLoading.value = false }
}
const approvalText = (row) => {
  if (row.approvalType === '退费申请') return row.auditStatusText || '-'
  return row.auditStatus === 1 ? '通过' : row.auditStatus === 2 ? '不通过' : '已提交'
}
const approvalTag = (row) => {
  if (row.approvalType === '退费申请') return row.auditStatusText === '已通过' ? 'success' : row.auditStatusText === '已拒绝' ? 'danger' : 'warning'
  return row.auditStatus === 1 ? 'success' : row.auditStatus === 2 ? 'danger' : 'warning'
}

const eventLoading = ref(false)
const events = ref([])
const loadEvents = async () => {
  eventLoading.value = true
  try { events.value = await get('/audit/events') } catch (e) { /* ignore */ } finally { eventLoading.value = false }
}

const exportCsv = async (kind) => {
  exporting.value = true
  try {
    const url = kind === 'logs' ? '/audit/export/logs' : '/audit/export/nurse-records'
    const params = kind === 'logs' ? cleanParams(logQuery) : cleanParams(recordQuery)
    const blob = await service.get(url, { params, responseType: 'blob' })
    const link = document.createElement('a')
    link.href = URL.createObjectURL(new Blob([blob], { type: 'text/csv;charset=utf-8' }))
    link.download = kind === 'logs' ? `operation-logs-${Date.now()}.csv` : `nurse-records-audit-${Date.now()}.csv`
    document.body.appendChild(link)
    link.click()
    document.body.removeChild(link)
    URL.revokeObjectURL(link.href)
    ElMessage.success('审计报表导出成功')
  } catch (e) {
    ElMessage.error('导出失败')
  } finally {
    exporting.value = false
  }
}

const onTabChange = (name) => {
  if (name === 'logs') loadLogs()
  else if (name === 'records') loadRecords()
  else if (name === 'approvals') loadApprovals()
  else if (name === 'events') loadEvents()
}

onMounted(loadLogs)
</script>

<style scoped>
.page-banner { display: flex; justify-content: space-between; align-items: center; gap: 12px; }
.banner-title { font-size: 18px; font-weight: 700; color: #1d2b3a; }
.banner-sub { margin-top: 5px; color: #909399; font-size: 13px; }
</style>
