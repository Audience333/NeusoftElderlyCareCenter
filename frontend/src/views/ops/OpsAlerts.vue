<template>
  <div v-loading="loading">
    <div class="head-row">
      <div>
        <div class="section-title" style="margin:0">统一预警中心与运营分析</div>
        <div class="muted" style="margin-top:4px">规则预警 + 预防性维护建议 + 关键运营指标（规则驱动，可扩展物联预警）</div>
      </div>
      <el-button type="primary" :icon="Refresh" @click="loadAll">刷新</el-button>
    </div>

    <div class="kpi-grid" v-if="an">
      <div class="kpi-card" :class="{ danger: an.alertCount > 0 }">
        <div class="kpi-label">当前预警总数</div>
        <div class="kpi-value">{{ an.alertCount }}</div>
        <div class="kpi-foot">高风险 {{ dangerCount }} 条 · 提醒 {{ warningCount }} 条</div>
      </div>
      <div class="kpi-card">
        <div class="kpi-label">床位可用情况</div>
        <div class="kpi-value">{{ an.bedSummary.available }} <span>/ {{ an.bedSummary.total }}</span></div>
        <div class="kpi-foot">有人 {{ an.bedSummary.occupied }} · 外出 {{ an.bedSummary.outCount }} · 清洁 {{ an.bedSummary.cleaning }} · 维修 {{ an.bedSummary.maintenance }} · 停用/报废 {{ an.bedSummary.disabled + an.bedSummary.scrapped }}</div>
      </div>
      <div class="kpi-card">
        <div class="kpi-label">床位故障</div>
        <div class="kpi-value">{{ an.fault.open }} <span>未闭环</span></div>
        <div class="kpi-foot">平均维修 {{ an.fault.avgRepairHours }} 小时 · 验收合格率 {{ an.fault.acceptanceRate }}% · 本月 {{ an.fault.thisMonth }} 次</div>
      </div>
      <div class="kpi-card">
        <div class="kpi-label">清洁与感染控制</div>
        <div class="kpi-value">{{ an.cleaning.pending }} <span>项待消毒</span></div>
        <div class="kpi-foot">平均周转 {{ an.cleaning.avgTurnaroundHours }} 小时 · 隔离房 {{ an.isolation.isolationRooms }} 间 · 隔离中 {{ an.isolation.activeIsolation }} 人</div>
      </div>
      <div class="kpi-card">
        <div class="kpi-label">护理任务与交接</div>
        <div class="kpi-value" :class="{ 'text-danger': an.care.overdueTasks > 0 }">{{ an.care.overdueTasks }} <span>逾期任务</span></div>
        <div class="kpi-foot">待执行 {{ an.care.pendingTasks }} · 本月完成 {{ an.care.completedThisMonth }}</div>
      </div>
      <div class="kpi-card">
        <div class="kpi-label">费用与合同</div>
        <div class="kpi-value">¥{{ Number(an.finance.receivable || 0).toFixed(2) }}</div>
        <div class="kpi-foot">逾期账单 {{ an.finance.overdueBills }} 笔 · 退款待审批 {{ an.finance.pendingRefunds }} 笔 · 平均住养 {{ an.turnover.avgStayDays }} 天</div>
      </div>
      <div class="kpi-card">
        <div class="kpi-label">服务与满意度</div>
        <div class="kpi-value">{{ an.service.avgSatisfaction }} <span>分</span></div>
        <div class="kpi-foot">待处理工单 {{ an.service.openTickets }} · 已回访 {{ an.service.followUpCount }} · 本月入住 {{ an.turnover.checkinsThisMonth }} / 退住 {{ an.turnover.checkoutsThisMonth }}</div>
      </div>
      <div class="kpi-card">
        <div class="kpi-label">设备、物资与应急</div>
        <div class="kpi-value">{{ an.devices.overdueLoans }} <span>设备逾期</span></div>
        <div class="kpi-foot">借出 {{ an.devices.activeLoans }} · 物资不足 {{ an.devices.lowStockSupplies }} · 临期 {{ an.devices.expiringSupplies }} · 应急事件 {{ an.emergency.activeEvents }} · 离线待同步 {{ an.emergency.offlinePending }}</div>
      </div>
    </div>

    <div class="toolbar">
      <div class="section-title" style="margin:0">预警清单</div>
      <div class="filters">
        <el-select v-model="levelFilter" placeholder="全部级别" clearable style="width: 120px">
          <el-option label="高风险" value="danger" /><el-option label="提醒" value="warning" /><el-option label="提示" value="info" />
        </el-select>
        <el-select v-model="categoryFilter" placeholder="全部类别" clearable style="width: 140px">
          <el-option v-for="c in categories" :key="c" :label="c" :value="c" />
        </el-select>
      </div>
    </div>
    <el-table :data="filteredAlerts" stripe border size="small" max-height="420">
      <el-table-column label="级别" width="80" align="center"><template #default="{ row }"><el-tag :type="row.level" effect="dark" size="small">{{ levelText(row.level) }}</el-tag></template></el-table-column>
      <el-table-column prop="category" label="类别" width="95" align="center" />
      <el-table-column prop="title" label="预警事项" min-width="190" />
      <el-table-column prop="content" label="详情" min-width="260" show-overflow-tooltip />
      <el-table-column prop="customerName" label="客户" width="85" align="center"><template #default="{ row }">{{ row.customerName || '-' }}</template></el-table-column>
      <el-table-column label="位置" width="120" align="center"><template #default="{ row }">{{ row.roomNo ? row.roomNo + ' / ' + (row.bedNo || '-') : '-' }}</template></el-table-column>
      <el-table-column prop="time" label="时间" width="150" align="center"><template #default="{ row }">{{ row.time || '-' }}</template></el-table-column>
      <template #empty><el-empty description="当前没有预警事项" :image-size="60" /></template>
    </el-table>

    <template v-if="an && an.predictive && an.predictive.length">
      <div class="section-title" style="margin-top:18px">预防性维护建议（近 90 天重复故障 ≥ 2 次）</div>
      <el-table :data="an.predictive" stripe border size="small">
        <el-table-column prop="roomNo" label="房间号" width="100" align="center" />
        <el-table-column prop="bedNo" label="床位号" width="110" align="center" />
        <el-table-column prop="faultCount" label="近 90 天故障次数" width="160" align="center" />
        <el-table-column label="建议" min-width="220"><template #default>建议安排全面检修、更换易损件，并评估是否纳入重点巡检床位</template></el-table-column>
      </el-table>
    </template>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { Refresh } from '@element-plus/icons-vue'
import { get } from '../../api/request'

const loading = ref(false)
const alerts = ref([])
const an = ref(null)
const levelFilter = ref('')
const categoryFilter = ref('')
const categories = computed(() => [...new Set(alerts.value.map((a) => a.category))])
const dangerCount = computed(() => alerts.value.filter((a) => a.level === 'danger').length)
const warningCount = computed(() => alerts.value.filter((a) => a.level === 'warning').length)
const filteredAlerts = computed(() => alerts.value.filter((a) => (!levelFilter.value || a.level === levelFilter.value) && (!categoryFilter.value || a.category === categoryFilter.value)))
const levelText = (l) => ({ danger: '高风险', warning: '提醒', info: '提示' }[l] || l)

const loadAll = async () => {
  loading.value = true
  try {
    const [a, s] = await Promise.all([get('/ops/alerts'), get('/ops/analytics')])
    alerts.value = a
    an.value = s
  } catch (e) { /* ignore */ } finally { loading.value = false }
}
onMounted(loadAll)
</script>

<style scoped>
.head-row { display: flex; justify-content: space-between; align-items: center; margin-bottom: 14px; gap: 12px; }
.section-title { font-weight: 700; color: #1d2b3a; padding-left: 8px; border-left: 3px solid #409eff; line-height: 1.2; }
.kpi-grid { display: grid; grid-template-columns: repeat(4, 1fr); gap: 12px; margin-bottom: 16px; }
.kpi-card { border: 1px solid #e4e7ed; border-radius: 10px; padding: 13px 14px; background: #fafcfd; }
.kpi-card.danger { border-color: #fbc4c4; background: #fef2f2; }
.kpi-label { font-size: 12px; color: #909399; margin-bottom: 6px; }
.kpi-value { font-size: 22px; font-weight: 700; color: #1d2b3a; line-height: 1.2; }
.kpi-value span { font-size: 12px; font-weight: 400; color: #909399; margin-left: 2px; }
.kpi-card.danger .kpi-value, .text-danger { color: #f56c6c; }
.kpi-foot { margin-top: 7px; font-size: 12px; color: #7b8794; line-height: 18px; }
.toolbar { display: flex; justify-content: space-between; align-items: center; margin: 4px 0 10px; }
.filters { display: flex; gap: 8px; }
@media (max-width: 1200px) { .kpi-grid { grid-template-columns: repeat(2, 1fr); } }
</style>
