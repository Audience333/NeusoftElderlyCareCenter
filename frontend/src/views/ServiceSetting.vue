<template>
  <div>
    <el-card shadow="never" class="page-card">
      <div class="search-bar">
        <el-input v-model.trim="query.name" placeholder="管家名字（模糊查询）" clearable @keyup.enter="load" />
        <el-button type="primary" :icon="Search" @click="load">查询</el-button>
        <el-button :icon="RefreshLeft" @click="reset">重置</el-button>
        <div style="flex: 1"></div>
        <span class="muted">一个管家可以服务多个客户，一个客户只能有一个健康管家</span>
      </div>
    </el-card>

    <el-card shadow="never">
      <el-table v-loading="loading" :data="list" stripe border>
        <el-table-column prop="id" label="编号" width="80" align="center" />
        <el-table-column prop="nickname" label="管家姓名" width="120" />
        <el-table-column prop="username" label="系统账号" width="130" />
        <el-table-column label="性别" width="70" align="center">
          <template #default="{ row }">{{ userSexText(row.sex) }}</template>
        </el-table-column>
        <el-table-column prop="phoneNumber" label="联系电话" width="140" />
        <el-table-column prop="email" label="邮箱" min-width="160" show-overflow-tooltip />
        <el-table-column prop="customerCount" label="服务客户数" width="110" align="center">
          <template #default="{ row }">
            <el-tag type="primary" effect="plain">{{ row.customerCount || 0 }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="150" align="center" fixed="right">
          <template #default="{ row }">
            <el-button type="primary" size="small" :icon="Setting" @click="openSetting(row)">设置服务对象</el-button>
          </template>
        </el-table-column>
        <template #empty><el-empty description="暂无健康管家信息" /></template>
      </el-table>
    </el-card>

    <el-dialog v-model="settingVisible" :title="'设置服务对象 - ' + current.nickname" width="1100px" destroy-on-close top="5vh">
      <el-row :gutter="16">
        <el-col :span="12">
          <div class="panel-title">当前服务客户（{{ workerCustomers.length }}）</div>
          <el-table v-loading="workerLoading" :data="workerCustomers" stripe border size="small" max-height="430">
            <el-table-column prop="customerName" label="客户姓名" width="95" />
            <el-table-column label="性别" width="60" align="center">
              <template #default="{ row }">{{ genderText(row.customerSex) }}</template>
            </el-table-column>
            <el-table-column prop="roomNo" label="房间号" width="75" align="center" />
            <el-table-column prop="bedNo" label="床位号" width="85" align="center" />
            <el-table-column prop="levelName" label="护理级别" width="80" align="center">
              <template #default="{ row }">{{ row.levelName || '-' }}</template>
            </el-table-column>
            <el-table-column label="操作" width="75" align="center">
              <template #default="{ row }">
                <el-button link type="danger" @click="removeCustomer(row)">移除</el-button>
              </template>
            </el-table-column>
            <template #empty><el-empty description="该管家暂无服务客户" :image-size="60" /></template>
          </el-table>
          <div class="form-tip">移除服务对象不会影响客户已有的护理记录；如需更换管家，请先移除后再选择新的管家。</div>
        </el-col>
        <el-col :span="12">
          <div class="panel-title">无健康管家的客户</div>
          <div class="search-bar" style="margin-bottom: 10px">
            <el-input v-model.trim="unassignedQuery.name" placeholder="客户名称（模糊查询）" clearable style="width: 210px" @keyup.enter="loadUnassigned" />
            <el-button :icon="Search" @click="loadUnassigned">查询</el-button>
          </div>
          <el-table v-loading="unassignedLoading" :data="unassigned" stripe border size="small" max-height="380">
            <el-table-column prop="customerName" label="客户姓名" width="95" />
            <el-table-column label="性别" width="60" align="center">
              <template #default="{ row }">{{ genderText(row.customerSex) }}</template>
            </el-table-column>
            <el-table-column prop="customerAge" label="年龄" width="60" align="center" />
            <el-table-column prop="bedNo" label="床位号" width="85" align="center" />
            <el-table-column label="操作" width="80" align="center">
              <template #default="{ row }">
                <el-button link type="primary" :loading="addingId === row.id" @click="addCustomer(row)">添加</el-button>
              </template>
            </el-table-column>
            <template #empty><el-empty description="暂无无管家客户" :image-size="60" /></template>
          </el-table>
        </el-col>
      </el-row>
      <template #footer>
        <div class="dialog-footer">
          <el-button type="primary" @click="settingVisible = false">完成</el-button>
        </div>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Search, RefreshLeft, Setting } from '@element-plus/icons-vue'
import { get, post, del } from '../api/request'
import { cleanParams, genderText, userSexText } from '../utils/format'

const loading = ref(false)
const list = ref([])
const query = reactive({ name: '' })

const load = async () => {
  loading.value = true
  try {
    list.value = await get('/admin/health-workers', cleanParams(query))
  } catch (e) {
    // ignore
  } finally {
    loading.value = false
  }
}
const reset = () => {
  query.name = ''
  load()
}

const settingVisible = ref(false)
const workerLoading = ref(false)
const unassignedLoading = ref(false)
const current = ref({})
const workerCustomers = ref([])
const unassigned = ref([])
const unassignedQuery = reactive({ name: '' })
const addingId = ref(null)

const loadWorkerCustomers = async () => {
  workerLoading.value = true
  try {
    workerCustomers.value = await get('/admin/health-workers/' + current.value.id + '/customers')
  } catch (e) {
    // ignore
  } finally {
    workerLoading.value = false
  }
}
const loadUnassigned = async () => {
  unassignedLoading.value = true
  try {
    unassigned.value = await get('/admin/unassigned-customers', cleanParams(unassignedQuery))
  } catch (e) {
    // ignore
  } finally {
    unassignedLoading.value = false
  }
}
const openSetting = (row) => {
  current.value = row
  workerCustomers.value = []
  unassigned.value = []
  unassignedQuery.name = ''
  settingVisible.value = true
  loadWorkerCustomers()
  loadUnassigned()
}
const addCustomer = async (row) => {
  addingId.value = row.id
  try {
    workerCustomers.value = await post('/admin/health-workers/' + current.value.id + '/customers', { customerIds: [row.id] })
    ElMessage.success(`已将客户【${row.customerName}】添加到当前管家的服务列表`)
    await loadUnassigned()
    load()
  } catch (e) {
    await loadUnassigned()
  } finally {
    addingId.value = null
  }
}
const removeCustomer = (row) => {
  ElMessageBox.confirm(`确定将客户【${row.customerName}】移出当前管家的服务列表吗？移除操作不会影响护理记录信息。`, '移除服务对象', {
    confirmButtonText: '确定移除',
    cancelButtonText: '取消',
    type: 'warning'
  }).then(async () => {
    try {
      workerCustomers.value = await del('/admin/health-workers/' + current.value.id + '/customers/' + row.id)
      ElMessage.success('已移除服务对象')
      await loadUnassigned()
      load()
    } catch (e) {
      // ignore
    }
  }).catch(() => {})
}

onMounted(load)
</script>

<style scoped>
.panel-title {
  font-weight: 600;
  color: #1d2b3a;
  margin-bottom: 10px;
  padding-left: 8px;
  border-left: 3px solid #409eff;
}
</style>
