<template>
  <div>
    <el-card shadow="never" class="page-card">
      <div class="page-banner">
        <div>
          <div class="banner-title">入住评估工作台</div>
          <div class="banner-sub">管理意向客户与跟进、完成入住评估并推荐护理级别、查看空余床位与合同到期提醒</div>
        </div>
      </div>
    </el-card>

    <el-card shadow="never">
      <el-tabs v-model="activeTab" @tab-change="onTabChange">
        <!-- 意向客户 -->
        <el-tab-pane label="意向客户" name="leads">
          <div class="search-bar">
            <el-input v-model.trim="leadQuery.name" placeholder="客户姓名（模糊查询）" clearable @keyup.enter="loadLeads" />
            <el-select v-model="leadQuery.status" placeholder="全部状态" clearable style="width: 130px" @change="loadLeads">
              <el-option v-for="s in leadStatuses" :key="s" :label="s" :value="s" />
            </el-select>
            <el-button type="primary" :icon="Search" @click="loadLeads">查询</el-button>
            <el-button :icon="RefreshLeft" @click="() => { leadQuery.name = ''; leadQuery.status = ''; loadLeads() }">重置</el-button>
            <div style="flex: 1"></div>
            <el-button type="primary" :icon="Plus" @click="openLeadAdd">新增意向客户</el-button>
          </div>
          <el-table v-loading="leadLoading" :data="leads" stripe border>
            <el-table-column prop="name" label="姓名" width="95" />
            <el-table-column prop="phone" label="联系电话" width="125" />
            <el-table-column prop="age" label="年龄" width="65" align="center" />
            <el-table-column label="性别" width="65" align="center"><template #default="{ row }">{{ row.sex === 1 ? '女' : row.sex === 0 ? '男' : '-' }}</template></el-table-column>
            <el-table-column prop="source" label="来源" width="110" />
            <el-table-column label="意向等级" width="90" align="center"><template #default="{ row }"><el-tag :type="row.intentionLevel === '高' ? 'danger' : row.intentionLevel === '中' ? 'warning' : 'info'" effect="plain">{{ row.intentionLevel }}</el-tag></template></el-table-column>
            <el-table-column label="跟进状态" width="95" align="center"><template #default="{ row }"><el-tag :type="row.status === '已入住' ? 'success' : row.status === '已流失' ? 'info' : 'primary'">{{ row.status }}</el-tag></template></el-table-column>
            <el-table-column prop="nextFollowTime" label="下次跟进" width="110" align="center"><template #default="{ row }">{{ row.nextFollowTime || '-' }}</template></el-table-column>
            <el-table-column prop="remark" label="备注" min-width="160" show-overflow-tooltip />
            <el-table-column label="操作" width="190" align="center" fixed="right">
              <template #default="{ row }">
                <el-button link type="primary" @click="openAssessForLead(row)">去评估</el-button>
                <el-button link type="primary" @click="openLeadEdit(row)">编辑</el-button>
                <el-button link type="danger" @click="removeLead(row)">删除</el-button>
              </template>
            </el-table-column>
            <template #empty><el-empty description="暂无意向客户" /></template>
          </el-table>
        </el-tab-pane>

        <!-- 入住评估 -->
        <el-tab-pane label="入住评估" name="assessments">
          <div class="search-bar">
            <el-input v-model.trim="assessQuery.elderName" placeholder="老人姓名（模糊查询）" clearable @keyup.enter="loadAssessments" />
            <el-button type="primary" :icon="Search" @click="loadAssessments">查询</el-button>
            <div style="flex: 1"></div>
            <el-button type="primary" :icon="Plus" @click="openAssessAdd">新增评估</el-button>
          </div>
          <el-table v-loading="assessLoading" :data="assessments" stripe border>
            <el-table-column prop="elderName" label="老人姓名" width="95" />
            <el-table-column prop="age" label="年龄" width="60" align="center" />
            <el-table-column prop="assessDate" label="评估日期" width="105" align="center" />
            <el-table-column label="自理能力" width="85" align="center"><template #default="{ row }">{{ row.selfcareScore }}</template></el-table-column>
            <el-table-column label="认知能力" width="85" align="center"><template #default="{ row }">{{ row.cognitionScore }}</template></el-table-column>
            <el-table-column label="行动能力" width="85" align="center"><template #default="{ row }">{{ row.mobilityScore }}</template></el-table-column>
            <el-table-column label="风险评分" width="85" align="center"><template #default="{ row }">{{ row.riskScore }}</template></el-table-column>
            <el-table-column label="推荐护理级别" width="105" align="center"><template #default="{ row }"><el-tag v-if="row.resultLevelName" type="success" effect="plain">{{ row.resultLevelName }}</el-tag><span v-else class="muted">-</span></template></el-table-column>
            <el-table-column prop="suggestion" label="评估建议" min-width="170" show-overflow-tooltip />
            <el-table-column prop="assessorName" label="评估师" width="90" align="center" />
            <el-table-column label="操作" width="120" align="center" fixed="right">
              <template #default="{ row }">
                <el-button link type="primary" @click="openAssessEdit(row)">编辑</el-button>
                <el-button link type="danger" @click="removeAssessment(row)">删除</el-button>
              </template>
            </el-table-column>
            <template #empty><el-empty description="暂无评估记录" /></template>
          </el-table>
        </el-tab-pane>

        <!-- 提醒 -->
        <el-tab-pane label="床位与合同提醒" name="reminders">
          <div v-loading="reminderLoading" v-if="reminders">
            <div class="mini-grid">
              <div class="mini-card"><div class="mini-num">{{ reminders.vacantCount }}</div><div class="mini-label">空余床位</div></div>
              <div class="mini-card warn"><div class="mini-num">{{ reminders.followDueLeads }}</div><div class="mini-label">近 3 天待跟进意向客户</div></div>
              <div class="mini-card danger"><div class="mini-num">{{ reminders.expiringContracts.length }}</div><div class="mini-label">60 天内合同到期客户</div></div>
            </div>
            <div class="section-title">空余床位列表（可安排参观/入住）</div>
            <el-table :data="reminders.vacantBeds" stripe border size="small" max-height="260">
              <el-table-column prop="roomFloor" label="楼层" width="90" align="center" />
              <el-table-column prop="roomNo" label="房间号" width="100" align="center" />
              <el-table-column prop="bedNo" label="床位号" width="110" align="center" />
              <template #empty><el-empty description="暂无空余床位" :image-size="60" /></template>
            </el-table>
            <div class="section-title" style="margin-top: 18px">合同到期提醒（60 天内）</div>
            <el-table :data="reminders.expiringContracts" stripe border size="small">
              <el-table-column prop="customerName" label="客户姓名" width="110" />
              <el-table-column prop="roomNo" label="房间号" width="90" align="center" />
              <el-table-column prop="bedNo" label="床位号" width="100" align="center" />
              <el-table-column prop="expirationDate" label="到期日" width="115" align="center" />
              <el-table-column label="剩余天数" width="95" align="center"><template #default="{ row }"><span class="text-danger">{{ row.daysLeft }}</span></template></el-table-column>
              <el-table-column prop="familyMember" label="家属" width="95" />
              <el-table-column prop="contactTel" label="联系电话" width="130" />
              <template #empty><el-empty description="近 60 天暂无合同到期客户" :image-size="60" /></template>
            </el-table>
          </div>
        </el-tab-pane>
      </el-tabs>
    </el-card>

    <!-- 意向客户表单 -->
    <el-dialog v-model="leadVisible" :title="leadForm.id ? '编辑意向客户' : '新增意向客户'" width="560px" destroy-on-close>
      <el-form label-width="95px">
        <el-row :gutter="12">
          <el-col :span="12"><el-form-item label="姓名" required><el-input v-model.trim="leadForm.name" maxlength="50" /></el-form-item></el-col>
          <el-col :span="12"><el-form-item label="联系电话"><el-input v-model.trim="leadForm.phone" maxlength="30" /></el-form-item></el-col>
          <el-col :span="12"><el-form-item label="年龄"><el-input-number v-model="leadForm.age" :min="0" :max="120" style="width: 100%" /></el-form-item></el-col>
          <el-col :span="12"><el-form-item label="性别"><el-radio-group v-model="leadForm.sex"><el-radio :value="0">男</el-radio><el-radio :value="1">女</el-radio></el-radio-group></el-form-item></el-col>
          <el-col :span="12"><el-form-item label="来源"><el-select v-model="leadForm.source" filterable allow-create default-first-option style="width: 100%"><el-option v-for="s in ['社区推荐','老客户转介绍','线上咨询','路过到访','其他']" :key="s" :label="s" :value="s" /></el-select></el-form-item></el-col>
          <el-col :span="12"><el-form-item label="意向等级"><el-radio-group v-model="leadForm.intentionLevel"><el-radio value="高">高</el-radio><el-radio value="中">中</el-radio><el-radio value="低">低</el-radio></el-radio-group></el-form-item></el-col>
          <el-col :span="12"><el-form-item label="跟进状态"><el-select v-model="leadForm.status" style="width: 100%"><el-option v-for="s in leadStatuses" :key="s" :label="s" :value="s" /></el-select></el-form-item></el-col>
          <el-col :span="12"><el-form-item label="下次跟进"><el-date-picker v-model="leadForm.nextFollowTime" type="date" value-format="YYYY-MM-DD" style="width: 100%" /></el-form-item></el-col>
          <el-col :span="24"><el-form-item label="备注"><el-input v-model.trim="leadForm.remark" type="textarea" :rows="2" maxlength="255" /></el-form-item></el-col>
        </el-row>
      </el-form>
      <template #footer><div class="dialog-footer"><el-button @click="leadVisible = false">取消</el-button><el-button type="primary" :loading="saving" @click="submitLead">保存</el-button></div></template>
    </el-dialog>

    <!-- 评估表单 -->
    <el-dialog v-model="assessVisible" :title="assessForm.id ? '编辑入住评估' : '新增入住评估'" width="620px" destroy-on-close top="6vh">
      <el-form label-width="105px">
        <el-row :gutter="12">
          <el-col :span="12">
            <el-form-item label="关联意向客户">
              <el-select v-model="assessForm.leadId" clearable filterable placeholder="可选" style="width: 100%" @change="onLeadSelect">
                <el-option v-for="l in leads" :key="l.id" :label="l.name + '（' + l.age + '岁）'" :value="l.id" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="12"><el-form-item label="老人姓名" required><el-input v-model.trim="assessForm.elderName" maxlength="50" /></el-form-item></el-col>
          <el-col :span="12"><el-form-item label="年龄"><el-input-number v-model="assessForm.age" :min="0" :max="120" style="width: 100%" /></el-form-item></el-col>
          <el-col :span="12"><el-form-item label="评估日期" required><el-date-picker v-model="assessForm.assessDate" type="date" value-format="YYYY-MM-DD" style="width: 100%" /></el-form-item></el-col>
          <el-col :span="12"><el-form-item label="自理能力评分"><el-input-number v-model="assessForm.selfcareScore" :min="0" :max="100" style="width: 100%" /></el-form-item></el-col>
          <el-col :span="12"><el-form-item label="认知能力评分"><el-input-number v-model="assessForm.cognitionScore" :min="0" :max="100" style="width: 100%" /></el-form-item></el-col>
          <el-col :span="12"><el-form-item label="行动能力评分"><el-input-number v-model="assessForm.mobilityScore" :min="0" :max="100" style="width: 100%" /></el-form-item></el-col>
          <el-col :span="12"><el-form-item label="风险评分"><el-input-number v-model="assessForm.riskScore" :min="0" :max="100" style="width: 100%" /></el-form-item></el-col>
          <el-col :span="12">
            <el-form-item label="推荐护理级别">
              <el-select v-model="assessForm.resultLevelId" clearable placeholder="请选择" style="width: 100%"><el-option v-for="lv in levels" :key="lv.id" :label="lv.levelName" :value="lv.id" /></el-select>
            </el-form-item>
          </el-col>
          <el-col :span="24"><el-form-item label="评估建议"><el-input v-model.trim="assessForm.suggestion" type="textarea" :rows="3" maxlength="500" placeholder="请填写护理建议、房型建议等" /></el-form-item></el-col>
        </el-row>
      </el-form>
      <div class="form-tip">评分越高代表能力越好或风险越低，可根据评估结果推荐护理级别并安排合适的空余床位。</div>
      <template #footer><div class="dialog-footer"><el-button @click="assessVisible = false">取消</el-button><el-button type="primary" :loading="saving" @click="submitAssess">保存</el-button></div></template>
    </el-dialog>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Search, RefreshLeft, Plus } from '@element-plus/icons-vue'
import { get, post, del } from '../api/request'
import { cleanParams, todayStr } from '../utils/format'

const activeTab = ref('leads')
const saving = ref(false)
const leadStatuses = ['新线索', '已预约', '已参观', '已评估', '已入住', '已流失']

// 意向客户
const leadLoading = ref(false)
const leads = ref([])
const leadQuery = reactive({ name: '', status: '' })
const loadLeads = async () => {
  leadLoading.value = true
  try { leads.value = await get('/assessor/leads', cleanParams(leadQuery)) } catch (e) { /* ignore */ } finally { leadLoading.value = false }
}
const leadVisible = ref(false)
const leadForm = reactive({ id: null, name: '', phone: '', age: 70, sex: 1, source: '社区推荐', intentionLevel: '中', status: '新线索', nextFollowTime: '', remark: '' })
const openLeadAdd = () => { Object.assign(leadForm, { id: null, name: '', phone: '', age: 70, sex: 1, source: '社区推荐', intentionLevel: '中', status: '新线索', nextFollowTime: '', remark: '' }); leadVisible.value = true }
const openLeadEdit = (row) => { Object.assign(leadForm, { id: row.id, name: row.name, phone: row.phone || '', age: row.age || 70, sex: row.sex, source: row.source || '', intentionLevel: row.intentionLevel || '中', status: row.status || '新线索', nextFollowTime: row.nextFollowTime || '', remark: row.remark || '' }); leadVisible.value = true }
const submitLead = async () => {
  if (!leadForm.name) { ElMessage.warning('请输入姓名'); return }
  saving.value = true
  try {
    await post('/assessor/leads', { ...leadForm })
    ElMessage.success('意向客户保存成功')
    leadVisible.value = false
    loadLeads()
  } catch (e) { /* ignore */ } finally { saving.value = false }
}
const removeLead = (row) => {
  ElMessageBox.confirm(`确定删除意向客户【${row.name}】吗？`, '删除确认', { confirmButtonText: '确定删除', cancelButtonText: '取消', type: 'warning' }).then(async () => {
    try { await del(`/assessor/leads/${row.id}`); ElMessage.success('意向客户已删除'); loadLeads() } catch (e) { /* ignore */ }
  }).catch(() => {})
}

// 评估
const assessLoading = ref(false)
const assessments = ref([])
const assessQuery = reactive({ elderName: '' })
const levels = ref([])
const loadAssessments = async () => {
  assessLoading.value = true
  try { assessments.value = await get('/assessor/assessments', cleanParams(assessQuery)) } catch (e) { /* ignore */ } finally { assessLoading.value = false }
}
const loadLevels = async () => { try { levels.value = await get('/assessor/levels') } catch (e) { /* ignore */ } }
const assessVisible = ref(false)
const emptyAssess = () => ({ id: null, leadId: null, elderName: '', age: 70, assessDate: todayStr(), selfcareScore: 80, cognitionScore: 80, mobilityScore: 80, riskScore: 20, resultLevelId: null, suggestion: '' })
const assessForm = reactive(emptyAssess())
const openAssessAdd = async () => { if (levels.value.length === 0) await loadLevels(); if (leads.value.length === 0) await loadLeads(); Object.assign(assessForm, emptyAssess()); assessVisible.value = true }
const openAssessEdit = async (row) => {
  if (levels.value.length === 0) await loadLevels()
  if (leads.value.length === 0) await loadLeads()
  Object.assign(assessForm, { id: row.id, leadId: row.leadId, elderName: row.elderName, age: row.age || 70, assessDate: row.assessDate, selfcareScore: row.selfcareScore, cognitionScore: row.cognitionScore, mobilityScore: row.mobilityScore, riskScore: row.riskScore, resultLevelId: row.resultLevelId, suggestion: row.suggestion || '' })
  assessVisible.value = true
}
const openAssessForLead = async (row) => {
  if (levels.value.length === 0) await loadLevels()
  Object.assign(assessForm, emptyAssess(), { leadId: row.id, elderName: row.name, age: row.age || 70 })
  assessVisible.value = true
}
const onLeadSelect = (id) => {
  const lead = leads.value.find((l) => l.id === id)
  if (lead) {
    if (!assessForm.elderName) assessForm.elderName = lead.name
    if (lead.age) assessForm.age = lead.age
  }
}
const submitAssess = async () => {
  if (!assessForm.elderName) { ElMessage.warning('请输入老人姓名'); return }
  saving.value = true
  try {
    await post('/assessor/assessments', { ...assessForm })
    ElMessage.success('入住评估保存成功')
    assessVisible.value = false
    loadAssessments()
    loadLeads()
  } catch (e) { /* ignore */ } finally { saving.value = false }
}
const removeAssessment = (row) => {
  ElMessageBox.confirm(`确定删除【${row.elderName}】的评估记录吗？`, '删除确认', { confirmButtonText: '确定删除', cancelButtonText: '取消', type: 'warning' }).then(async () => {
    try { await del(`/assessor/assessments/${row.id}`); ElMessage.success('评估记录已删除'); loadAssessments() } catch (e) { /* ignore */ }
  }).catch(() => {})
}

// 提醒
const reminderLoading = ref(false)
const reminders = ref(null)
const loadReminders = async () => {
  reminderLoading.value = true
  try { reminders.value = await get('/assessor/reminders') } catch (e) { /* ignore */ } finally { reminderLoading.value = false }
}

const onTabChange = (name) => {
  if (name === 'leads') loadLeads()
  else if (name === 'assessments') { loadAssessments(); loadLevels(); loadLeads() }
  else if (name === 'reminders') loadReminders()
}
onMounted(() => { loadLeads(); loadLevels() })
</script>

<style scoped>
.page-banner { display: flex; justify-content: space-between; align-items: center; }
.banner-title { font-size: 18px; font-weight: 700; color: #1d2b3a; }
.banner-sub { margin-top: 5px; color: #909399; font-size: 13px; }
.mini-grid { display: grid; grid-template-columns: repeat(3, 1fr); gap: 14px; margin-bottom: 16px; }
.mini-card { background: #f4f9fb; border-radius: 10px; padding: 16px; text-align: center; }
.mini-card.warn { background: #fdf6ec; }
.mini-card.danger { background: #fef0f0; }
.mini-num { font-size: 26px; font-weight: 700; color: #1b6b7a; }
.mini-card.warn .mini-num { color: #e6a23c; }
.mini-card.danger .mini-num { color: #f56c6c; }
.mini-label { color: #606266; font-size: 13px; margin-top: 4px; }
.section-title { font-weight: 600; color: #1d2b3a; margin-bottom: 8px; padding-left: 8px; border-left: 3px solid #409eff; }
.text-danger { color: #f56c6c; font-weight: 700; }
</style>
