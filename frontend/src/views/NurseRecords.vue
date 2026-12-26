<template>
  <div>
    <el-card shadow="never" class="page-card">
      <div class="search-bar">
        <el-input v-model.trim="query.name" placeholder="客户姓名（模糊查询）" clearable @keyup.enter="load" />
        <el-button type="primary" :icon="Search" @click="load">查询</el-button>
        <el-button :icon="RefreshLeft" @click="reset">重置</el-button>
        <div style="flex: 1"></div>
        <span class="muted">选择客户可查询其护理记录并进行移除操作</span>
      </div>
    </el-card>

    <el-card shadow="never">
      <el-table v-loading="loading" :data="list" stripe border>
        <el-table-column prop="customerName" label="客户姓名" width="110" />
        <el-table-column label="性别" width="70" align="center">
          <template #default="{ row }">{{ genderText(row.customerSex) }}</template>
        </el-table-column>
        <el-table-column prop="customerAge" label="年龄" width="70" align="center" />
        <el-table-column prop="roomNo" label="房间号" width="90" align="center" />
        <el-table-column prop="bedNo" label="床位号" width="100" align="center" />
        <el-table-column prop="contactTel" label="联系电话" width="130" />
        <el-table-column label="护理级别" width="100" align="center">
          <template #default="{ row }">{{ row.levelName || '未设置' }}</template>
        </el-table-column>
        <el-table-column prop="userName" label="健康管家" width="100" align="center">
          <template #default="{ row }">{{ row.userName || '未分配' }}</template>
        </el-table-column>
        <el-table-column label="操作" width="160" align="center">
          <template #default="{ row }">
            <el-button type="primary" size="small" :icon="ScaleToOriginal" @click="openRecords(row)">护理记录</el-button>
          </template>
        </el-table-column>
        <template #empty><el-empty description="暂无客户信息" /></template>
      </el-table>
    </el-card>

    <el-dialog v-model="recordsVisible" :title="'护理记录 - ' + current.customerName" width="940px" destroy-on-close>
      <el-table v-loading="recordLoading" :data="records" stripe border>
        <el-table-column prop="itemName" label="护理项目" width="130" />
        <el-table-column label="护理时间" width="170" align="center">
          <template #default="{ row }">{{ formatDateTime(row.nursingTime) }}</template>
        </el-table-column>
        <el-table-column prop="nursingContent" label="护理内容" min-width="200" show-overflow-tooltip />
        <el-table-column prop="nursingCount" label="护理数量" width="90" align="center" />
        <el-table-column prop="userName" label="护理人员" width="100" align="center" />
        <el-table-column label="操作" width="90" align="center" fixed="right">
          <template #default="{ row }">
            <el-button link type="danger" :icon="Delete" @click="removeRecord(row)">移除</el-button>
          </template>
        </el-table-column>
        <template #empty><el-empty description="该客户暂无护理记录" /></template>
      </el-table>
    </el-dialog>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Search, RefreshLeft, ScaleToOriginal, Delete } from '@element-plus/icons-vue'
import { get, del } from '../api/request'
import { cleanParams, formatDateTime, genderText } from '../utils/format'

const loading = ref(false)
const list = ref([])
const query = reactive({ name: '' })

const load = async () => {
  loading.value = true
  try {
    list.value = await get('/admin/customers', cleanParams({ name: query.name }))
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

const recordsVisible = ref(false)
const recordLoading = ref(false)
const current = ref({})
const records = ref([])
const loadRecords = async () => {
  recordLoading.value = true
  try {
    records.value = await get('/admin/nurse-records', { customerId: current.value.id })
  } catch (e) {
    // ignore
  } finally {
    recordLoading.value = false
  }
}
const openRecords = (row) => {
  current.value = row
  records.value = []
  recordsVisible.value = true
  loadRecords()
}
const removeRecord = (row) => {
  ElMessageBox.confirm(`确定移除【${row.itemName}】在 ${formatDateTime(row.nursingTime)} 的护理记录吗？移除后记录将被隐藏。`, '移除确认', {
    confirmButtonText: '确定移除',
    cancelButtonText: '取消',
    type: 'warning'
  }).then(async () => {
    try {
      await del('/admin/nurse-records/' + row.id)
      ElMessage.success('护理记录已移除')
      loadRecords()
    } catch (e) {
      // ignore
    }
  }).catch(() => {})
}

onMounted(load)
</script>
