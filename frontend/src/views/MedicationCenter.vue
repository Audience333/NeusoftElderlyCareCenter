<template>
  <div>
    <!-- 药师：医嘱 / 审核 / 给药单 / 批次库存 -->
    <el-card v-if="isPharmacist" shadow="never" class="page-card">
      <el-tabs v-model="tab" @tab-change="onTabChange">
        <el-tab-pane label="医嘱管理" name="orders">
          <div class="search-bar">
            <el-input v-model.trim="orderQuery.customerName" placeholder="客户姓名" clearable style="width: 160px" @keyup.enter="loadOrders" />
            <el-select v-model="orderQuery.reviewStatus" placeholder="审核状态" clearable style="width: 140px" @change="loadOrders">
              <el-option v-for="s in ['PENDING','APPROVED','REJECTED']" :key="s" :label="reviewText(s)" :value="s" />
            </el-select>
            <el-select v-model="orderQuery.status" placeholder="医嘱状态" clearable style="width: 130px" @change="loadOrders">
              <el-option label="执行中" value="ACTIVE" /><el-option label="已停用" value="STOPPED" />
            </el-select>
            <el-button type="primary" :icon="Search" @click="loadOrders">查询</el-button>
            <div style="flex: 1"></div>
            <el-button type="primary" :icon="Plus" @click="openOrderCreate">开具医嘱</el-button>
          </div>
          <el-alert type="info" :closable="false" show-icon style="margin-bottom: 10px"
                    title="流程：医生/授权人员开具医嘱 → 药师审核（通过后自动生成未来 7 天给药单）→ 护士按给药单执行并双人复核特殊药品；库存按批次 FEFO 自动扣减。" />
          <el-table v-loading="loading" :data="orders" stripe border>
            <el-table-column prop="id" label="编号" width="70" align="center" />
            <el-table-column prop="customerName" label="客户" width="90" />
            <el-table-column prop="medicineName" label="药品" min-width="150" show-overflow-tooltip />
            <el-table-column prop="dose" label="剂量" width="80" align="center" />
            <el-table-column prop="frequencyCode" label="频次" width="70" align="center" />
            <el-table-column label="起止日期" width="185" align="center"><template #default="{ row }">{{ row.startDate }} ~ {{ row.endDate || '长期' }}</template></el-table-column>
            <el-table-column prop="prescriberName" label="开嘱人" width="90" align="center" />
            <el-table-column label="审核" width="100" align="center"><template #default="{ row }"><el-tag size="small" :type="reviewTag(row.reviewStatus)">{{ reviewText(row.reviewStatus) }}</el-tag></template></el-table-column>
            <el-table-column label="状态" width="85" align="center"><template #default="{ row }"><el-tag size="small" :type="row.status === 'ACTIVE' ? 'success' : 'info'">{{ row.status === 'ACTIVE' ? '执行中' : '已停用' }}</el-tag></template></el-table-column>
            <el-table-column prop="reviewedByName" label="审核人" width="90" align="center"><template #default="{ row }">{{ row.reviewedByName || '-' }}</template></el-table-column>
            <el-table-column label="操作" width="190" align="center" fixed="right">
              <template #default="{ row }">
                <template v-if="row.reviewStatus === 'PENDING' && row.status === 'ACTIVE'">
                  <el-button link type="success" @click="reviewOrder(row, true)">审核通过</el-button>
                  <el-button link type="danger" @click="reviewOrder(row, false)">拒绝</el-button>
                </template>
                <el-button v-if="row.status === 'ACTIVE'" link type="warning" @click="stopOrder(row)">停用</el-button>
              </template>
            </el-table-column>
            <template #empty><el-empty description="暂无医嘱" :image-size="60" /></template>
          </el-table>
        </el-tab-pane>

        <el-tab-pane label="给药单" name="schedules">
          <div class="search-bar">
            <el-date-picker v-model="scheduleDate" type="date" value-format="YYYY-MM-DD" style="width: 150px" @change="loadSchedules" />
            <el-select v-model="scheduleStatus" placeholder="全部状态" clearable style="width: 140px" @change="loadSchedules">
              <el-option v-for="s in scheduleStatuses" :key="s" :label="scheduleText(s)" :value="s" />
            </el-select>
            <el-input v-model.trim="scheduleName" placeholder="客户姓名" clearable style="width: 150px" @keyup.enter="loadSchedules" />
            <el-button type="primary" :icon="Search" @click="loadSchedules">查询</el-button>
          </div>
          <el-table v-loading="loading" :data="schedules" stripe border size="small">
            <el-table-column label="计划时间" width="150" align="center"><template #default="{ row }">{{ fmt(row.planTime) }}</template></el-table-column>
            <el-table-column prop="customerName" label="客户" width="90" />
            <el-table-column prop="medicineName" label="药品" min-width="150" show-overflow-tooltip />
            <el-table-column prop="dose" label="剂量" width="75" align="center" />
            <el-table-column prop="frequencyCode" label="频次" width="65" align="center" />
            <el-table-column label="状态" width="95" align="center"><template #default="{ row }"><el-tag size="small" :type="scheduleTag(row.status)">{{ scheduleText(row.status) }}</el-tag></template></el-table-column>
            <el-table-column prop="executedName" label="执行护士" width="90" align="center"><template #default="{ row }">{{ row.executedName || '-' }}</template></el-table-column>
            <el-table-column prop="checkerName" label="复核人" width="85" align="center"><template #default="{ row }">{{ row.checkerName || '-' }}</template></el-table-column>
            <el-table-column prop="batchNo" label="批号" width="110" align="center"><template #default="{ row }">{{ row.batchNo || '-' }}</template></el-table-column>
            <el-table-column prop="remark" label="备注" min-width="120" show-overflow-tooltip />
            <template #empty><el-empty description="当日暂无给药单" :image-size="60" /></template>
          </el-table>
        </el-tab-pane>

        <el-tab-pane label="批次库存与流水" name="stock">
          <div class="search-bar">
            <el-select v-model="stockMedicineId" filterable clearable placeholder="全部药品" style="width: 220px" @change="loadStock">
              <el-option v-for="m in medicines" :key="m.id" :label="m.name + '（库存 ' + m.stock + '）'" :value="m.id" />
            </el-select>
            <el-button type="primary" :icon="Search" @click="loadStock">查询</el-button>
            <div style="flex: 1"></div>
            <el-button type="primary" :icon="Plus" @click="openStockIn">批次入库</el-button>
          </div>
          <el-table v-loading="loading" :data="batches" stripe border size="small">
            <el-table-column prop="medicineName" label="药品" min-width="140" show-overflow-tooltip />
            <el-table-column prop="batch_no" label="批号" width="120" align="center" />
            <el-table-column prop="expiry_date" label="有效期" width="110" align="center" />
            <el-table-column prop="qty_on_hand" label="在库数量" width="90" align="center" />
            <el-table-column label="效期状态" width="100" align="center"><template #default="{ row }"><el-tag size="small" :type="row.expired ? 'danger' : (row.expiringSoon ? 'warning' : 'success')">{{ row.expired ? '已过期' : (row.expiringSoon ? '近效期' : '正常') }}</el-tag></template></el-table-column>
            <template #empty><el-empty description="暂无批次库存" :image-size="60" /></template>
          </el-table>
          <div class="sub-title">库存流水（最近 200 条）</div>
          <el-table :data="stockTxns" stripe border size="small">
            <el-table-column label="时间" width="160" align="center"><template #default="{ row }">{{ fmt(row.occurred_at) }}</template></el-table-column>
            <el-table-column prop="medicineName" label="药品" width="160" show-overflow-tooltip />
            <el-table-column prop="batchNo" label="批号" width="110" align="center" />
            <el-table-column label="类型" width="80" align="center"><template #default="{ row }"><el-tag size="small" :type="row.txn_type === 'OUT' ? 'warning' : 'success'">{{ row.txn_type }}</el-tag></template></el-table-column>
            <el-table-column prop="quantity" label="数量" width="80" align="center" />
            <el-table-column prop="ref_type" label="来源" width="130" align="center" />
            <el-table-column prop="operator_name" label="操作人" width="90" align="center" />
            <el-table-column prop="remark" label="备注" min-width="140" show-overflow-tooltip />
          </el-table>
        </el-tab-pane>
      </el-tabs>
    </el-card>

    <!-- 护士：给药执行（MAR） -->
    <el-card v-else shadow="never" class="page-card">
      <template #header><span class="card-title">给药执行单（按医嘱审核生成的计划执行；特殊药品需选择另一名在岗人员复核）</span></template>
      <div class="search-bar">
        <el-date-picker v-model="scheduleDate" type="date" value-format="YYYY-MM-DD" style="width: 150px" @change="loadSchedules" />
        <el-select v-model="scheduleStatus" placeholder="全部状态" clearable style="width: 140px" @change="loadSchedules">
          <el-option v-for="s in scheduleStatuses" :key="s" :label="scheduleText(s)" :value="s" />
        </el-select>
        <el-input v-model.trim="scheduleName" placeholder="客户姓名" clearable style="width: 150px" @keyup.enter="loadSchedules" />
        <el-button type="primary" :icon="Search" @click="loadSchedules">查询</el-button>
      </div>
      <el-table v-loading="loading" :data="schedules" stripe border>
        <el-table-column label="计划时间" width="90" align="center"><template #default="{ row }">{{ fmt(row.planTime).slice(11, 16) }}</template></el-table-column>
        <el-table-column prop="customerName" label="客户" width="90" />
        <el-table-column prop="medicineName" label="药品" min-width="150" show-overflow-tooltip />
        <el-table-column prop="spec" label="规格" width="100" show-overflow-tooltip />
        <el-table-column prop="dose" label="剂量" width="80" align="center" />
        <el-table-column prop="frequencyCode" label="频次" width="65" align="center" />
        <el-table-column label="标识" width="85" align="center"><template #default="{ row }"><el-tag v-if="row.isSpecial === 1" type="danger" size="small">特殊药品</el-tag></template></el-table-column>
        <el-table-column label="状态" width="95" align="center"><template #default="{ row }"><el-tag size="small" :type="scheduleTag(row.status)">{{ scheduleText(row.status) }}</el-tag></template></el-table-column>
        <el-table-column prop="executedName" label="执行人" width="85" align="center"><template #default="{ row }">{{ row.executedName || '-' }}</template></el-table-column>
        <el-table-column prop="checkerName" label="复核人" width="85" align="center"><template #default="{ row }">{{ row.checkerName || '-' }}</template></el-table-column>
        <el-table-column prop="batchNo" label="批号" width="105" align="center"><template #default="{ row }">{{ row.batchNo || '-' }}</template></el-table-column>
        <el-table-column label="操作" width="150" align="center" fixed="right">
          <template #default="{ row }">
            <template v-if="row.status === 'PENDING'">
              <el-button link type="primary" @click="openAdminister(row)">执行给药</el-button>
              <el-button link type="warning" @click="refuse(row)">拒服</el-button>
            </template>
            <span v-else>-</span>
          </template>
        </el-table-column>
        <template #empty><el-empty description="当日暂无需执行的给药单" :image-size="60" /></template>
      </el-table>
    </el-card>

    <!-- 开具医嘱 -->
    <el-dialog v-model="orderVisible" title="开具医嘱（提交后等待药师审核）" width="520px" destroy-on-close>
      <el-form label-width="95px">
        <el-form-item label="客户" required>
          <el-select v-model="orderForm.customerId" filterable placeholder="请选择在住客户" style="width: 100%" @change="fillStayId">
            <el-option v-for="c in customers" :key="c.id" :label="c.customerName + '（' + c.roomNo + ' / ' + (c.bedNo || '-') + '）' + (c.allergyNote ? ' 注意:' + c.allergyNote : '')" :value="c.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="药品" required>
          <el-select v-model="orderForm.medicineId" filterable placeholder="请选择药品" style="width: 100%">
            <el-option v-for="m in medicines" :key="m.id" :label="m.name + ' ' + (m.spec || '') + '（库存 ' + m.stock + '）' + (m.isSpecial ? ' [特殊]' : '')" :value="m.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="每次剂量" required><el-input v-model.trim="orderForm.dose" placeholder="如 1片 / 5mg" /></el-form-item>
        <el-form-item label="频次" required>
          <el-select v-model="orderForm.frequencyCode" style="width: 100%">
            <el-option v-for="f in freqOptions" :key="f.code" :label="f.label" :value="f.code" />
          </el-select>
        </el-form-item>
        <el-form-item label="开始日期" required><el-date-picker v-model="orderForm.startDate" type="date" value-format="YYYY-MM-DD" style="width: 100%" /></el-form-item>
        <el-form-item label="结束日期"><el-date-picker v-model="orderForm.endDate" type="date" value-format="YYYY-MM-DD" placeholder="留空表示长期医嘱" style="width: 100%" /></el-form-item>
        <el-form-item label="开嘱医生"><el-input v-model.trim="orderForm.prescriberName" placeholder="填写实际开嘱医生姓名" /></el-form-item>
        <el-form-item label="备注"><el-input v-model.trim="orderForm.remark" /></el-form-item>
      </el-form>
      <template #footer><div class="dialog-footer"><el-button @click="orderVisible = false">取消</el-button><el-button type="primary" :loading="saving" @click="submitOrder">提交审核</el-button></div></template>
    </el-dialog>

    <!-- 批次入库 -->
    <el-dialog v-model="stockVisible" title="批次入库" width="460px" destroy-on-close>
      <el-form label-width="90px">
        <el-form-item label="药品" required>
          <el-select v-model="stockForm.medicineId" filterable placeholder="请选择药品" style="width: 100%">
            <el-option v-for="m in medicines" :key="m.id" :label="m.name + ' ' + (m.spec || '')" :value="m.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="批号" required><el-input v-model.trim="stockForm.batchNo" placeholder="如 B20261227" /></el-form-item>
        <el-form-item label="有效期" required><el-date-picker v-model="stockForm.expiryDate" type="date" value-format="YYYY-MM-DD" style="width: 100%" /></el-form-item>
        <el-form-item label="入库数量" required><el-input-number v-model="stockForm.quantity" :min="1" :step="1" style="width: 100%" /></el-form-item>
        <el-form-item label="备注"><el-input v-model.trim="stockForm.remark" /></el-form-item>
      </el-form>
      <template #footer><div class="dialog-footer"><el-button @click="stockVisible = false">取消</el-button><el-button type="primary" :loading="saving" @click="submitStockIn">确认入库</el-button></div></template>
    </el-dialog>

    <!-- 执行给药 -->
    <el-dialog v-model="adminVisible" title="执行给药" width="480px" destroy-on-close>
      <el-descriptions :column="1" border size="small" style="margin-bottom: 12px">
        <el-descriptions-item label="客户">{{ adminRow.customerName }}（{{ adminRow.roomNo || '-' }}）</el-descriptions-item>
        <el-descriptions-item label="药品">{{ adminRow.medicineName }} {{ adminRow.spec }}</el-descriptions-item>
        <el-descriptions-item label="计划/剂量">{{ fmt(adminRow.planTime) }} / {{ adminRow.dose }}</el-descriptions-item>
        <el-descriptions-item label="特殊药品"><el-tag v-if="adminRow.isSpecial === 1" type="danger" size="small">需双人复核</el-tag><span v-else>否</span></el-descriptions-item>
      </el-descriptions>
      <el-form label-width="100px">
        <el-form-item label="复核人" :required="adminRow.isSpecial === 1">
          <el-select v-model="adminForm.checkerId" filterable clearable placeholder="特殊药品必须选择另一名在岗人员" style="width: 100%">
            <el-option v-for="u in checkers" :key="u.id" :label="u.nickname + '（' + u.username + '）'" :value="u.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="备注"><el-input v-model.trim="adminForm.remark" placeholder="如服药反应、患者状态" /></el-form-item>
        <el-form-item label="过敏确认">
          <el-checkbox v-model="adminForm.overrideAllergy">患者注意事项/过敏信息涉及本品，已由医生确认可执行</el-checkbox>
        </el-form-item>
      </el-form>
      <div class="form-tip">只能在计划时间前 30 分钟至后 120 分钟内执行；库存按最早到期批次（FEFO）自动扣减并写入库存流水。</div>
      <template #footer><div class="dialog-footer"><el-button @click="adminVisible = false">取消</el-button><el-button type="primary" :loading="saving" @click="submitAdminister">确认执行</el-button></div></template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useStore } from 'vuex'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Search, Plus } from '@element-plus/icons-vue'
import { get, post, put } from '../api/request'
import { cleanParams, todayStr } from '../utils/format'

const store = useStore()
const roleId = computed(() => (store.state.user ? store.state.user.roleId : null))
const isPharmacist = computed(() => roleId.value === 10)
const tab = ref('orders')
const loading = ref(false)
const saving = ref(false)
const fmt = (v) => (v ? String(v).replace('T', ' ').slice(0, 16) : '-')

const reviewText = (s) => ({ PENDING: '待审核', APPROVED: '已通过', REJECTED: '已拒绝' }[s] || s)
const reviewTag = (s) => ({ PENDING: 'warning', APPROVED: 'success', REJECTED: 'danger' }[s] || 'info')
const scheduleStatuses = ['PENDING', 'ADMINISTERED', 'MISSED', 'REFUSED', 'CANCELLED']
const scheduleText = (s) => ({ PENDING: '待执行', ADMINISTERED: '已执行', MISSED: '漏服', REFUSED: '拒服', CANCELLED: '已取消' }[s] || s)
const scheduleTag = (s) => ({ PENDING: 'warning', ADMINISTERED: 'success', MISSED: 'danger', REFUSED: 'info', CANCELLED: 'info' }[s] || 'info')
const freqOptions = [
  { code: 'QD', label: 'QD 每日一次（08:00）' }, { code: 'BID', label: 'BID 每日两次（08:00/20:00）' },
  { code: 'TID', label: 'TID 每日三次（08:00/12:00/18:00）' }, { code: 'QID', label: 'QID 每日四次（08/12/16/20）' },
  { code: 'QN', label: 'QN 每晚一次（21:00）' }, { code: 'QOD', label: 'QOD 隔日一次（08:00）' }, { code: 'PRN', label: 'PRN 必要时（不自动生成给药单）' }
]

// ---------- 药师数据 ----------
const orders = ref([])
const orderQuery = reactive({ customerName: '', status: '', reviewStatus: '' })
const customers = ref([])
const medicines = ref([])
const loadOrders = async () => {
  loading.value = true
  try { orders.value = await get('/pharmacist/orders', cleanParams(orderQuery)) } catch (e) { /* ignore */ } finally { loading.value = false }
}
const loadRefData = async () => {
  try { customers.value = await get('/pharmacist/customers') } catch (e) { /* ignore */ }
  try { medicines.value = await get('/pharmacist/medicines') } catch (e) { /* ignore */ }
}
const orderVisible = ref(false)
const orderForm = reactive({ customerId: null, stayId: null, medicineId: null, dose: '', frequencyCode: 'QD', startDate: todayStr(), endDate: '', prescriberName: '', remark: '' })
const openOrderCreate = async () => {
  await loadRefData()
  Object.assign(orderForm, { customerId: null, stayId: null, medicineId: null, dose: '', frequencyCode: 'QD', startDate: todayStr(), endDate: '', prescriberName: store.state.user ? store.state.user.nickname : '', remark: '' })
  orderVisible.value = true
}
const fillStayId = (cid) => { const c = customers.value.find((x) => x.id === cid); orderForm.stayId = c ? c.stayId : null }
const submitOrder = async () => {
  if (!orderForm.customerId || !orderForm.medicineId || !orderForm.dose) { ElMessage.warning('请完整填写客户、药品与剂量'); return }
  saving.value = true
  try {
    await post('/pharmacist/orders', { ...orderForm })
    ElMessage.success('医嘱已开具，等待药师审核')
    orderVisible.value = false
    loadOrders()
  } catch (e) { /* ignore */ } finally { saving.value = false }
}
const reviewOrder = (row, approve) => {
  ElMessageBox.prompt(approve ? '审核意见（可选）' : '请填写拒绝原因', approve ? '审核通过' : '拒绝医嘱', { confirmButtonText: '确认', cancelButtonText: '取消', inputValue: approve ? '审核通过' : '' }).then(async ({ value }) => {
    try {
      await put(`/pharmacist/orders/${row.id}/review`, { approve, remark: value || '' })
      ElMessage.success(approve ? '审核通过，已生成未来 7 天给药单' : '已拒绝并停用该医嘱')
      loadOrders()
    } catch (e) { /* ignore */ }
  }).catch(() => {})
}
const stopOrder = (row) => {
  ElMessageBox.prompt('请输入停用原因（未执行的给药单将同步取消）', '停用医嘱', { confirmButtonText: '确认停用', cancelButtonText: '取消', inputValue: '疗程结束' }).then(async ({ value }) => {
    try { await put(`/pharmacist/orders/${row.id}/stop`, { reason: value || '停用' }); ElMessage.success('医嘱已停用'); loadOrders() } catch (e) { /* ignore */ }
  }).catch(() => {})
}

// ---------- 给药单（药师查看 / 护士执行） ----------
const schedules = ref([])
const scheduleDate = ref(todayStr())
const scheduleStatus = ref('')
const scheduleName = ref('')
const loadSchedules = async () => {
  loading.value = true
  try {
    const params = cleanParams({ date: scheduleDate.value, status: scheduleStatus.value, customerName: scheduleName.value })
    schedules.value = isPharmacist.value ? await get('/pharmacist/schedules', params) : await get('/nurse/medication-schedules', params)
  } catch (e) { /* ignore */ } finally { loading.value = false }
}

// ---------- 批次库存 ----------
const stockMedicineId = ref(null)
const batches = ref([])
const stockTxns = ref([])
const loadStock = async () => {
  loading.value = true
  try {
    const params = cleanParams({ medicineId: stockMedicineId.value })
    batches.value = await get('/pharmacist/batches', params)
    stockTxns.value = await get('/pharmacist/stock-txns', params)
    if (stockMedicineId.value) { try { medicines.value = await get('/pharmacist/medicines') } catch (e) { /* ignore */ } }
  } catch (e) { /* ignore */ } finally { loading.value = false }
}
const stockVisible = ref(false)
const stockForm = reactive({ medicineId: null, batchNo: '', expiryDate: '', quantity: 10, remark: '' })
const openStockIn = async () => {
  if (medicines.value.length === 0) await loadRefData()
  Object.assign(stockForm, { medicineId: stockMedicineId.value || null, batchNo: '', expiryDate: '', quantity: 10, remark: '' })
  stockVisible.value = true
}
const submitStockIn = async () => {
  if (!stockForm.medicineId || !stockForm.batchNo || !stockForm.expiryDate) { ElMessage.warning('请完整填写药品、批号与有效期'); return }
  saving.value = true
  try {
    await post('/pharmacist/batches/stock-in', { ...stockForm })
    ElMessage.success('批次入库成功')
    stockVisible.value = false
    loadStock()
  } catch (e) { /* ignore */ } finally { saving.value = false }
}

// ---------- 护士给药 ----------
const checkers = ref([])
const adminVisible = ref(false)
const adminRow = ref({})
const adminForm = reactive({ checkerId: null, remark: '', overrideAllergy: false })
const openAdminister = async (row) => {
  adminRow.value = row
  Object.assign(adminForm, { checkerId: null, remark: '', overrideAllergy: false })
  if (checkers.value.length === 0) { try { checkers.value = await get('/nurse/medication-checkers') } catch (e) { /* ignore */ } }
  adminVisible.value = true
}
const submitAdminister = async () => {
  saving.value = true
  try {
    await put(`/nurse/medication-schedules/${adminRow.value.id}/administer`, { ...adminForm })
    ElMessage.success('给药已执行，库存已按 FEFO 批次扣减')
    adminVisible.value = false
    loadSchedules()
  } catch (e) { /* ignore */ } finally { saving.value = false }
}
const refuse = (row) => {
  ElMessageBox.prompt('请填写拒服原因', '登记拒服', { confirmButtonText: '确认', cancelButtonText: '取消', inputValue: '患者拒绝服药' }).then(async ({ value }) => {
    try { await put(`/nurse/medication-schedules/${row.id}/refuse`, { remark: value || '患者拒绝服药' }); ElMessage.success('已登记拒服'); loadSchedules() } catch (e) { /* ignore */ }
  }).catch(() => {})
}

const onTabChange = (name) => {
  if (name === 'orders') loadOrders()
  if (name === 'schedules') loadSchedules()
  if (name === 'stock') loadStock()
}
onMounted(() => {
  if (isPharmacist.value) { loadOrders(); loadRefData() } else { loadSchedules() }
})
</script>

<style scoped>
.page-card { margin-bottom: 14px; }
.search-bar { display: flex; flex-wrap: wrap; gap: 10px; align-items: center; margin-bottom: 12px; }
.card-title { font-weight: 600; color: #1d2b3a; }
.sub-title { margin: 14px 0 8px; font-weight: 600; color: #1d2b3a; }
.form-tip { color: #909399; font-size: 12px; line-height: 1.6; margin-top: 6px; }
</style>
