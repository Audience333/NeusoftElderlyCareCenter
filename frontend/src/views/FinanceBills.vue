<template>
  <div>
    <div class="summary-grid" v-if="summary">
      <el-card shadow="hover" class="summary-card"><div class="s-label">账单总数</div><div class="s-value">{{ summary.totalBills }}</div><div class="s-foot">未结清 {{ summary.unpaidCount }} 笔</div></el-card>
      <el-card shadow="hover" class="summary-card danger"><div class="s-label">待收款项</div><div class="s-value">¥{{ Number(summary.receivable || 0).toFixed(2) }}</div><div class="s-foot">未支付 / 部分支付账单</div></el-card>
      <el-card shadow="hover" class="summary-card"><div class="s-label">本月实收</div><div class="s-value">¥{{ Number(summary.paidThisMonth || 0).toFixed(2) }}</div><div class="s-foot">含家属在线支付</div></el-card>
      <el-card shadow="hover" class="summary-card warn"><div class="s-label">退款情况</div><div class="s-value small">待审批 {{ summary.refundPending }} 笔</div><div class="s-foot">已通过退款 ¥{{ Number(summary.refundApproved || 0).toFixed(2) }}</div></el-card>
    </div>

    <el-card shadow="never" class="page-card">
      <div class="search-bar">
        <el-input v-model.trim="query.customerName" placeholder="客户姓名（模糊查询）" clearable @keyup.enter="loadBills" />
        <el-select v-model="query.billType" placeholder="全部费用类型" clearable style="width: 140px" @change="loadBills">
          <el-option v-for="t in billTypes" :key="t" :label="t" :value="t" />
        </el-select>
        <el-select v-model="query.status" placeholder="全部状态" clearable style="width: 130px" @change="loadBills">
          <el-option v-for="s in ['未支付','部分支付','已支付','已退款','已取消']" :key="s" :label="s" :value="s" />
        </el-select>
        <el-button type="primary" :icon="Search" @click="loadBills">查询</el-button>
        <el-button :icon="RefreshLeft" @click="reset">重置</el-button>
        <div style="flex: 1"></div>
        <el-button :icon="Plus" @click="openBatch">批量生成账单</el-button>
        <el-button type="success" plain @click="runAutoBilling">月度自动出账</el-button>
        <el-button type="warning" plain @click="openDeposit">收取押金</el-button>
        <el-button type="primary" :icon="Plus" @click="openBillAdd">新建账单</el-button>
      </div>
    </el-card>

    <el-card shadow="never" class="page-card">
      <el-table v-loading="loading" :data="bills" stripe border>
        <el-table-column prop="id" label="账单号" width="80" align="center" />
        <el-table-column prop="customerName" label="客户姓名" width="100" />
        <el-table-column prop="roomNo" label="房间号" width="80" align="center" />
        <el-table-column prop="bedNo" label="床位号" width="90" align="center" />
        <el-table-column prop="billType" label="费用类型" width="95" align="center" />
        <el-table-column prop="period" label="账期" width="90" align="center" />
        <el-table-column label="应付" width="100" align="right"><template #default="{ row }">¥{{ Number(row.amount).toFixed(2) }}</template></el-table-column>
        <el-table-column label="已付" width="100" align="right"><template #default="{ row }">¥{{ Number(row.paidAmount).toFixed(2) }}</template></el-table-column>
        <el-table-column label="状态" width="95" align="center"><template #default="{ row }"><el-tag :type="statusTag(row.status)">{{ row.status }}</el-tag></template></el-table-column>
        <el-table-column prop="dueDate" label="到期日" width="110" align="center" />
        <el-table-column prop="invoiceNo" label="发票号" width="150"><template #default="{ row }">{{ row.invoiceNo || '-' }}</template></el-table-column>
        <el-table-column prop="remark" label="备注" min-width="130" show-overflow-tooltip />
        <el-table-column label="操作" width="185" align="center" fixed="right">
          <template #default="{ row }">
            <el-button v-if="row.status === '未支付' || row.status === '部分支付'" link type="primary" @click="openPay(row)">收款</el-button>
            <el-button v-if="row.status === '未支付' || row.status === '部分支付'" link type="danger" @click="cancelBill(row)">取消</el-button>
            <el-button v-if="Number(row.paidAmount) > 0 && row.status !== '已退款' && row.status !== '已取消'" link type="warning" @click="openRefund(row)">退款</el-button>
            <el-button link type="info" @click="showPayments(row)">收款记录</el-button>
          </template>
        </el-table-column>
        <template #empty><el-empty description="暂无账单" /></template>
      </el-table>
    </el-card>

    <el-card shadow="never">
      <template #header><span class="card-title">退款申请记录</span></template>
      <el-table v-loading="refundLoading" :data="refunds" stripe border size="small">
        <el-table-column prop="id" label="编号" width="70" align="center" />
        <el-table-column prop="customerName" label="客户" width="100" />
        <el-table-column prop="billType" label="费用类型" width="95" align="center" />
        <el-table-column prop="period" label="账期" width="85" align="center" />
        <el-table-column label="退款金额" width="100" align="right"><template #default="{ row }">¥{{ Number(row.amount).toFixed(2) }}</template></el-table-column>
        <el-table-column prop="reason" label="退款原因" min-width="150" show-overflow-tooltip />
        <el-table-column prop="applyByName" label="申请人" width="90" align="center" />
        <el-table-column prop="applyTime" label="申请时间" width="160" align="center" />
        <el-table-column label="审批状态" width="95" align="center"><template #default="{ row }"><el-tag :type="refundTag(row.status)" size="small">{{ row.status }}</el-tag></template></el-table-column>
        <el-table-column prop="auditBy" label="审批人" width="90" align="center"><template #default="{ row }">{{ row.auditBy || '-' }}</template></el-table-column>
        <el-table-column prop="auditRemark" label="审批意见" min-width="130" show-overflow-tooltip><template #default="{ row }">{{ row.auditRemark || '-' }}</template></el-table-column>
        <el-table-column label="操作" width="110" align="center" fixed="right">
          <template #default="{ row }">
            <el-button v-if="row.status === '已批准'" link type="primary" @click="executeRefund(row)">执行退款</el-button>
            <span v-else>{{ row.executedBy ? '由 ' + row.executedBy + ' 执行' : '-' }}</span>
          </template>
        </el-table-column>
        <template #empty><el-empty description="暂无退款申请" :image-size="60" /></template>
      </el-table>
    </el-card>

    <el-card shadow="never" style="margin-top: 14px">
      <template #header><span class="card-title">退住结算单（押金抵扣与退还、末期账单、欠费留存）</span></template>
      <el-table v-loading="settlementLoading" :data="settlements" stripe border size="small">
        <el-table-column prop="customerName" label="客户" width="100" />
        <el-table-column prop="checkout_date" label="退住日期" width="110" align="center" />
        <el-table-column label="类型" width="90" align="center"><template #default="{ row }">{{ ['正常退住','死亡退住','保留床位转出'][row.checkout_type] || '正常退住' }}</template></el-table-column>
        <el-table-column label="押金实收" width="100" align="right"><template #default="{ row }">¥{{ Number(row.deposit_in_total || 0).toFixed(2) }}</template></el-table-column>
        <el-table-column label="抵扣欠费" width="100" align="right"><template #default="{ row }">¥{{ Number(row.deposit_deduction || 0).toFixed(2) }}</template></el-table-column>
        <el-table-column label="退还押金" width="100" align="right"><template #default="{ row }">¥{{ Number(row.deposit_refund || 0).toFixed(2) }}</template></el-table-column>
        <el-table-column label="未结清欠费" width="110" align="right"><template #default="{ row }"><span :class="{ 'text-danger': Number(row.arrears_amount) > 0 }">¥{{ Number(row.arrears_amount || 0).toFixed(2) }}</span></template></el-table-column>
        <el-table-column label="状态" width="95" align="center"><template #default="{ row }"><el-tag :type="row.status === 'SETTLED' ? 'success' : 'warning'" size="small">{{ row.status === 'SETTLED' ? '已结算' : row.status }}</el-tag></template></el-table-column>
        <el-table-column prop="settled_by" label="经办人" width="95" align="center" />
        <el-table-column prop="settled_at" label="结算时间" width="160" align="center" />
        <template #empty><el-empty description="暂无退住结算单" :image-size="60" /></template>
      </el-table>
    </el-card>

    <!-- 新建账单 -->
    <el-dialog v-model="billVisible" title="新建账单" width="500px" destroy-on-close>
      <el-form label-width="95px">
        <el-form-item label="客户" required>
          <el-select v-model="billForm.customerId" filterable placeholder="请选择客户" style="width: 100%"><el-option v-for="c in customers" :key="c.id" :label="c.customerName + '（' + c.roomNo + ' / ' + (c.bedNo || '-') + '）'" :value="c.id" /></el-select>
        </el-form-item>
        <el-form-item label="费用类型" required><el-select v-model="billForm.billType" style="width: 100%"><el-option v-for="t in billTypes" :key="t" :label="t" :value="t" /></el-select></el-form-item>
        <el-form-item label="账单金额" required><el-input-number v-model="billForm.amount" :min="0" :precision="2" :step="10" style="width: 100%" /></el-form-item>
        <el-form-item label="账期"><el-input v-model.trim="billForm.period" placeholder="如 2026-12" maxlength="30" /></el-form-item>
        <el-form-item label="到期日"><el-date-picker v-model="billForm.dueDate" type="date" value-format="YYYY-MM-DD" style="width: 100%" /></el-form-item>
        <el-form-item label="备注"><el-input v-model.trim="billForm.remark" maxlength="255" /></el-form-item>
      </el-form>
      <template #footer><div class="dialog-footer"><el-button @click="billVisible = false">取消</el-button><el-button type="primary" :loading="saving" @click="submitBill">保存</el-button></div></template>
    </el-dialog>

    <!-- 批量生成 -->
    <el-dialog v-model="batchVisible" title="批量生成账单" width="480px" destroy-on-close>
      <el-alert type="info" :closable="false" show-icon style="margin-bottom: 12px" title="将为所有在住客户生成账单，同一客户同一账期同一费用类型已存在时自动跳过。" />
      <el-form label-width="95px">
        <el-form-item label="费用类型" required><el-select v-model="batchForm.billType" style="width: 100%"><el-option v-for="t in ['床位费','护理费','餐费','押金','其他']" :key="t" :label="t" :value="t" /></el-select></el-form-item>
        <el-form-item label="每人金额" required><el-input-number v-model="batchForm.amount" :min="0" :precision="2" :step="100" style="width: 100%" /></el-form-item>
        <el-form-item label="账期"><el-input v-model.trim="batchForm.period" placeholder="如 2026-12" maxlength="30" /></el-form-item>
        <el-form-item label="到期日"><el-date-picker v-model="batchForm.dueDate" type="date" value-format="YYYY-MM-DD" style="width: 100%" /></el-form-item>
      </el-form>
      <template #footer><div class="dialog-footer"><el-button @click="batchVisible = false">取消</el-button><el-button type="primary" :loading="saving" @click="submitBatch">生成账单</el-button></div></template>
    </el-dialog>

    <!-- 收款 -->
    <el-dialog v-model="payVisible" title="账单收款" width="480px" destroy-on-close>
      <el-descriptions :column="1" border size="small" style="margin-bottom: 14px">
        <el-descriptions-item label="客户">{{ payRow.customerName }}（{{ payRow.billType }} {{ payRow.period }}）</el-descriptions-item>
        <el-descriptions-item label="应付/已付">¥{{ Number(payRow.amount).toFixed(2) }} / ¥{{ Number(payRow.paidAmount).toFixed(2) }}</el-descriptions-item>
        <el-descriptions-item label="未收金额"><span class="text-danger">¥{{ (Number(payRow.amount) - Number(payRow.paidAmount)).toFixed(2) }}</span></el-descriptions-item>
      </el-descriptions>
      <el-form label-width="95px">
        <el-form-item label="收款金额" required><el-input-number v-model="payForm.amount" :min="0.01" :max="Number(payRow.amount) - Number(payRow.paidAmount)" :precision="2" style="width: 100%" /></el-form-item>
        <el-form-item label="支付方式" required><el-select v-model="payForm.payMethod" style="width: 100%"><el-option v-for="m in ['现金','微信','支付宝','银行卡','家属在线支付']" :key="m" :label="m" :value="m" /></el-select></el-form-item>
        <el-form-item label="发票号"><el-input v-model.trim="payForm.invoiceNo" maxlength="50" placeholder="留空则结清时自动生成" /></el-form-item>
        <el-form-item label="备注"><el-input v-model.trim="payForm.remark" maxlength="255" /></el-form-item>
      </el-form>
      <template #footer><div class="dialog-footer"><el-button @click="payVisible = false">取消</el-button><el-button type="primary" :loading="saving" @click="submitPay">确认收款</el-button></div></template>
    </el-dialog>

    <!-- 退款 -->
    <el-dialog v-model="refundVisible" title="申请退款" width="460px" destroy-on-close>
      <el-descriptions :column="1" border size="small" style="margin-bottom: 14px">
        <el-descriptions-item label="客户">{{ refundRow.customerName }}（{{ refundRow.billType }} {{ refundRow.period }}）</el-descriptions-item>
        <el-descriptions-item label="已付金额">¥{{ Number(refundRow.paidAmount).toFixed(2) }}</el-descriptions-item>
      </el-descriptions>
      <el-form label-width="95px">
        <el-form-item label="退款金额" required><el-input-number v-model="refundForm.amount" :min="0.01" :max="Number(refundRow.paidAmount)" :precision="2" style="width: 100%" /></el-form-item>
        <el-form-item label="退款原因" required><el-input v-model.trim="refundForm.reason" type="textarea" :rows="3" maxlength="255" /></el-form-item>
      </el-form>
      <div class="form-tip">退款申请提交后需由院长/运营主管审批，审批通过后才会生效。</div>
      <template #footer><div class="dialog-footer"><el-button @click="refundVisible = false">取消</el-button><el-button type="primary" :loading="saving" @click="submitRefund">提交申请</el-button></div></template>
    </el-dialog>

    <!-- 收款记录 -->
    <el-dialog v-model="paymentsVisible" :title="'收款记录 - ' + paymentsRow.customerName" width="650px" destroy-on-close>
      <el-table :data="paymentsRow.payments || []" stripe border size="small">
        <el-table-column label="流水类型" width="110" align="center"><template #default="{ row }"><el-tag size="small" :type="row.txnType === 'BILL_REFUND' ? 'warning' : (row.txnType === 'ADJUST' ? 'info' : 'success')">{{ txnTypeText(row.txnType) }}</el-tag></template></el-table-column>
        <el-table-column label="金额" width="105" align="right"><template #default="{ row }">¥{{ Number(row.amount).toFixed(2) }}</template></el-table-column>
        <el-table-column prop="payMethod" label="方式" width="120" align="center" />
        <el-table-column prop="payTime" label="发生时间" width="160" align="center" />
        <el-table-column prop="operatorName" label="操作人" width="90" align="center" />
        <el-table-column prop="remark" label="备注" min-width="120" show-overflow-tooltip />
        <el-table-column label="操作" width="80" align="center">
          <template #default="{ row }">
            <el-button v-if="row.txnType === 'BILL_PAYMENT' && row.reversed === 0" link type="danger" @click="voidPayment(row)">作废</el-button>
          </template>
        </el-table-column>
        <template #empty><el-empty description="暂无资金流水" :image-size="60" /></template>
      </el-table>
    </el-dialog>

    <!-- 收取押金 -->
    <el-dialog v-model="depositVisible" title="收取押金" width="460px" destroy-on-close>
      <el-form label-width="95px">
        <el-form-item label="客户" required>
          <el-select v-model="depositForm.customerId" filterable placeholder="请选择在住客户" style="width: 100%">
            <el-option v-for="c in customers" :key="c.id" :label="c.customerName + '（' + c.roomNo + ' / ' + (c.bedNo || '-') + '）'" :value="c.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="押金金额" required><el-input-number v-model="depositForm.amount" :min="0.01" :precision="2" :step="500" style="width: 100%" /></el-form-item>
        <el-form-item label="收取方式"><el-select v-model="depositForm.method" style="width: 100%"><el-option v-for="m in ['现金','微信','支付宝','银行卡']" :key="m" :label="m" :value="m" /></el-select></el-form-item>
        <el-form-item label="备注"><el-input v-model.trim="depositForm.remark" maxlength="200" /></el-form-item>
      </el-form>
      <div class="form-tip">押金单独记账（押金流水），退住结算时优先抵扣欠费，余额自动退还，不计入经营收入。</div>
      <template #footer><div class="dialog-footer"><el-button @click="depositVisible = false">取消</el-button><el-button type="primary" :loading="saving" @click="submitDeposit">确认收取</el-button></div></template>
    </el-dialog>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Search, RefreshLeft, Plus } from '@element-plus/icons-vue'
import { get, post, put } from '../api/request'
import { cleanParams, todayStr } from '../utils/format'

const billTypes = ['床位费', '护理费', '餐费', '护理续费', '押金', '其他', '护理项目购买', '月度账单', '末期结算', '保留床位费']
const txnTypeText = (t) => ({ BILL_PAYMENT: '账单收款', BILL_REFUND: '账单退款', ADJUST: '收款作废', DEPOSIT_IN: '押金收取', DEPOSIT_DEDUCT: '押金抵扣', DEPOSIT_REFUND: '押金退还' }[t] || t)
const saving = ref(false)
const summary = ref(null)
const customers = ref([])
const query = reactive({ customerName: '', status: '', billType: '' })
const loading = ref(false)
const bills = ref([])
const refunds = ref([])
const refundLoading = ref(false)
const curPeriod = () => { const d = new Date(); return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}` }
const statusTag = (s) => ({ 未支付: 'danger', 部分支付: 'warning', 已支付: 'success', 已退款: 'info', 已取消: 'info' }[s] || 'info')
const refundTag = (s) => ({ 待审批: 'warning', 已批准: 'primary', 已通过: 'success', 已退款: 'success', 已拒绝: 'danger' }[s] || 'info')
const settlements = ref([])
const settlementLoading = ref(false)
const loadSettlements = async () => {
  settlementLoading.value = true
  try { settlements.value = await get('/finance/settlements') } catch (e) { /* ignore */ } finally { settlementLoading.value = false }
}

const loadSummary = async () => { try { summary.value = await get('/finance/summary') } catch (e) { /* ignore */ } }
const loadCustomers = async () => { try { customers.value = await get('/finance/customers') } catch (e) { /* ignore */ } }
const loadBills = async () => {
  loading.value = true
  try { bills.value = await get('/finance/bills', cleanParams(query)) } catch (e) { /* ignore */ } finally { loading.value = false }
}
const loadRefunds = async () => {
  refundLoading.value = true
  try { refunds.value = await get('/finance/refunds') } catch (e) { /* ignore */ } finally { refundLoading.value = false }
}
const reloadAll = () => { loadSummary(); loadBills(); loadRefunds(); loadSettlements() }

// 月度自动出账（按入住周期、合同/价目规则生成，可重复执行，幂等）
const runAutoBilling = () => {
  const period = curPeriod()
  ElMessageBox.confirm(`将按价目规则为所有在住老人的本期（${period}）生成床位费、护理费、保留床位费账单，已生成过的自动跳过。是否继续？`, '月度自动出账', { confirmButtonText: '开始出账', cancelButtonText: '取消', type: 'info' }).then(async () => {
    try {
      const res = await post('/finance/billing/run', { period })
      ElMessage.success(`出账完成：新生成 ${res.generated_count} 张，跳过 ${res.skipped_count} 张，合计 ¥${Number(res.total_amount || 0).toFixed(2)}`)
      reloadAll()
    } catch (e) { /* ignore */ }
  }).catch(() => {})
}

// 收取押金
const depositVisible = ref(false)
const depositForm = reactive({ customerId: null, amount: 5000, method: '现金', remark: '' })
const openDeposit = async () => {
  if (customers.value.length === 0) await loadCustomers()
  Object.assign(depositForm, { customerId: null, amount: 5000, method: '现金', remark: '' })
  depositVisible.value = true
}
const submitDeposit = async () => {
  if (!depositForm.customerId) { ElMessage.warning('请选择客户'); return }
  saving.value = true
  try {
    await post('/finance/deposits', { ...depositForm })
    ElMessage.success('押金收取成功，已写入押金流水')
    depositVisible.value = false
    loadSummary()
  } catch (e) { /* ignore */ } finally { saving.value = false }
}

const executeRefund = (row) => {
  ElMessageBox.confirm(`确认向【${row.customerName}】执行退款 ¥${Number(row.amount).toFixed(2)}？执行后将生成退款流水（原账单保持已结清状态，不重新产生欠费）。`, '执行退款', { confirmButtonText: '确认退款', cancelButtonText: '取消', type: 'warning' }).then(async () => {
    try { await post(`/finance/refunds/${row.id}/execute`, {}); ElMessage.success('退款已执行'); reloadAll() } catch (e) { /* ignore */ }
  }).catch(() => {})
}

const voidPayment = (txn) => {
  ElMessageBox.prompt('请输入作废原因（将生成一笔反向调整流水，原收款标记为已作废）', '作废收款', { confirmButtonText: '确认作废', cancelButtonText: '取消', inputPlaceholder: '如：收款录错' }).then(async ({ value }) => {
    try {
      await post(`/finance/payments/${txn.id}/void`, { reason: value || '收款作废' })
      ElMessage.success('收款已作废')
      paymentsVisible.value = false
      loadBills(); loadSummary()
    } catch (e) { /* ignore */ }
  }).catch(() => {})
}
const reset = () => { query.customerName = ''; query.status = ''; query.billType = ''; loadBills() }

// 新建
const billVisible = ref(false)
const billForm = reactive({ customerId: null, billType: '床位费', amount: 0, period: '', dueDate: '', remark: '' })
const openBillAdd = async () => {
  if (customers.value.length === 0) await loadCustomers()
  Object.assign(billForm, { customerId: null, billType: '床位费', amount: 0, period: curPeriod(), dueDate: todayStr(), remark: '' })
  billVisible.value = true
}
const submitBill = async () => {
  if (!billForm.customerId) { ElMessage.warning('请选择客户'); return }
  saving.value = true
  try {
    await post('/finance/bills', { ...billForm })
    ElMessage.success('账单创建成功')
    billVisible.value = false
    reloadAll()
  } catch (e) { /* ignore */ } finally { saving.value = false }
}

// 批量
const batchVisible = ref(false)
const batchForm = reactive({ billType: '床位费', amount: 3000, period: '', dueDate: '' })
const openBatch = () => { Object.assign(batchForm, { billType: '床位费', amount: 3000, period: curPeriod(), dueDate: todayStr() }); batchVisible.value = true }
const submitBatch = async () => {
  saving.value = true
  try {
    const res = await post('/finance/bills/batch', { ...batchForm })
    ElMessage.success(`批量生成完成：新生成 ${res.generated} 笔，跳过已存在 ${res.skipped} 笔`)
    batchVisible.value = false
    reloadAll()
  } catch (e) { /* ignore */ } finally { saving.value = false }
}

// 收款
const payVisible = ref(false)
const payRow = ref({})
const payForm = reactive({ amount: 0, payMethod: '现金', invoiceNo: '', remark: '' })
const openPay = (row) => {
  payRow.value = row
  Object.assign(payForm, { amount: Number(row.amount) - Number(row.paidAmount), payMethod: '现金', invoiceNo: '', remark: '' })
  payVisible.value = true
}
const submitPay = async () => {
  saving.value = true
  try {
    await post(`/finance/bills/${payRow.value.id}/payments`, { ...payForm })
    ElMessage.success('收款成功')
    payVisible.value = false
    reloadAll()
  } catch (e) { /* ignore */ } finally { saving.value = false }
}
const cancelBill = (row) => {
  ElMessageBox.confirm(`确定取消账单【${row.billType} ${row.period}】吗？`, '取消账单', { confirmButtonText: '确定取消', cancelButtonText: '再想想', type: 'warning' }).then(async () => {
    try { await put(`/finance/bills/${row.id}/cancel`, {}); ElMessage.success('账单已取消'); reloadAll() } catch (e) { /* ignore */ }
  }).catch(() => {})
}
const paymentsVisible = ref(false)
const paymentsRow = ref({})
const showPayments = (row) => { paymentsRow.value = row; paymentsVisible.value = true }

// 退款
const refundVisible = ref(false)
const refundRow = ref({})
const refundForm = reactive({ amount: 0, reason: '' })
const openRefund = (row) => { refundRow.value = row; refundForm.amount = Number(row.paidAmount); refundForm.reason = ''; refundVisible.value = true }
const submitRefund = async () => {
  if (!refundForm.reason) { ElMessage.warning('请填写退款原因'); return }
  saving.value = true
  try {
    await post(`/finance/bills/${refundRow.value.id}/refund`, { ...refundForm })
    ElMessage.success('退款申请已提交，等待院长/运营主管审批')
    refundVisible.value = false
    reloadAll()
  } catch (e) { /* ignore */ } finally { saving.value = false }
}

onMounted(() => { loadCustomers(); reloadAll() })
</script>

<style scoped>
.summary-grid { display: grid; grid-template-columns: repeat(4, 1fr); gap: 14px; margin-bottom: 14px; }
.summary-card :deep(.el-card__body) { padding: 16px 18px; }
.summary-card.danger { border-top: 3px solid #f56c6c; }
.summary-card.warn { border-top: 3px solid #e6a23c; }
.s-label { color: #909399; font-size: 13px; margin-bottom: 8px; }
.s-value { font-size: 24px; font-weight: 700; color: #1d2b3a; line-height: 1.2; }
.s-value.small { font-size: 19px; }
.s-foot { margin-top: 8px; color: #7b8794; font-size: 12px; }
.card-title { font-weight: 600; color: #1d2b3a; }
.text-danger { color: #f56c6c; font-weight: 700; }
@media (max-width: 1100px) { .summary-grid { grid-template-columns: repeat(2, 1fr); } }
</style>
