<template>
  <div>
    <el-card shadow="never" class="page-card">
      <div class="page-banner">
        <div>
          <div class="banner-title">志愿服务</div>
          <div class="banner-sub">查看活动排期，协助参与活动的老人报名与签到，并记录志愿服务时长（账号为临时有效期账号）</div>
        </div>
        <div class="hours-box" v-if="serviceHours">
          <span class="hours-label">累计服务时长</span>
          <span class="hours-num">{{ Number(serviceHours.totalHours || 0).toFixed(1) }}</span>
          <span class="hours-unit">小时</span>
        </div>
      </div>
    </el-card>

    <el-card shadow="never" class="page-card">
      <template #header><span class="card-title">活动排期</span></template>
      <el-table v-loading="loading" :data="activities" stripe border>
        <el-table-column prop="title" label="活动标题" min-width="150" />
        <el-table-column prop="activityTime" label="活动时间" width="165" align="center" />
        <el-table-column prop="location" label="活动地点" width="110" />
        <el-table-column prop="description" label="活动内容" min-width="170" show-overflow-tooltip />
        <el-table-column prop="notice" label="活动注意事项" min-width="170" show-overflow-tooltip />
        <el-table-column label="状态" width="90" align="center"><template #default="{ row }"><el-tag :type="row.status === '报名中' ? 'success' : row.status === '已结束' ? 'info' : 'warning'">{{ row.status }}</el-tag></template></el-table-column>
        <el-table-column prop="signupCount" label="已报名" width="80" align="center" />
        <el-table-column label="操作" width="130" align="center" fixed="right">
          <template #default="{ row }"><el-button type="primary" size="small" @click="openActivity(row)">报名 / 签到</el-button></template>
        </el-table-column>
        <template #empty><el-empty description="暂无志愿活动" /></template>
      </el-table>
    </el-card>

    <el-card shadow="never">
      <template #header><span class="card-title">我的服务时长记录</span></template>
      <el-table :data="serviceHours ? serviceHours.records : []" stripe border size="small">
        <el-table-column prop="activityTitle" label="活动名称" min-width="150" />
        <el-table-column prop="customerName" label="服务对象" width="100" />
        <el-table-column prop="bedNo" label="床位号" width="95" align="center" />
        <el-table-column prop="checkinTime" label="签到时间" width="165" align="center" />
        <el-table-column prop="serviceHours" label="服务时长（小时）" width="130" align="center" />
        <template #empty><el-empty description="暂无服务时长记录，完成活动签到后自动累计" :image-size="60" /></template>
      </el-table>
    </el-card>

    <el-dialog v-model="dialogVisible" :title="'活动报名与签到 - ' + currentActivity.title" width="960px" destroy-on-close top="6vh">
      <el-alert type="info" :closable="false" show-icon style="margin-bottom: 12px">
        <template #title>活动时间：{{ currentActivity.activityTime }}；地点：{{ currentActivity.location || '-' }}；活动注意事项：{{ currentActivity.notice || '无' }}</template>
      </el-alert>
      <div class="search-bar">
        <el-select v-model="signupCustomerId" filterable placeholder="选择要报名的老人（仅显示姓名/房间/床位）" style="width: 300px">
          <el-option v-for="c in customerOptions" :key="c.id" :label="c.customerName + '（' + c.roomNo + ' / ' + (c.bedNo || '-') + '）'" :value="c.id" />
        </el-select>
        <el-button type="primary" :icon="Plus" :loading="saving" @click="signup">添加报名</el-button>
      </div>
      <el-table v-loading="participantLoading" :data="participants" stripe border size="small" max-height="360">
        <el-table-column prop="customerName" label="老人姓名" width="100" />
        <el-table-column prop="roomNo" label="房间号" width="80" align="center" />
        <el-table-column prop="bedNo" label="床位号" width="90" align="center" />
        <el-table-column label="活动注意事项" min-width="180"><template #default="{ row }">{{ [row.activityNotice, row.customerAttention].filter(Boolean).join('；') || '-' }}</template></el-table-column>
        <el-table-column label="状态" width="85" align="center"><template #default="{ row }"><el-tag :type="row.status === '已签到' ? 'success' : row.status === '已取消' ? 'info' : 'warning'" size="small">{{ row.status }}</el-tag></template></el-table-column>
        <el-table-column prop="checkinTime" label="签到时间" width="155" align="center"><template #default="{ row }">{{ row.checkinTime || '-' }}</template></el-table-column>
        <el-table-column prop="serviceHours" label="服务时长" width="85" align="center" />
        <el-table-column label="操作" width="95" align="center">
          <template #default="{ row }">
            <el-button v-if="row.status === '已报名'" link type="primary" @click="checkin(row)">签到</el-button>
            <span v-else class="muted">已签到</span>
          </template>
        </el-table-column>
        <template #empty><el-empty description="暂无报名老人，请从上方选择老人添加报名" :image-size="60" /></template>
      </el-table>
      <template #footer><div class="dialog-footer"><el-button type="primary" @click="dialogVisible = false">完成</el-button></div></template>
    </el-dialog>
  </div>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus } from '@element-plus/icons-vue'
import { get, post, put } from '../api/request'

const loading = ref(false)
const saving = ref(false)
const activities = ref([])
const customerOptions = ref([])
const serviceHours = ref(null)

const loadActivities = async () => {
  loading.value = true
  try { activities.value = await get('/volunteer/activities') } catch (e) { /* ignore */ } finally { loading.value = false }
}
const loadHours = async () => { try { serviceHours.value = await get('/volunteer/service-hours') } catch (e) { /* ignore */ } }
const loadCustomerOptions = async () => { try { customerOptions.value = await get('/volunteer/customers') } catch (e) { /* ignore */ } }

const dialogVisible = ref(false)
const participantLoading = ref(false)
const currentActivity = ref({})
const participants = ref([])
const signupCustomerId = ref(null)
const loadParticipants = async () => {
  participantLoading.value = true
  try { participants.value = await get(`/volunteer/activities/${currentActivity.value.id}/participants`) } catch (e) { /* ignore */ } finally { participantLoading.value = false }
}
const openActivity = async (row) => {
  currentActivity.value = row
  signupCustomerId.value = null
  participants.value = []
  dialogVisible.value = true
  if (customerOptions.value.length === 0) await loadCustomerOptions()
  loadParticipants()
}
const signup = async () => {
  if (!signupCustomerId.value) { ElMessage.warning('请选择要报名的老人'); return }
  saving.value = true
  try {
    await post(`/volunteer/activities/${currentActivity.value.id}/signups`, { customerId: signupCustomerId.value })
    ElMessage.success('报名成功')
    signupCustomerId.value = null
    loadParticipants(); loadActivities()
  } catch (e) { /* ignore */ } finally { saving.value = false }
}
const checkin = (row) => {
  ElMessageBox.prompt('请输入本次志愿服务时长（小时，最多 9.9）', '活动签到', {
    confirmButtonText: '确认签到', cancelButtonText: '取消', inputValue: '1',
    inputPattern: /^\d(\.\d)?$/, inputErrorMessage: '请输入 0-9.9 之间的小时数'
  }).then(async ({ value }) => {
    try {
      await put(`/volunteer/signups/${row.id}/checkin`, { status: '已签到', serviceHours: Number(value) })
      ElMessage.success('签到成功，服务时长已记录')
      loadParticipants(); loadActivities(); loadHours()
    } catch (e) { /* ignore */ }
  }).catch(() => {})
}

onMounted(() => { loadActivities(); loadHours(); loadCustomerOptions() })
</script>

<style scoped>
.page-banner { display: flex; justify-content: space-between; align-items: center; gap: 12px; flex-wrap: wrap; }
.banner-title { font-size: 18px; font-weight: 700; color: #1d2b3a; }
.banner-sub { margin-top: 5px; color: #909399; font-size: 13px; }
.hours-box { background: #f4f9fb; border-radius: 12px; padding: 10px 18px; display: flex; align-items: baseline; gap: 6px; }
.hours-label { color: #606266; font-size: 13px; margin-right: 6px; }
.hours-num { font-size: 26px; font-weight: 700; color: #1b6b7a; }
.hours-unit { color: #909399; font-size: 12px; }
.card-title { font-weight: 600; color: #1d2b3a; }
</style>
