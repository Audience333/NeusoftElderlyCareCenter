<template>
  <div>
    <el-card shadow="never" class="page-card">
      <div class="search-bar">
        <span class="filter-label">护理级别状态：</span>
        <el-radio-group v-model="query.status" @change="load">
          <el-radio-button :value="1">启用</el-radio-button>
          <el-radio-button :value="2">停用</el-radio-button>
        </el-radio-group>
        <el-button type="primary" :icon="Search" @click="load">查询</el-button>
        <div style="flex: 1"></div>
        <el-button type="primary" :icon="Plus" @click="openAdd">添加护理级别</el-button>
      </div>
    </el-card>

    <el-card shadow="never">
      <el-table v-loading="loading" :data="list" stripe border>
        <el-table-column prop="id" label="编号" width="80" align="center" />
        <el-table-column prop="levelName" label="护理级别名称" min-width="180" />
        <el-table-column label="状态" width="110" align="center">
          <template #default="{ row }">
            <el-tag :type="row.levelStatus === 1 ? 'success' : 'danger'">{{ statusText(row.levelStatus) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="itemCount" label="已配置护理项目数" width="150" align="center" />
        <el-table-column prop="customerCount" label="使用客户数" width="110" align="center" />
        <el-table-column label="操作" width="260" align="center">
          <template #default="{ row }">
            <el-button type="primary" size="small" :icon="Setting" @click="openConfig(row)">护理项目配置</el-button>
            <el-button :type="row.levelStatus === 1 ? 'warning' : 'success'" size="small" @click="toggleStatus(row)">
              {{ row.levelStatus === 1 ? '停用' : '启用' }}
            </el-button>
          </template>
        </el-table-column>
        <template #empty><el-empty description="暂无护理级别信息" /></template>
      </el-table>
    </el-card>

    <!-- 添加护理级别 -->
    <el-dialog v-model="addVisible" title="添加护理级别" width="430px" destroy-on-close>
      <el-form ref="addFormRef" :model="addForm" :rules="addRules" label-width="100px">
        <el-form-item label="级别名称" prop="levelName">
          <el-input v-model.trim="addForm.levelName" placeholder="请输入护理级别名称" maxlength="20" />
        </el-form-item>
        <el-form-item label="状态" prop="levelStatus">
          <el-radio-group v-model="addForm.levelStatus">
            <el-radio :value="1">启用</el-radio>
            <el-radio :value="2">停用</el-radio>
          </el-radio-group>
        </el-form-item>
      </el-form>
      <template #footer>
        <div class="dialog-footer">
          <el-button @click="addVisible = false">取消</el-button>
          <el-button type="primary" :loading="saving" @click="submitAdd">保存</el-button>
        </div>
      </template>
    </el-dialog>

    <!-- 护理项目配置 -->
    <el-dialog v-model="configVisible" :title="'护理项目配置 - ' + currentLevel.levelName" width="960px" destroy-on-close top="5vh">
      <el-alert type="info" :closable="false" show-icon style="margin-bottom: 14px">
        <template #title>移除或停用护理项目仅影响护理级别的项目配置，不会影响客户已经购买/拥有的护理项目。</template>
      </el-alert>

      <div class="section-title">已配置的护理项目（{{ configured.length }}）</div>
      <el-table v-loading="configLoading" :data="configured" stripe border size="small" max-height="260">
        <el-table-column prop="serialNumber" label="项目编号" width="120" />
        <el-table-column prop="nursingName" label="项目名称" min-width="130" />
        <el-table-column prop="servicePrice" label="价格" width="110" align="center" />
        <el-table-column label="执行周期/次数" width="130" align="center">
          <template #default="{ row }">{{ row.executionCycle || '-' }} / {{ row.executionTimes || '-' }}次</template>
        </el-table-column>
        <el-table-column prop="message" label="描述" min-width="140" show-overflow-tooltip />
        <el-table-column label="操作" width="90" align="center">
          <template #default="{ row }">
            <el-button link type="danger" :icon="Remove" @click="removeConfigured(row)">移除</el-button>
          </template>
        </el-table-column>
        <template #empty><el-empty description="当前级别暂未配置护理项目" :image-size="60" /></template>
      </el-table>

      <div class="section-title" style="margin-top: 18px">可添加的启用护理项目</div>
      <div class="search-bar" style="margin-bottom: 10px">
        <el-input v-model.trim="availableQuery.name" placeholder="护理项目名称（模糊查询）" clearable style="width: 220px" @keyup.enter="loadAvailable" />
        <el-button :icon="Search" @click="loadAvailable">查询</el-button>
        <div style="flex: 1"></div>
        <el-button type="primary" :icon="Plus" :disabled="selection.length === 0" :loading="saving" @click="addSelected">
          添加选中项目（{{ selection.length }}）
        </el-button>
      </div>
      <el-table
        ref="availTableRef"
        v-loading="availLoading"
        :data="available"
        stripe
        border
        size="small"
        max-height="260"
        @selection-change="(rows) => (selection = rows)"
      >
        <el-table-column type="selection" width="48" align="center" />
        <el-table-column prop="serialNumber" label="项目编号" width="120" />
        <el-table-column prop="nursingName" label="项目名称" min-width="130" />
        <el-table-column prop="servicePrice" label="价格" width="110" align="center" />
        <el-table-column label="执行周期/次数" width="130" align="center">
          <template #default="{ row }">{{ row.executionCycle || '-' }} / {{ row.executionTimes || '-' }}次</template>
        </el-table-column>
        <el-table-column prop="message" label="描述" min-width="140" show-overflow-tooltip />
        <template #empty><el-empty description="没有可添加的启用护理项目" :image-size="60" /></template>
      </el-table>

      <template #footer>
        <div class="dialog-footer">
          <el-button type="primary" @click="configVisible = false">完成</el-button>
        </div>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Search, Plus, Setting, Remove } from '@element-plus/icons-vue'
import { get, post, put, del } from '../api/request'
import { statusText } from '../utils/format'

const loading = ref(false)
const list = ref([])
const query = reactive({ status: 1 })

const load = async () => {
  loading.value = true
  try {
    list.value = await get('/admin/nurse-levels', { status: query.status })
  } catch (e) {
    // ignore
  } finally {
    loading.value = false
  }
}

const saving = ref(false)
const addVisible = ref(false)
const addFormRef = ref()
const addForm = reactive({ levelName: '', levelStatus: 1 })
const addRules = {
  levelName: [{ required: true, message: '请输入护理级别名称', trigger: 'blur' }],
  levelStatus: [{ required: true, message: '请选择状态', trigger: 'change' }]
}
const openAdd = () => {
  addForm.levelName = ''
  addForm.levelStatus = 1
  addVisible.value = true
}
const submitAdd = () => {
  addFormRef.value.validate(async (valid) => {
    if (!valid) return
    saving.value = true
    try {
      await post('/admin/nurse-levels', { ...addForm })
      ElMessage.success('护理级别添加成功')
      addVisible.value = false
      query.status = addForm.levelStatus
      load()
    } catch (e) {
      // ignore
    } finally {
      saving.value = false
    }
  })
}

const toggleStatus = (row) => {
  const newStatus = row.levelStatus === 1 ? 2 : 1
  ElMessageBox.confirm(`确定将护理级别【${row.levelName}】状态修改为“${statusText(newStatus)}”吗？`, '修改状态', {
    confirmButtonText: '确定',
    cancelButtonText: '取消',
    type: 'warning'
  }).then(async () => {
    try {
      await put('/admin/nurse-levels/' + row.id + '/status', { levelStatus: newStatus })
      ElMessage.success('护理级别状态修改成功')
      load()
    } catch (e) {
      // ignore
    }
  }).catch(() => {})
}

// 护理项目配置
const configVisible = ref(false)
const configLoading = ref(false)
const availLoading = ref(false)
const currentLevel = ref({})
const configured = ref([])
const available = ref([])
const availableQuery = reactive({ name: '' })
const selection = ref([])
const availTableRef = ref()

const loadConfigured = async () => {
  configLoading.value = true
  try {
    configured.value = await get('/admin/nurse-levels/' + currentLevel.value.id + '/items')
  } catch (e) {
    // ignore
  } finally {
    configLoading.value = false
  }
}
const loadAvailable = async () => {
  availLoading.value = true
  selection.value = []
  try {
    available.value = await get('/admin/nurse-levels/' + currentLevel.value.id + '/available-items', availableQuery.name ? { name: availableQuery.name } : {})
  } catch (e) {
    available.value = []
  } finally {
    availLoading.value = false
  }
}
const openConfig = (row) => {
  currentLevel.value = row
  availableQuery.name = ''
  configured.value = []
  available.value = []
  selection.value = []
  configVisible.value = true
  loadConfigured()
  loadAvailable()
}
const removeConfigured = (item) => {
  ElMessageBox.confirm(`确定从【${currentLevel.value.levelName}】中移除护理项目【${item.nursingName}】吗？此操作不会影响客户已有的护理项目。`, '移除确认', {
    confirmButtonText: '确定移除',
    cancelButtonText: '取消',
    type: 'warning'
  }).then(async () => {
    try {
      configured.value = await del('/admin/nurse-levels/' + currentLevel.value.id + '/items/' + item.id)
      ElMessage.success('护理项目已移除')
      loadAvailable()
      load()
    } catch (e) {
      // ignore
    }
  }).catch(() => {})
}
const addSelected = async () => {
  if (selection.value.length === 0) return
  saving.value = true
  try {
    configured.value = await post('/admin/nurse-levels/' + currentLevel.value.id + '/items', { itemIds: selection.value.map((i) => i.id) })
    ElMessage.success('护理项目配置成功')
    selection.value = []
    if (availTableRef.value) availTableRef.value.clearSelection()
    loadAvailable()
    load()
  } catch (e) {
    // ignore
  } finally {
    saving.value = false
  }
}

onMounted(load)
</script>

<style scoped>
.filter-label {
  color: #606266;
}
.section-title {
  font-weight: 600;
  color: #1d2b3a;
  margin-bottom: 8px;
  padding-left: 8px;
  border-left: 3px solid #409eff;
}
</style>
