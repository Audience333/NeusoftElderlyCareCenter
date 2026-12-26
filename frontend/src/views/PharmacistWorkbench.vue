<template>
  <div>
    <el-card shadow="never" class="page-card">
      <div class="page-banner">
        <div>
          <div class="banner-title">药房 / 用药管理</div>
          <div class="banner-sub">管理药品库存与效期、按医嘱制定用药计划、发药执行并记录用药情况（特殊药品需双人复核）</div>
        </div>
        <div class="alert-tags" v-if="alerts">
          <el-tag type="danger" effect="dark" round>库存不足 {{ alerts.lowStock.length }}</el-tag>
          <el-tag type="warning" effect="dark" round>近效期 {{ alerts.expiringSoon.length }}</el-tag>
          <el-tag type="danger" effect="plain" round>已过期 {{ alerts.expired.length }}</el-tag>
        </div>
      </div>
    </el-card>

    <el-card shadow="never">
      <el-tabs v-model="activeTab" @tab-change="onTabChange">
        <!-- 药品库存 -->
        <el-tab-pane label="药品库存" name="medicines">
          <div class="search-bar">
            <el-input v-model.trim="medQuery.name" placeholder="药品名称（模糊查询）" clearable @keyup.enter="loadMedicines" />
            <el-button type="primary" :icon="Search" @click="loadMedicines">查询</el-button>
            <div style="flex: 1"></div>
            <el-button type="primary" :icon="Plus" @click="openMedAdd">新增药品</el-button>
          </div>
          <el-table v-loading="medLoading" :data="medicines" stripe border>
            <el-table-column prop="name" label="药品名称" min-width="150" />
            <el-table-column prop="spec" label="规格" width="110" />
            <el-table-column prop="unit" label="单位" width="65" align="center" />
            <el-table-column label="库存" width="80" align="center"><template #default="{ row }"><span :class="row.lowStock === 1 ? 'num-danger' : 'num-normal'">{{ row.stock }}</span></template></el-table-column>
            <el-table-column prop="minStock" label="预警库存" width="85" align="center" />
            <el-table-column prop="expiryDate" label="有效期至" width="110" align="center" />
            <el-table-column label="库存/效期提醒" min-width="160">
              <template #default="{ row }">
                <el-tag v-if="row.lowStock === 1" type="danger" size="small" style="margin-right: 4px">库存不足</el-tag>
                <el-tag v-if="row.expired === 1" type="danger" size="small" style="margin-right: 4px">已过期</el-tag>
                <el-tag v-if="row.expiringSoon === 1" type="warning" size="small" style="margin-right: 4px">近效期</el-tag>
                <span v-if="row.lowStock !== 1 && row.expired !== 1 && row.expiringSoon !== 1" class="muted">正常</span>
              </template>
            </el-table-column>
            <el-table-column label="特殊药品" width="85" align="center"><template #default="{ row }"><el-tag v-if="row.isSpecial === 1" type="danger" effect="plain" size="small">特殊</el-tag><span v-else class="muted">否</span></template></el-table-column>
            <el-table-column prop="manufacturer" label="生产厂家" width="120" show-overflow-tooltip />
            <el-table-column label="操作" width="130" align="center" fixed="right">
              <template #default="{ row }">
                <el-button link type="primary" @click="openMedEdit(row)">编辑</el-button>
                <el-button link type="danger" @click="removeMedicine(row)">删除</el-button>
              </template>
            </el-table-column>
            <template #empty><el-empty description="暂无药品" /></template>
          </el-table>
        </el-tab-pane>

        <!-- 用药计划 -->
        <el-tab-pane label="用药计划" name="plans">
          <div class="search-bar">
            <el-input v-model.trim="planQuery.customerName" placeholder="客户姓名（模糊查询）" clearable @keyup.enter="loadPlans" />
            <el-select v-model="planQuery.status" placeholder="全部状态" clearable style="width: 120px" @change="loadPlans"><el-option label="执行中" value="执行中" /><el-option label="已停用" value="已停用" /></el-select>
            <el-button type="primary" :icon="Search" @click="loadPlans">查询</el-button>
            <div style="flex: 1"></div>
            <el-button type="primary" :icon="Plus" @click="openPlanAdd">新增用药计划</el-button>
          </div>
          <el-table v-loading="planLoading" :data="plans" stripe border>
            <el-table-column prop="customerName" label="客户姓名" width="95" />
            <el-table-column prop="roomNo" label="房间号" width="80" align="center" />
            <el-table-column prop="bedNo" label="床位号" width="90" align="center" />
            <el-table-column prop="medicineName" label="药品名称" min-width="140" />
            <el-table-column prop="dosage" label="用法用量" width="100" />
            <el-table-column prop="frequency" label="频次" width="95" />
            <el-table-column prop="startDate" label="开始日期" width="105" align="center" />
            <el-table-column prop="endDate" label="结束日期" width="105" align="center" />
            <el-table-column prop="doctorName" label="开嘱医生" width="90" align="center" />
            <el-table-column label="状态" width="85" align="center"><template #default="{ row }"><el-tag :type="row.status === '执行中' ? 'success' : 'info'">{{ row.status }}</el-tag></template></el-table-column>
            <el-table-column prop="remark" label="备注" min-width="110" show-overflow-tooltip />
            <el-table-column label="操作" width="130" align="center" fixed="right">
              <template #default="{ row }">
                <el-button v-if="row.status === '执行中'" link type="primary" @click="openDispense(row)">发药</el-button>
                <el-button v-if="row.status === '执行中'" link type="danger" @click="stopPlan(row)">停用</el-button>
              </template>
            </el-table-column>
            <template #empty><el-empty description="暂无用药计划" /></template>
          </el-table>
        </el-tab-pane>

        <!-- 用药记录 -->
        <el-tab-pane label="用药记录" name="records">
          <div class="search-bar">
            <el-input v-model.trim="recordQuery.customerName" placeholder="客户姓名（模糊查询）" clearable @keyup.enter="loadRecords" />
            <el-button type="primary" :icon="Search" @click="loadRecords">查询</el-button>
          </div>
          <el-table v-loading="recordLoading" :data="records" stripe border>
            <el-table-column prop="customerName" label="客户姓名" width="100" />
            <el-table-column prop="medicineName" label="药品名称" min-width="140" />
            <el-table-column prop="quantity" label="数量" width="70" align="center" />
            <el-table-column prop="administerTime" label="执行时间" width="165" align="center" />
            <el-table-column prop="administerName" label="发药人" width="95" align="center" />
            <el-table-column prop="checkerName" label="复核人" width="95" align="center"><template #default="{ row }">{{ row.checkerName || '-' }}</template></el-table-column>
            <el-table-column prop="status" label="状态" width="85" align="center" />
            <el-table-column prop="remark" label="备注" min-width="140" show-overflow-tooltip />
            <template #empty><el-empty description="暂无用药记录" /></template>
          </el-table>
        </el-tab-pane>
      </el-tabs>
    </el-card>

    <!-- 药品表单 -->
    <el-dialog v-model="medVisible" :title="medForm.id ? '编辑药品' : '新增药品'" width="560px" destroy-on-close>
      <el-form label-width="100px">
        <el-row :gutter="12">
          <el-col :span="12"><el-form-item label="药品名称" required><el-input v-model.trim="medForm.name" maxlength="100" /></el-form-item></el-col>
          <el-col :span="12"><el-form-item label="规格"><el-input v-model.trim="medForm.spec" maxlength="100" placeholder="如 5mg*7片" /></el-form-item></el-col>
          <el-col :span="12"><el-form-item label="单位"><el-input v-model.trim="medForm.unit" maxlength="20" placeholder="盒/瓶/支" /></el-form-item></el-col>
          <el-col :span="12"><el-form-item label="生产厂家"><el-input v-model.trim="medForm.manufacturer" maxlength="100" /></el-form-item></el-col>
          <el-col :span="12"><el-form-item label="库存数量" required><el-input-number v-model="medForm.stock" :min="0" style="width: 100%" /></el-form-item></el-col>
          <el-col :span="12"><el-form-item label="预警库存"><el-input-number v-model="medForm.minStock" :min="0" style="width: 100%" /></el-form-item></el-col>
          <el-col :span="12"><el-form-item label="有效期至"><el-date-picker v-model="medForm.expiryDate" type="date" value-format="YYYY-MM-DD" style="width: 100%" /></el-form-item></el-col>
          <el-col :span="12"><el-form-item label="特殊药品"><el-radio-group v-model="medForm.isSpecial"><el-radio :value="0">否</el-radio><el-radio :value="1">是</el-radio></el-radio-group></el-form-item></el-col>
          <el-col :span="24"><el-form-item label="备注"><el-input v-model.trim="medForm.remark" maxlength="255" /></el-form-item></el-col>
        </el-row>
      </el-form>
      <template #footer><div class="dialog-footer"><el-button @click="medVisible = false">取消</el-button><el-button type="primary" :loading="saving" @click="submitMed">保存</el-button></div></template>
    </el-dialog>

    <!-- 用药计划表单 -->
    <el-dialog v-model="planVisible" title="新增用药计划" width="560px" destroy-on-close>
      <el-form label-width="95px">
        <el-form-item label="用药客户" required>
          <el-select v-model="planForm.customerId" filterable placeholder="请选择客户" style="width: 100%">
            <el-option v-for="c in customers" :key="c.id" :label="c.customerName + '（' + c.roomNo + ' / ' + (c.bedNo || '-') + '）' + (c.allergyNote ? ' 注意：' + c.allergyNote : '')" :value="c.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="药品" required>
          <el-select v-model="planForm.medicineId" filterable placeholder="请选择药品" style="width: 100%">
            <el-option v-for="m in medicines" :key="m.id" :label="m.name + '（' + (m.spec || '-') + ' 库存' + m.stock + '）'" :value="m.id" :disabled="m.stock <= 0" />
          </el-select>
        </el-form-item>
        <el-row :gutter="12">
          <el-col :span="12"><el-form-item label="用法用量" required><el-input v-model.trim="planForm.dosage" maxlength="50" placeholder="如 1片" /></el-form-item></el-col>
          <el-col :span="12"><el-form-item label="给药频次" required><el-input v-model.trim="planForm.frequency" maxlength="50" placeholder="如 每日一次" /></el-form-item></el-col>
          <el-col :span="12"><el-form-item label="开始日期"><el-date-picker v-model="planForm.startDate" type="date" value-format="YYYY-MM-DD" style="width: 100%" /></el-form-item></el-col>
          <el-col :span="12"><el-form-item label="结束日期"><el-date-picker v-model="planForm.endDate" type="date" value-format="YYYY-MM-DD" style="width: 100%" /></el-form-item></el-col>
          <el-col :span="12"><el-form-item label="开嘱医生"><el-input v-model.trim="planForm.doctorName" maxlength="50" /></el-form-item></el-col>
        </el-row>
        <el-form-item label="备注"><el-input v-model.trim="planForm.remark" maxlength="255" placeholder="如 晨起服用" /></el-form-item>
      </el-form>
      <template #footer><div class="dialog-footer"><el-button @click="planVisible = false">取消</el-button><el-button type="primary" :loading="saving" @click="submitPlan">保存</el-button></div></template>
    </el-dialog>

    <!-- 发药 -->
    <el-dialog v-model="dispenseVisible" title="发药执行" width="520px" destroy-on-close>
      <el-descriptions :column="1" border size="small" style="margin-bottom: 14px">
        <el-descriptions-item label="客户">{{ dispenseRow.customerName }}（{{ dispenseRow.roomNo }} / {{ dispenseRow.bedNo }}）</el-descriptions-item>
        <el-descriptions-item label="过敏/注意事项"><span class="text-danger">{{ dispenseCustomerNote || '无特别记录' }}</span></el-descriptions-item>
        <el-descriptions-item label="医嘱药品">{{ dispenseRow.medicineName }}（{{ dispenseRow.spec }}，库存 {{ dispenseRow.stock }} {{ dispenseRow.unit }}）</el-descriptions-item>
        <el-descriptions-item label="用法用量">{{ dispenseRow.dosage }} · {{ dispenseRow.frequency }}</el-descriptions-item>
        <el-descriptions-item label="特殊药品" v-if="dispenseRow.isSpecial === 1"><el-tag type="danger">需双人复核</el-tag></el-descriptions-item>
      </el-descriptions>
      <el-form label-width="95px">
        <el-form-item label="发药数量" required><el-input-number v-model="dispenseForm.quantity" :min="1" :max="dispenseRow.stock" style="width: 100%" /></el-form-item>
        <el-form-item label="执行时间"><el-date-picker v-model="dispenseForm.administerTime" type="datetime" value-format="YYYY-MM-DD HH:mm:ss" style="width: 100%" /></el-form-item>
        <el-form-item v-if="dispenseRow.isSpecial === 1" label="复核人" required><el-input v-model.trim="dispenseForm.checkerName" maxlength="50" placeholder="特殊药品必须填写复核人姓名" /></el-form-item>
        <el-form-item label="备注"><el-input v-model.trim="dispenseForm.remark" maxlength="255" /></el-form-item>
      </el-form>
      <template #footer><div class="dialog-footer"><el-button @click="dispenseVisible = false">取消</el-button><el-button type="primary" :loading="saving" @click="submitDispense">确认发药</el-button></div></template>
    </el-dialog>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Search, Plus } from '@element-plus/icons-vue'
import { get, post, put, del } from '../api/request'
import { cleanParams } from '../utils/format'

const activeTab = ref('medicines')
const saving = ref(false)
const alerts = ref(null)

// 药品
const medLoading = ref(false)
const medicines = ref([])
const medQuery = reactive({ name: '' })
const loadMedicines = async () => {
  medLoading.value = true
  try { medicines.value = await get('/pharmacist/medicines', cleanParams(medQuery)) } catch (e) { /* ignore */ } finally { medLoading.value = false }
}
const loadAlerts = async () => { try { alerts.value = await get('/pharmacist/alerts') } catch (e) { /* ignore */ } }
const medVisible = ref(false)
const medForm = reactive({ id: null, name: '', spec: '', unit: '', stock: 0, minStock: 10, expiryDate: '', isSpecial: 0, manufacturer: '', remark: '' })
const openMedAdd = () => { Object.assign(medForm, { id: null, name: '', spec: '', unit: '盒', stock: 0, minStock: 10, expiryDate: '', isSpecial: 0, manufacturer: '', remark: '' }); medVisible.value = true }
const openMedEdit = (row) => { Object.assign(medForm, { id: row.id, name: row.name, spec: row.spec || '', unit: row.unit || '', stock: row.stock, minStock: row.minStock, expiryDate: row.expiryDate || '', isSpecial: row.isSpecial, manufacturer: row.manufacturer || '', remark: row.remark || '' }); medVisible.value = true }
const submitMed = async () => {
  if (!medForm.name) { ElMessage.warning('请输入药品名称'); return }
  saving.value = true
  try {
    await post('/pharmacist/medicines', { ...medForm })
    ElMessage.success('药品保存成功')
    medVisible.value = false
    loadMedicines(); loadAlerts()
  } catch (e) { /* ignore */ } finally { saving.value = false }
}
const removeMedicine = (row) => {
  ElMessageBox.confirm(`确定删除药品【${row.name}】吗？`, '删除确认', { confirmButtonText: '确定删除', cancelButtonText: '取消', type: 'warning' }).then(async () => {
    try { await del(`/pharmacist/medicines/${row.id}`); ElMessage.success('药品已删除'); loadMedicines(); loadAlerts() } catch (e) { /* ignore */ }
  }).catch(() => {})
}

// 客户
const customers = ref([])
const loadCustomers = async () => { try { customers.value = await get('/pharmacist/customers') } catch (e) { /* ignore */ } }

// 计划
const planLoading = ref(false)
const plans = ref([])
const planQuery = reactive({ customerName: '', status: '' })
const loadPlans = async () => {
  planLoading.value = true
  try { plans.value = await get('/pharmacist/plans', cleanParams(planQuery)) } catch (e) { /* ignore */ } finally { planLoading.value = false }
}
const planVisible = ref(false)
const planForm = reactive({ customerId: null, medicineId: null, dosage: '', frequency: '', startDate: '', endDate: '', doctorName: '', remark: '' })
const openPlanAdd = async () => {
  if (customers.value.length === 0) await loadCustomers()
  if (medicines.value.length === 0) await loadMedicines()
  Object.assign(planForm, { customerId: null, medicineId: null, dosage: '', frequency: '', startDate: new Date().toISOString().slice(0, 10), endDate: '', doctorName: '', remark: '' })
  planVisible.value = true
}
const submitPlan = async () => {
  if (!planForm.customerId || !planForm.medicineId || !planForm.dosage || !planForm.frequency) { ElMessage.warning('请填写客户、药品、用法用量和频次'); return }
  saving.value = true
  try {
    await post('/pharmacist/plans', { ...planForm })
    ElMessage.success('用药计划保存成功')
    planVisible.value = false
    loadPlans()
  } catch (e) { /* ignore */ } finally { saving.value = false }
}
const stopPlan = (row) => {
  ElMessageBox.confirm(`确定停用【${row.customerName}】的【${row.medicineName}】用药计划吗？`, '停用确认', { confirmButtonText: '确定停用', cancelButtonText: '取消', type: 'warning' }).then(async () => {
    try { await put(`/pharmacist/plans/${row.id}/stop`, {}); ElMessage.success('用药计划已停用'); loadPlans() } catch (e) { /* ignore */ }
  }).catch(() => {})
}

// 发药
const dispenseVisible = ref(false)
const dispenseRow = ref({})
const dispenseForm = reactive({ quantity: 1, administerTime: '', checkerName: '', remark: '' })
const dispenseCustomerNote = ref('')
const nowStr = () => { const d = new Date(); const p = (n) => String(n).padStart(2, '0'); return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())} ${p(d.getHours())}:${p(d.getMinutes())}:${p(d.getSeconds())}` }
const openDispense = async (row) => {
  if (customers.value.length === 0) await loadCustomers()
  dispenseRow.value = row
  const c = customers.value.find((x) => x.id === row.customerId)
  dispenseCustomerNote.value = c ? [c.allergyNote, c.healthNote].filter(Boolean).join('；') : ''
  Object.assign(dispenseForm, { quantity: 1, administerTime: nowStr(), checkerName: '', remark: '' })
  dispenseVisible.value = true
}
const submitDispense = async () => {
  if (dispenseRow.value.isSpecial === 1 && !dispenseForm.checkerName) { ElMessage.warning('特殊药品需填写复核人'); return }
  saving.value = true
  try {
    await post('/pharmacist/records', { planId: dispenseRow.value.id, ...dispenseForm })
    ElMessage.success('发药执行成功，库存已扣减')
    dispenseVisible.value = false
    loadPlans(); loadMedicines(); loadAlerts(); loadRecords()
  } catch (e) { /* ignore */ } finally { saving.value = false }
}

// 记录
const recordLoading = ref(false)
const records = ref([])
const recordQuery = reactive({ customerName: '' })
const loadRecords = async () => {
  recordLoading.value = true
  try { records.value = await get('/pharmacist/records', cleanParams(recordQuery)) } catch (e) { /* ignore */ } finally { recordLoading.value = false }
}

const onTabChange = (name) => {
  if (name === 'medicines') loadMedicines()
  else if (name === 'plans') { loadPlans(); loadMedicines(); loadCustomers() }
  else if (name === 'records') loadRecords()
}
onMounted(() => { loadMedicines(); loadAlerts(); loadCustomers(); loadPlans(); loadRecords() })
</script>

<style scoped>
.page-banner { display: flex; justify-content: space-between; align-items: center; gap: 12px; flex-wrap: wrap; }
.banner-title { font-size: 18px; font-weight: 700; color: #1d2b3a; }
.banner-sub { margin-top: 5px; color: #909399; font-size: 13px; }
.alert-tags { display: flex; gap: 8px; flex-wrap: wrap; }
.num-danger { color: #f56c6c; font-weight: 700; }
.num-normal { color: #67c23a; font-weight: 700; }
.text-danger { color: #f56c6c; font-weight: 600; }
</style>
