<template>
  <div>
    <el-card shadow="never" class="page-card" v-if="user">
      <div class="workbench-banner">
        <div>
          <div class="banner-title">护理工作台</div>
          <div class="banner-sub">当前账号：{{ user.nickname }}（{{ user.username }}）</div>
        </div>
        <el-tag type="success" effect="dark" round>数据范围：{{ scopeText }}</el-tag>
      </div>
    </el-card>

    <el-card shadow="never">
      <el-tabs v-model="activeTab" @tab-change="onTabChange">
        <!-- 服务客户 -->
        <el-tab-pane label="服务客户" name="customers">
          <div class="search-bar">
            <el-input v-model.trim="customerQuery.name" placeholder="客户姓名（模糊查询）" clearable @keyup.enter="loadCustomers" />
            <el-button type="primary" :icon="Search" @click="loadCustomers">查询</el-button>
            <el-button :icon="RefreshLeft" @click="resetCustomers">重置</el-button>
            <div style="flex: 1"></div>
            <span class="muted">仅显示您负责范围内（{{ scopeText }}）的在住客户</span>
          </div>
          <el-table v-loading="customerLoading" :data="customers" stripe border>
            <el-table-column prop="customerName" label="客户姓名" width="110" />
            <el-table-column label="性别" width="70" align="center"><template #default="{ row }">{{ genderText(row.customerSex) }}</template></el-table-column>
            <el-table-column prop="customerAge" label="年龄" width="70" align="center" />
            <el-table-column prop="roomNo" label="房间号" width="90" align="center" />
            <el-table-column prop="bedNo" label="床位号" width="100" align="center" />
            <el-table-column prop="levelName" label="护理级别" width="100" align="center"><template #default="{ row }">{{ row.levelName || '未设置' }}</template></el-table-column>
            <el-table-column label="老人类型" width="100" align="center">
              <template #default="{ row }"><el-tag :type="row.nursing ? 'primary' : 'info'" effect="plain">{{ row.nursing ? '护理老人' : '自理老人' }}</el-tag></template>
            </el-table-column>
            <el-table-column prop="contactTel" label="联系电话" width="130" />
            <el-table-column prop="expirationDate" label="合同到期" width="115" align="center" />
            <el-table-column label="操作" width="130" align="center" fixed="right">
              <template #default="{ row }"><el-button type="primary" size="small" :icon="FirstAidKit" @click="openCare(row)">护理详情</el-button></template>
            </el-table-column>
            <template #empty><el-empty description="负责范围内暂无客户" /></template>
          </el-table>
        </el-tab-pane>

        <!-- 护理记录审核 -->
        <el-tab-pane label="护理记录审核" name="records">
          <div class="search-bar">
            <el-input v-model.trim="recordQuery.customerName" placeholder="客户姓名（模糊查询）" clearable @keyup.enter="loadRecords" />
            <el-select v-model="recordQuery.auditStatus" placeholder="审核状态" clearable style="width: 150px">
              <el-option label="待审核" :value="0" /><el-option label="通过" :value="1" /><el-option label="退回" :value="2" />
            </el-select>
            <el-button type="primary" :icon="Search" @click="loadRecords">查询</el-button>
            <el-button :icon="RefreshLeft" @click="resetRecords">重置</el-button>
          </div>
          <el-table v-loading="recordLoading" :data="records" stripe border>
            <el-table-column prop="customerName" label="客户姓名" width="100" />
            <el-table-column prop="itemName" label="护理项目" width="110" />
            <el-table-column label="护理时间" width="165" align="center"><template #default="{ row }">{{ formatDateTime(row.nursingTime) }}</template></el-table-column>
            <el-table-column prop="nursingContent" label="护理内容" min-width="160" show-overflow-tooltip />
            <el-table-column prop="nursingCount" label="数量" width="70" align="center" />
            <el-table-column prop="userName" label="护工" width="90" align="center" />
            <el-table-column label="审核状态" width="100" align="center">
              <template #default="{ row }"><el-tag :type="auditStatusTag(row.auditStatus)">{{ auditStatusText(row.auditStatus) }}</el-tag></template>
            </el-table-column>
            <el-table-column prop="auditBy" label="审核人" width="90" align="center"><template #default="{ row }">{{ row.auditBy || '-' }}</template></el-table-column>
            <el-table-column prop="auditRemark" label="审核意见" min-width="130" show-overflow-tooltip><template #default="{ row }">{{ row.auditRemark || '-' }}</template></el-table-column>
            <el-table-column label="操作" width="100" align="center" fixed="right">
              <template #default="{ row }"><el-button type="primary" size="small" :icon="Stamp" @click="openAudit(row)">审核</el-button></template>
            </el-table-column>
            <template #empty><el-empty description="暂无护理记录" /></template>
          </el-table>
        </el-tab-pane>

        <!-- 异常事件 -->
        <el-tab-pane label="异常事件" name="events">
          <div class="search-bar">
            <el-select v-model="eventStatus" placeholder="全部状态" clearable style="width: 150px" @change="loadEvents">
              <el-option label="待处理" value="待处理" /><el-option label="处理中" value="处理中" /><el-option label="已处理" value="已处理" /><el-option label="已关闭" value="已关闭" />
            </el-select>
            <el-button type="primary" :icon="Search" @click="loadEvents">查询</el-button>
            <div style="flex: 1"></div>
            <el-button type="danger" :icon="Warning" @click="openEventAdd">上报异常事件</el-button>
          </div>
          <el-table v-loading="eventLoading" :data="events" stripe border>
            <el-table-column prop="customerName" label="客户姓名" width="100" />
            <el-table-column prop="roomNo" label="房间号" width="85" align="center" />
            <el-table-column prop="eventType" label="事件类型" width="120" />
            <el-table-column label="严重程度" width="95" align="center"><template #default="{ row }"><el-tag :type="severityTag(row.severity)" effect="plain">{{ row.severity }}</el-tag></template></el-table-column>
            <el-table-column prop="description" label="事件描述" min-width="190" show-overflow-tooltip />
            <el-table-column label="状态" width="90" align="center"><template #default="{ row }"><el-tag :type="eventStatusTag(row.status)">{{ row.status }}</el-tag></template></el-table-column>
            <el-table-column prop="creatorName" label="上报人" width="90" align="center" />
            <el-table-column prop="handlerName" label="处理人" width="90" align="center"><template #default="{ row }">{{ row.handlerName || '-' }}</template></el-table-column>
            <el-table-column prop="handleResult" label="处理结果" min-width="150" show-overflow-tooltip><template #default="{ row }">{{ row.handleResult || '-' }}</template></el-table-column>
            <el-table-column label="操作" width="90" align="center" fixed="right">
              <template #default="{ row }"><el-button link type="primary" :disabled="row.status === '已关闭'" @click="openEventHandle(row)">处置</el-button></template>
            </el-table-column>
            <template #empty><el-empty description="暂无异常事件" /></template>
          </el-table>
        </el-tab-pane>

        <!-- 提醒 -->
        <el-tab-pane label="提醒事项" name="reminders">
          <div v-loading="reminderLoading">
            <div class="section-title">合同到期提醒（60 天内）</div>
            <el-table :data="reminders.expiringContracts" stripe border size="small">
              <el-table-column prop="customerName" label="客户姓名" width="110" />
              <el-table-column prop="roomNo" label="房间号" width="90" align="center" />
              <el-table-column prop="bedNo" label="床位号" width="100" align="center" />
              <el-table-column prop="expirationDate" label="合同到期日" width="120" align="center" />
              <el-table-column label="剩余天数" width="100" align="center"><template #default="{ row }"><span class="num-danger">{{ row.daysLeft }}</span></template></el-table-column>
              <template #empty><el-empty description="近 60 天暂无合同到期客户" :image-size="60" /></template>
            </el-table>

            <div class="section-title" style="margin-top: 18px">异常护理项目（到期或欠费）</div>
            <el-table :data="reminders.abnormalItems" stripe border size="small" max-height="300">
              <el-table-column prop="customerName" label="客户姓名" width="110" />
              <el-table-column prop="itemName" label="护理项目" width="130" />
              <el-table-column prop="maturityTime" label="到期日期" width="120" align="center" />
              <el-table-column prop="nurseNumber" label="剩余数量" width="100" align="center" />
              <el-table-column label="状态" width="150">
                <template #default="{ row }">
                  <el-tag v-if="row.expired == 1" type="danger" size="small" style="margin-right: 4px">到期</el-tag>
                  <el-tag v-if="row.arrears == 1" type="danger" size="small">欠费</el-tag>
                </template>
              </el-table-column>
              <template #empty><el-empty description="暂无异常护理项目" :image-size="60" /></template>
            </el-table>

            <div class="section-title" style="margin-top: 18px">待跟进异常事件</div>
            <el-table :data="reminders.pendingEvents" stripe border size="small">
              <el-table-column prop="customerName" label="客户姓名" width="110" />
              <el-table-column prop="eventType" label="事件类型" width="120" />
              <el-table-column prop="severity" label="严重程度" width="95" align="center" />
              <el-table-column prop="description" label="事件描述" min-width="200" show-overflow-tooltip />
              <el-table-column prop="status" label="状态" width="90" align="center" />
              <el-table-column prop="createTime" label="上报时间" width="160" align="center" />
              <template #empty><el-empty description="暂无待跟进异常事件" :image-size="60" /></template>
            </el-table>
          </div>
        </el-tab-pane>
      </el-tabs>
    </el-card>

    <!-- 护理详情 -->
    <el-dialog v-model="careVisible" :title="'护理详情 - ' + current.customerName" width="1000px" destroy-on-close top="6vh">
      <el-descriptions :column="3" border size="small" style="margin-bottom: 14px">
        <el-descriptions-item label="客户姓名">{{ current.customerName }}</el-descriptions-item>
        <el-descriptions-item label="性别/年龄">{{ genderText(current.customerSex) }} / {{ current.customerAge }}岁</el-descriptions-item>
        <el-descriptions-item label="房间/床位">{{ current.roomNo }} / {{ current.bedNo }}</el-descriptions-item>
        <el-descriptions-item label="护理级别">{{ current.levelName || '未设置' }}</el-descriptions-item>
        <el-descriptions-item label="健康管家">{{ current.userName || '未分配' }}</el-descriptions-item>
        <el-descriptions-item label="合同到期">{{ current.expirationDate }}</el-descriptions-item>
      </el-descriptions>
      <div class="toolbar">
        <div class="section-title" style="margin-bottom: 0">护理计划 / 已购护理项目</div>
        <el-button type="primary" size="small" :icon="Plus" @click="openAddItem">添加护理项目</el-button>
      </div>
      <el-table v-loading="careLoading" :data="careItems" stripe border size="small" max-height="360">
        <el-table-column prop="itemName" label="护理项目" width="115" />
        <el-table-column prop="servicePrice" label="价格" width="95" align="center" />
        <el-table-column prop="buyTime" label="购买日期" width="110" align="center" />
        <el-table-column prop="maturityTime" label="到期日期" width="110" align="center" />
        <el-table-column label="剩余数量" width="90" align="center"><template #default="{ row }"><span :class="row.nurseNumber <= 0 ? 'num-danger' : 'num-normal'">{{ row.nurseNumber }}</span></template></el-table-column>
        <el-table-column label="状态" min-width="140">
          <template #default="{ row }"><el-tag v-for="t in row.statusList" :key="t" :type="t === '到期' || t === '欠费' ? 'danger' : 'success'" size="small" style="margin-right: 4px">{{ t }}</el-tag></template>
        </el-table-column>
        <el-table-column label="操作" width="85" align="center">
          <template #default="{ row }"><el-button link type="danger" @click="removeCareItem(row)">移除</el-button></template>
        </el-table-column>
        <template #empty><el-empty description="该客户暂无护理项目，可点击上方按钮添加" :image-size="60" /></template>
      </el-table>
      <template #footer><div class="dialog-footer"><el-button type="primary" @click="careVisible = false">关闭</el-button></div></template>
    </el-dialog>

    <!-- 添加护理项目 -->
    <el-dialog v-model="addItemVisible" title="添加护理项目到护理计划" width="780px" append-to-body destroy-on-close>
      <div class="search-bar">
        <el-input v-model.trim="availableQuery.name" placeholder="护理项目名称（模糊查询）" clearable style="width: 220px" @keyup.enter="loadAvailable" />
        <el-button :icon="Search" @click="loadAvailable">查询</el-button>
      </div>
      <el-table v-loading="availableLoading" :data="availableItems" stripe border size="small" max-height="360">
        <el-table-column prop="serialNumber" label="项目编号" width="110" />
        <el-table-column prop="nursingName" label="项目名称" width="130" />
        <el-table-column prop="servicePrice" label="价格" width="100" align="center" />
        <el-table-column label="执行周期/次数" width="120" align="center"><template #default="{ row }">{{ row.executionCycle || '-' }} / {{ row.executionTimes || '-' }}次</template></el-table-column>
        <el-table-column prop="message" label="描述" min-width="140" show-overflow-tooltip />
        <el-table-column label="操作" width="90" align="center"><template #default="{ row }"><el-button type="primary" size="small" @click="addCareItem(row)">添加</el-button></template></el-table-column>
        <template #empty><el-empty description="没有可添加的启用护理项目" :image-size="60" /></template>
      </el-table>
      <div class="form-tip" style="margin-top: 8px">添加后默认数量为 1、购买日期为当天、到期日期为 3 个月后。</div>
      <template #footer><div class="dialog-footer"><el-button @click="addItemVisible = false">关闭</el-button></div></template>
    </el-dialog>

    <!-- 护理记录审核 -->
    <el-dialog v-model="auditVisible" title="护理记录审核" width="480px" destroy-on-close>
      <el-descriptions :column="1" border size="small" style="margin-bottom: 14px">
        <el-descriptions-item label="客户">{{ auditRow.customerName }}</el-descriptions-item>
        <el-descriptions-item label="护理项目">{{ auditRow.itemName }} × {{ auditRow.nursingCount }}</el-descriptions-item>
        <el-descriptions-item label="护理时间">{{ formatDateTime(auditRow.nursingTime) }}</el-descriptions-item>
        <el-descriptions-item label="护理内容">{{ auditRow.nursingContent || '-' }}</el-descriptions-item>
      </el-descriptions>
      <el-form label-width="90px">
        <el-form-item label="审核结果" required>
          <el-radio-group v-model="auditForm.auditStatus"><el-radio :value="1">通过</el-radio><el-radio :value="2">退回</el-radio></el-radio-group>
        </el-form-item>
        <el-form-item label="审核意见">
          <el-input v-model.trim="auditForm.auditRemark" type="textarea" :rows="3" maxlength="255" placeholder="请输入审核意见（退回时建议填写原因）" />
        </el-form-item>
      </el-form>
      <template #footer><div class="dialog-footer"><el-button @click="auditVisible = false">取消</el-button><el-button type="primary" :loading="saving" @click="submitAudit">提交审核</el-button></div></template>
    </el-dialog>

    <!-- 上报异常事件 -->
    <el-dialog v-model="eventAddVisible" title="上报异常事件" width="520px" destroy-on-close>
      <el-form ref="eventFormRef" :model="eventForm" :rules="eventRules" label-width="95px">
        <el-form-item label="客户" prop="customerId">
          <el-select v-model="eventForm.customerId" placeholder="请选择负责范围内的客户" filterable style="width: 100%">
            <el-option v-for="c in customers" :key="c.id" :label="c.customerName + '（' + c.roomNo + ' / ' + (c.bedNo || '-') + '）'" :value="c.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="事件类型" prop="eventType">
          <el-select v-model="eventForm.eventType" placeholder="请选择或输入" filterable allow-create default-first-option style="width: 100%">
            <el-option v-for="t in ['生命体征异常', '跌倒/坠床', '皮肤异常', '情绪异常', '饮食异常', '其他']" :key="t" :label="t" :value="t" />
          </el-select>
        </el-form-item>
        <el-form-item label="严重程度" prop="severity">
          <el-radio-group v-model="eventForm.severity"><el-radio value="一般">一般</el-radio><el-radio value="重要">重要</el-radio><el-radio value="紧急">紧急</el-radio></el-radio-group>
        </el-form-item>
        <el-form-item label="事件描述" prop="description">
          <el-input v-model.trim="eventForm.description" type="textarea" :rows="4" maxlength="500" placeholder="请详细描述异常情况及已采取的措施" />
        </el-form-item>
      </el-form>
      <template #footer><div class="dialog-footer"><el-button @click="eventAddVisible = false">取消</el-button><el-button type="danger" :loading="saving" @click="submitEvent">上报事件</el-button></div></template>
    </el-dialog>

    <!-- 异常事件处置 -->
    <el-dialog v-model="eventHandleVisible" title="异常事件处置" width="500px" destroy-on-close>
      <el-descriptions :column="1" border size="small" style="margin-bottom: 14px">
        <el-descriptions-item label="客户">{{ eventRow.customerName }}（{{ eventRow.roomNo }}房间）</el-descriptions-item>
        <el-descriptions-item label="事件">{{ eventRow.eventType }} · {{ eventRow.severity }}</el-descriptions-item>
        <el-descriptions-item label="描述">{{ eventRow.description }}</el-descriptions-item>
      </el-descriptions>
      <el-form label-width="95px">
        <el-form-item label="处置状态" required>
          <el-radio-group v-model="eventForm2.status"><el-radio value="处理中">处理中</el-radio><el-radio value="已处理">已处理</el-radio></el-radio-group>
        </el-form-item>
        <el-form-item label="处理结果" required>
          <el-input v-model.trim="eventForm2.handleResult" type="textarea" :rows="3" maxlength="500" placeholder="请填写处理措施和结果" />
        </el-form-item>
      </el-form>
      <template #footer><div class="dialog-footer"><el-button @click="eventHandleVisible = false">取消</el-button><el-button type="primary" :loading="saving" @click="submitHandleEvent">保存处置</el-button></div></template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useStore } from 'vuex'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Search, RefreshLeft, FirstAidKit, Stamp, Warning, Plus } from '@element-plus/icons-vue'
import { get, post, put, del } from '../api/request'
import { addMonthsStr, cleanParams, formatDateTime, genderText, todayStr } from '../utils/format'

const store = useStore()
const user = computed(() => store.state.user)
const scopeText = computed(() => {
  const u = store.state.user || {}
  if (u.scopeType === 'FLOOR') return u.scopeValue || '指定楼层'
  return '全机构'
})
const activeTab = ref('customers')
const onTabChange = (name) => {
  if (name === 'customers') loadCustomers()
  else if (name === 'records') loadRecords()
  else if (name === 'events') loadEvents()
  else if (name === 'reminders') loadReminders()
}

// 客户
const customerLoading = ref(false)
const customers = ref([])
const customerQuery = reactive({ name: '' })
const loadCustomers = async () => {
  customerLoading.value = true
  try { customers.value = await get('/nurse/customers', cleanParams(customerQuery)) } catch (e) { /* ignore */ } finally { customerLoading.value = false }
}
const resetCustomers = () => { customerQuery.name = ''; loadCustomers() }

// 护理详情
const careVisible = ref(false)
const careLoading = ref(false)
const current = ref({})
const careItems = ref([])
const loadCare = async () => {
  careLoading.value = true
  try {
    const data = await get(`/nurse/customers/${current.value.id}/care`)
    careItems.value = data.items || []
  } catch (e) { /* ignore */ } finally { careLoading.value = false }
}
const openCare = (row) => { current.value = row; careItems.value = []; careVisible.value = true; loadCare() }
const removeCareItem = (row) => {
  ElMessageBox.confirm(`确定将护理项目【${row.itemName}】从客户【${current.value.customerName}】的护理计划中移除吗？`, '移除确认', {
    confirmButtonText: '确定移除', cancelButtonText: '取消', type: 'warning'
  }).then(async () => {
    try {
      await del(`/nurse/customers/${current.value.id}/items/${row.id}`)
      ElMessage.success('护理项目已移除')
      loadCare()
    } catch (e) { /* ignore */ }
  }).catch(() => {})
}

// 添加护理项目
const addItemVisible = ref(false)
const availableLoading = ref(false)
const availableItems = ref([])
const availableQuery = reactive({ name: '' })
const loadAvailable = async () => {
  availableLoading.value = true
  try { availableItems.value = await get(`/nurse/customers/${current.value.id}/available-items`, cleanParams(availableQuery)) } catch (e) { availableItems.value = [] } finally { availableLoading.value = false }
}
const openAddItem = () => { availableQuery.name = ''; availableItems.value = []; addItemVisible.value = true; loadAvailable() }
const addCareItem = async (row) => {
  saving.value = true
  try {
    await post(`/nurse/customers/${current.value.id}/items`, { itemId: row.id, nurseNumber: 1, maturityTime: addMonthsStr(todayStr(), 3) })
    ElMessage.success('护理项目已添加到护理计划')
    loadAvailable()
    loadCare()
    loadReminders()
  } catch (e) { /* ignore */ } finally { saving.value = false }
}

// 护理记录
const recordLoading = ref(false)
const records = ref([])
const recordQuery = reactive({ customerName: '', auditStatus: '' })
const loadRecords = async () => {
  recordLoading.value = true
  try { records.value = await get('/nurse/records', cleanParams(recordQuery)) } catch (e) { /* ignore */ } finally { recordLoading.value = false }
}
const resetRecords = () => { recordQuery.customerName = ''; recordQuery.auditStatus = ''; loadRecords() }
const auditStatusText = (s) => ({ 0: '待审核', 1: '通过', 2: '退回' }[s] ?? '待审核')
const auditStatusTag = (s) => ({ 0: 'warning', 1: 'success', 2: 'danger' }[s] ?? 'warning')
const auditVisible = ref(false)
const auditRow = ref({})
const auditForm = reactive({ auditStatus: 1, auditRemark: '' })
const saving = ref(false)
const openAudit = (row) => { auditRow.value = row; auditForm.auditStatus = 1; auditForm.auditRemark = row.auditRemark || ''; auditVisible.value = true }
const submitAudit = async () => {
  if (auditForm.auditStatus === 2 && !auditForm.auditRemark) {
    ElMessage.warning('退回时请填写审核意见')
    return
  }
  saving.value = true
  try {
    await put(`/nurse/records/${auditRow.value.id}/audit`, { ...auditForm })
    ElMessage.success('护理记录审核完成')
    auditVisible.value = false
    loadRecords()
  } catch (e) { /* ignore */ } finally { saving.value = false }
}

// 异常事件
const eventLoading = ref(false)
const events = ref([])
const eventStatus = ref('')
const loadEvents = async () => {
  eventLoading.value = true
  try { events.value = await get('/nurse/events', cleanParams({ status: eventStatus.value })) } catch (e) { /* ignore */ } finally { eventLoading.value = false }
}
const severityTag = (s) => ({ 一般: 'info', 重要: 'warning', 紧急: 'danger' }[s] || 'info')
const eventStatusTag = (s) => ({ 待处理: 'warning', 处理中: 'primary', 已处理: 'success', 已关闭: 'info' }[s] || 'info')
const eventAddVisible = ref(false)
const eventFormRef = ref()
const eventForm = reactive({ customerId: null, eventType: '', severity: '一般', description: '' })
const eventRules = {
  customerId: [{ required: true, message: '请选择客户', trigger: 'change' }],
  eventType: [{ required: true, message: '请选择或输入事件类型', trigger: 'change' }],
  severity: [{ required: true, message: '请选择严重程度', trigger: 'change' }],
  description: [{ required: true, message: '请填写事件描述', trigger: 'blur' }]
}
const openEventAdd = async () => {
  if (customers.value.length === 0) await loadCustomers()
  eventForm.customerId = null
  eventForm.eventType = ''
  eventForm.severity = '一般'
  eventForm.description = ''
  eventAddVisible.value = true
}
const submitEvent = () => {
  eventFormRef.value.validate(async (valid) => {
    if (!valid) return
    saving.value = true
    try {
      await post('/nurse/events', { ...eventForm })
      ElMessage.success('异常事件已上报')
      eventAddVisible.value = false
      loadEvents()
    } catch (e) { /* ignore */ } finally { saving.value = false }
  })
}
const eventHandleVisible = ref(false)
const eventRow = ref({})
const eventForm2 = reactive({ status: '处理中', handleResult: '' })
const openEventHandle = (row) => { eventRow.value = row; eventForm2.status = row.status === '待处理' ? '处理中' : '已处理'; eventForm2.handleResult = row.handleResult || ''; eventHandleVisible.value = true }
const submitHandleEvent = async () => {
  if (eventForm2.status === '已处理' && !eventForm2.handleResult) {
    ElMessage.warning('请填写处理结果')
    return
  }
  saving.value = true
  try {
    await put(`/nurse/events/${eventRow.value.id}`, { ...eventForm2 })
    ElMessage.success('异常事件处置已更新')
    eventHandleVisible.value = false
    loadEvents()
  } catch (e) { /* ignore */ } finally { saving.value = false }
}

// 提醒
const reminderLoading = ref(false)
const reminders = reactive({ expiringContracts: [], abnormalItems: [], pendingEvents: [] })
const loadReminders = async () => {
  reminderLoading.value = true
  try { Object.assign(reminders, await get('/nurse/reminders')) } catch (e) { /* ignore */ } finally { reminderLoading.value = false }
}

onMounted(loadCustomers)
</script>

<style scoped>
.workbench-banner {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
}
.banner-title {
  font-size: 18px;
  font-weight: 700;
  color: #1d2b3a;
}
.banner-sub {
  margin-top: 5px;
  color: #909399;
  font-size: 13px;
}
.toolbar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 10px;
}
.section-title {
  font-weight: 600;
  color: #1d2b3a;
  margin-bottom: 8px;
  padding-left: 8px;
  border-left: 3px solid #409eff;
}
.num-danger { color: #f56c6c; font-weight: 700; }
.num-normal { color: #67c23a; font-weight: 700; }
</style>
