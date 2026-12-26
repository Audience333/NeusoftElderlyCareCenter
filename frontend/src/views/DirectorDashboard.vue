<template>
  <div v-loading="loading">
    <el-card shadow="never" class="page-card">
      <div class="dash-banner">
        <div>
          <div class="banner-title">运营管理看板</div>
          <div class="banner-sub">实时汇总床位、客户、护理、财务与待办事项，支持对异常事件和退费申请进行审批</div>
        </div>
        <el-button :icon="Refresh" @click="loadAll">刷新数据</el-button>
      </div>
    </el-card>

    <div class="metric-grid" v-if="dash">
      <el-card shadow="hover" class="metric-card">
        <div class="metric-label">床位使用</div>
        <div class="metric-value">{{ dash.beds.total }} <span class="unit">张</span></div>
        <div class="metric-foot">空闲 {{ dash.beds.free }} · 有人 {{ dash.beds.occupied }} · 外出 {{ dash.beds.outCount }} · 使用率 {{ dash.beds.occupancyRate }}%</div>
      </el-card>
      <el-card shadow="hover" class="metric-card">
        <div class="metric-label">在住客户</div>
        <div class="metric-value">{{ dash.customers.total }} <span class="unit">人</span></div>
        <div class="metric-foot">护理老人 {{ dash.customers.nursing }} · 自理老人 {{ dash.customers.selfCare }}</div>
      </el-card>
      <el-card shadow="hover" class="metric-card">
        <div class="metric-label">本月动态</div>
        <div class="metric-value small">入住 {{ dash.month.checkin }} · 退住 {{ dash.month.checkout }}</div>
        <div class="metric-foot">外出 {{ dash.month.outward }} 次 · 护理记录 {{ dash.month.records }} 条</div>
      </el-card>
      <el-card shadow="hover" class="metric-card">
        <div class="metric-label">本月收费</div>
        <div class="metric-value">¥{{ Number(dash.month.paidAmount || 0).toFixed(2) }}</div>
        <div class="metric-foot">待收款项 ¥{{ Number(dash.finance.receivable || 0).toFixed(2) }} · 逾期账单 {{ dash.finance.overdueBills }} 笔</div>
      </el-card>
      <el-card shadow="hover" class="metric-card warn">
        <div class="metric-label">风险与欠费提醒</div>
        <div class="metric-value small">合同到期 {{ dash.expiringContracts }} 户</div>
        <div class="metric-foot">欠费护理项目 {{ dash.finance.arrearsItems }} 项 · 待处理异常事件 {{ dash.pending.events }} 件</div>
      </el-card>
      <el-card shadow="hover" class="metric-card">
        <div class="metric-label">待处理事项</div>
        <div class="metric-value small">共 {{ totalPending }} 项</div>
        <div class="metric-foot">退住 {{ dash.pending.backdown }} · 外出 {{ dash.pending.outward }} · 退费 {{ dash.pending.refunds }} · 工单 {{ dash.pending.tickets }} · 家属申请 {{ dash.pending.familyRequests }} · 记录待审 {{ dash.pending.recordsAudit }}</div>
      </el-card>
    </div>

    <el-row :gutter="14" v-if="dash">
      <el-col :xs="24" :lg="14">
        <el-card shadow="never" class="page-card">
          <template #header><span class="card-title">近 6 个月入住 / 退住 / 外出趋势</span></template>
          <el-table :data="dash.trends" stripe border size="small">
            <el-table-column prop="month" label="月份" width="100" align="center" />
            <el-table-column label="入住" align="center"><template #default="{ row }"><span class="bar-num">{{ row.checkins }}</span></template></el-table-column>
            <el-table-column label="退住" align="center"><template #default="{ row }"><span class="bar-num">{{ row.checkouts }}</span></template></el-table-column>
            <el-table-column label="外出" align="center"><template #default="{ row }"><span class="bar-num">{{ row.outwards }}</span></template></el-table-column>
          </el-table>
        </el-card>
      </el-col>
      <el-col :xs="24" :lg="10">
        <el-card shadow="never" class="page-card">
          <template #header><span class="card-title">护理级别分布</span></template>
          <div v-for="item in dash.levelDistribution" :key="item.levelName" class="level-row">
            <span class="level-name">{{ item.levelName }}</span>
            <div class="level-bar"><div class="level-inner" :style="{ width: levelPercent(item.count) + '%' }"></div></div>
            <span class="level-count">{{ item.count }} 人</span>
          </div>
        </el-card>
      </el-col>
    </el-row>

    <el-row :gutter="14">
      <el-col :xs="24" :lg="14">
        <el-card shadow="never" class="page-card">
          <template #header>
            <div class="card-head">
              <span class="card-title">异常事件审批</span>
              <el-select v-model="eventStatus" placeholder="全部状态" clearable size="small" style="width: 130px" @change="loadEvents">
                <el-option label="待处理" value="待处理" /><el-option label="处理中" value="处理中" /><el-option label="已处理" value="已处理" /><el-option label="已关闭" value="已关闭" />
              </el-select>
            </div>
          </template>
          <el-table v-loading="eventLoading" :data="events" stripe border size="small" max-height="360">
            <el-table-column prop="customerName" label="客户" width="90" />
            <el-table-column prop="eventType" label="类型" width="115" />
            <el-table-column prop="severity" label="程度" width="70" align="center" />
            <el-table-column prop="description" label="描述" min-width="150" show-overflow-tooltip />
            <el-table-column prop="status" label="状态" width="85" align="center">
              <template #default="{ row }"><el-tag :type="eventTag(row.status)" size="small">{{ row.status }}</el-tag></template>
            </el-table-column>
            <el-table-column prop="auditBy" label="审核人" width="80" align="center"><template #default="{ row }">{{ row.auditBy || '-' }}</template></el-table-column>
            <el-table-column label="操作" width="90" align="center">
              <template #default="{ row }"><el-button link type="primary" :disabled="row.status === '已关闭'" @click="openEventAudit(row)">审核</el-button></template>
            </el-table-column>
            <template #empty><el-empty description="暂无异常事件" :image-size="60" /></template>
          </el-table>
        </el-card>
      </el-col>
      <el-col :xs="24" :lg="10">
        <el-card shadow="never" class="page-card">
          <template #header><span class="card-title">退费申请审批</span></template>
          <el-table v-loading="refundLoading" :data="refunds" stripe border size="small" max-height="360">
            <el-table-column prop="customerName" label="客户" width="90" />
            <el-table-column prop="billType" label="费用类型" width="95" />
            <el-table-column label="退款金额" width="95" align="center"><template #default="{ row }">¥{{ Number(row.amount).toFixed(2) }}</template></el-table-column>
            <el-table-column prop="reason" label="原因" min-width="120" show-overflow-tooltip />
            <el-table-column prop="status" label="状态" width="85" align="center">
              <template #default="{ row }"><el-tag :type="row.status === '已通过' ? 'success' : row.status === '已拒绝' ? 'danger' : 'warning'" size="small">{{ row.status }}</el-tag></template>
            </el-table-column>
            <el-table-column label="操作" width="85" align="center">
              <template #default="{ row }"><el-button v-if="row.status === '待审批'" link type="primary" @click="openRefundAudit(row)">审批</el-button><span v-else class="muted">已处理</span></template>
            </el-table-column>
            <template #empty><el-empty description="暂无退费申请" :image-size="60" /></template>
          </el-table>
        </el-card>
      </el-col>
    </el-row>

    <el-row :gutter="14" v-if="dash">
      <el-col :xs="24" :lg="12">
        <el-card shadow="never" class="page-card">
          <template #header><span class="card-title">合同即将到期（30 天内）</span></template>
          <el-table :data="dash.expiringList" stripe border size="small">
            <el-table-column prop="customerName" label="客户" width="100" />
            <el-table-column prop="roomNo" label="房间号" width="90" align="center" />
            <el-table-column prop="bedNo" label="床位号" width="95" align="center" />
            <el-table-column prop="expirationDate" label="到期日" width="115" align="center" />
            <el-table-column prop="daysLeft" label="剩余天数" width="90" align="center"><template #default="{ row }"><span class="text-danger">{{ row.daysLeft }}</span></template></el-table-column>
            <template #empty><el-empty description="近 30 天暂无合同到期" :image-size="60" /></template>
          </el-table>
        </el-card>
      </el-col>
      <el-col :xs="24" :lg="12">
        <el-card shadow="never" class="page-card">
          <template #header><span class="card-title">最近服务工单 / 投诉</span></template>
          <el-table :data="dash.recentTickets" stripe border size="small">
            <el-table-column prop="customerName" label="客户" width="90"><template #default="{ row }">{{ row.customerName || '-' }}</template></el-table-column>
            <el-table-column prop="type" label="类型" width="75" align="center" />
            <el-table-column prop="title" label="标题" min-width="150" show-overflow-tooltip />
            <el-table-column prop="priority" label="优先级" width="80" align="center" />
            <el-table-column prop="status" label="状态" width="90" align="center" />
            <template #empty><el-empty description="暂无服务工单" :image-size="60" /></template>
          </el-table>
        </el-card>
      </el-col>
    </el-row>

    <el-dialog v-model="eventAuditVisible" title="异常事件审核" width="480px" destroy-on-close>
      <el-descriptions :column="1" border size="small" style="margin-bottom: 14px">
        <el-descriptions-item label="客户">{{ eventRow.customerName }}（{{ eventRow.roomNo }}房间）</el-descriptions-item>
        <el-descriptions-item label="事件">{{ eventRow.eventType }} · {{ eventRow.severity }}</el-descriptions-item>
        <el-descriptions-item label="描述">{{ eventRow.description }}</el-descriptions-item>
        <el-descriptions-item label="处理结果">{{ eventRow.handleResult || '暂未填写' }}</el-descriptions-item>
      </el-descriptions>
      <el-form label-width="90px">
        <el-form-item label="审核处置" required>
          <el-radio-group v-model="eventAuditForm.status">
            <el-radio value="处理中">继续跟进</el-radio><el-radio value="已处理">确认已处理</el-radio><el-radio value="已关闭">关闭事件</el-radio>
          </el-radio-group>
        </el-form-item>
      </el-form>
      <template #footer><div class="dialog-footer"><el-button @click="eventAuditVisible = false">取消</el-button><el-button type="primary" :loading="saving" @click="submitEventAudit">提交审核</el-button></div></template>
    </el-dialog>

    <el-dialog v-model="refundAuditVisible" title="退费申请审批" width="480px" destroy-on-close>
      <el-descriptions :column="1" border size="small" style="margin-bottom: 14px">
        <el-descriptions-item label="客户">{{ refundRow.customerName }}</el-descriptions-item>
        <el-descriptions-item label="原账单">{{ refundRow.billType }} {{ refundRow.period }}</el-descriptions-item>
        <el-descriptions-item label="退款金额">¥{{ Number(refundRow.amount).toFixed(2) }}</el-descriptions-item>
        <el-descriptions-item label="退款原因">{{ refundRow.reason }}</el-descriptions-item>
      </el-descriptions>
      <el-form label-width="90px">
        <el-form-item label="审批结果" required>
          <el-radio-group v-model="refundAuditForm.auditStatus"><el-radio :value="1">通过</el-radio><el-radio :value="2">拒绝</el-radio></el-radio-group>
        </el-form-item>
        <el-form-item label="审批意见"><el-input v-model.trim="refundAuditForm.auditRemark" type="textarea" :rows="3" maxlength="255" placeholder="请输入审批意见" /></el-form-item>
      </el-form>
      <template #footer><div class="dialog-footer"><el-button @click="refundAuditVisible = false">取消</el-button><el-button type="primary" :loading="saving" @click="submitRefundAudit">提交审批</el-button></div></template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { Refresh } from '@element-plus/icons-vue'
import { get, put } from '../api/request'
import { cleanParams } from '../utils/format'

const loading = ref(false)
const saving = ref(false)
const dash = ref(null)
const events = ref([])
const eventStatus = ref('')
const eventLoading = ref(false)
const refunds = ref([])
const refundLoading = ref(false)

const totalPending = computed(() => {
  if (!dash.value) return 0
  const p = dash.value.pending
  return p.outward + p.backdown + p.events + p.refunds + p.tickets + p.familyRequests + p.recordsAudit
})
const maxLevelCount = computed(() => {
  if (!dash.value || !dash.value.levelDistribution.length) return 1
  return Math.max(...dash.value.levelDistribution.map((i) => i.count), 1)
})
const levelPercent = (count) => Math.round((count / maxLevelCount.value) * 100)
const eventTag = (s) => ({ 待处理: 'warning', 处理中: 'primary', 已处理: 'success', 已关闭: 'info' }[s] || 'info')

const loadDashboard = async () => {
  loading.value = true
  try { dash.value = await get('/director/dashboard') } catch (e) { /* ignore */ } finally { loading.value = false }
}
const loadEvents = async () => {
  eventLoading.value = true
  try { events.value = await get('/director/events', cleanParams({ status: eventStatus.value })) } catch (e) { /* ignore */ } finally { eventLoading.value = false }
}
const loadRefunds = async () => {
  refundLoading.value = true
  try { refunds.value = await get('/director/refunds') } catch (e) { /* ignore */ } finally { refundLoading.value = false }
}
const loadAll = () => { loadDashboard(); loadEvents(); loadRefunds() }

const eventAuditVisible = ref(false)
const eventRow = ref({})
const eventAuditForm = reactive({ status: '已关闭' })
const openEventAudit = (row) => { eventRow.value = row; eventAuditForm.status = row.status === '已处理' ? '已关闭' : '已完成' === row.status ? '已关闭' : '已关闭'; eventAuditVisible.value = true }
const submitEventAudit = async () => {
  saving.value = true
  try {
    await put(`/director/events/${eventRow.value.id}/audit`, { ...eventAuditForm })
    ElMessage.success('异常事件审核完成')
    eventAuditVisible.value = false
    loadAll()
  } catch (e) { /* ignore */ } finally { saving.value = false }
}

const refundAuditVisible = ref(false)
const refundRow = ref({})
const refundAuditForm = reactive({ auditStatus: 1, auditRemark: '' })
const openRefundAudit = (row) => { refundRow.value = row; refundAuditForm.auditStatus = 1; refundAuditForm.auditRemark = ''; refundAuditVisible.value = true }
const submitRefundAudit = async () => {
  saving.value = true
  try {
    await put(`/director/refunds/${refundRow.value.id}/audit`, { ...refundAuditForm })
    ElMessage.success('退款申请审批完成')
    refundAuditVisible.value = false
    loadAll()
  } catch (e) { /* ignore */ } finally { saving.value = false }
}

onMounted(loadAll)
</script>

<style scoped>
.dash-banner {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
}
.banner-title { font-size: 18px; font-weight: 700; color: #1d2b3a; }
.banner-sub { margin-top: 5px; color: #909399; font-size: 13px; }
.metric-grid {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 14px;
  margin-bottom: 14px;
}
.metric-grid .el-col { margin-bottom: 14px; }
.metric-card :deep(.el-card__body) { padding: 16px 18px; }
.metric-card.warn { border-top: 3px solid #e6a23c; }
.metric-label { color: #909399; font-size: 13px; margin-bottom: 8px; }
.metric-value { font-size: 26px; font-weight: 700; color: #1d2b3a; line-height: 1.2; }
.metric-value.small { font-size: 19px; }
.metric-value .unit { font-size: 13px; font-weight: 400; color: #909399; margin-left: 2px; }
.metric-foot { margin-top: 9px; color: #7b8794; font-size: 12px; line-height: 18px; }
.card-title { font-weight: 600; color: #1d2b3a; }
.card-head { display: flex; justify-content: space-between; align-items: center; }
.bar-num { font-weight: 700; color: #1b6b7a; font-size: 16px; }
.level-row { display: flex; align-items: center; gap: 10px; margin-bottom: 12px; }
.level-name { width: 62px; color: #606266; font-size: 13px; flex-shrink: 0; }
.level-bar { flex: 1; height: 10px; background: #edf1f4; border-radius: 6px; overflow: hidden; }
.level-inner { height: 100%; border-radius: 6px; background: linear-gradient(90deg, #3aa6a9, #1b6b7a); min-width: 2px; }
.level-count { width: 48px; text-align: right; color: #303133; font-size: 13px; font-weight: 600; }
.text-danger { color: #f56c6c; font-weight: 700; }
@media (max-width: 1100px) {
  .metric-grid { grid-template-columns: repeat(2, 1fr); }
}
</style>
