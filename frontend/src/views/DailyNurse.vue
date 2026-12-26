<template>
  <div>
    <el-card shadow="never" class="page-card">
      <div class="search-bar">
        <el-input v-model.trim="query.name" placeholder="客户姓名（模糊查询）" clearable @keyup.enter="loadCustomers" />
        <el-button type="primary" :icon="Search" @click="loadCustomers">查询</el-button>
        <el-button :icon="RefreshLeft" @click="reset">重置</el-button>
        <div style="flex: 1"></div>
        <span class="muted">仅展示当前健康管家所服务的客户</span>
      </div>
    </el-card>

    <el-card shadow="never">
      <el-table v-loading="loading" :data="customers" stripe border>
        <el-table-column prop="customerName" label="客户姓名" width="110" />
        <el-table-column label="性别" width="70" align="center">
          <template #default="{ row }">{{ genderText(row.customerSex) }}</template>
        </el-table-column>
        <el-table-column prop="customerAge" label="年龄" width="70" align="center" />
        <el-table-column prop="roomNo" label="房间号" width="90" align="center" />
        <el-table-column prop="bedNo" label="床位号" width="100" align="center" />
        <el-table-column prop="contactTel" label="联系电话" width="130" />
        <el-table-column label="护理级别" width="100" align="center">
          <template #default="{ row }">
            <el-tag v-if="row.levelName" type="success" effect="plain">{{ row.levelName }}</el-tag>
            <span v-else class="muted">未设置</span>
          </template>
        </el-table-column>
        <el-table-column label="已购护理项目" width="120" align="center">
          <template #default="{ row }">
            <el-tag :type="row.nursing ? 'primary' : 'info'" effect="plain">{{ row.nursing ? '护理老人' : '自理老人' }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="140" align="center">
          <template #default="{ row }">
            <el-button type="primary" size="small" :icon="FirstAidKit" @click="openCare(row)">日常护理</el-button>
          </template>
        </el-table-column>
        <template #empty><el-empty description="暂无服务的客户" /></template>
      </el-table>
    </el-card>

    <!-- 客户护理项目 -->
    <el-dialog v-model="careVisible" :title="'日常护理 - ' + current.customerName" width="1000px" destroy-on-close>
      <div class="tip-line">选中客户中的某个护理项目进行护理，生成护理记录时同时更新该项目剩余护理数量。</div>
      <el-table v-loading="itemLoading" :data="items" stripe border>
        <el-table-column prop="itemName" label="护理项目" width="110" />
        <el-table-column prop="serialNumber" label="项目编号" width="105" />
        <el-table-column prop="servicePrice" label="价格" width="95" align="center" />
        <el-table-column label="执行周期" width="110" align="center">
          <template #default="{ row }">{{ row.executionCycle || '-' }} / {{ row.executionTimes || '-' }}次</template>
        </el-table-column>
        <el-table-column prop="buyTime" label="购买日期" width="110" align="center" />
        <el-table-column prop="maturityTime" label="到期日期" width="110" align="center" />
        <el-table-column label="剩余数量" width="90" align="center">
          <template #default="{ row }">
            <span :class="row.nurseNumber <= 0 ? 'num-danger' : 'num-normal'">{{ row.nurseNumber }}</span>
          </template>
        </el-table-column>
        <el-table-column label="状态" min-width="150">
          <template #default="{ row }">
            <div class="status-tags">
              <el-tag v-for="tag in row.statusList" :key="tag" :type="tagType(tag)" size="small">{{ tag }}</el-tag>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="100" align="center" fixed="right">
          <template #default="{ row }">
            <el-button type="primary" size="small" @click="openNurse(row)">进行护理</el-button>
          </template>
        </el-table-column>
        <template #empty><el-empty description="该客户暂无护理项目" /></template>
      </el-table>
    </el-dialog>

    <!-- 添加护理记录 -->
    <el-dialog v-model="nurseVisible" title="添加护理记录" width="500px" append-to-body destroy-on-close>
      <el-form ref="nurseFormRef" :model="nurseForm" :rules="nurseRules" label-width="95px">
        <el-form-item label="客户姓名"><span>{{ current.customerName }}</span></el-form-item>
        <el-form-item label="护理项目"><span>{{ currentItem.itemName }}（剩余 {{ currentItem.nurseNumber }}）</span></el-form-item>
        <el-form-item label="护理时间" prop="nursingTime">
          <el-date-picker
            v-model="nurseForm.nursingTime"
            type="datetime"
            placeholder="请选择护理时间"
            value-format="YYYY-MM-DD HH:mm:ss"
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item label="护理数量" prop="nursingCount">
          <el-input-number v-model="nurseForm.nursingCount" :min="1" :max="999" />
        </el-form-item>
        <el-form-item label="护理内容" prop="nursingContent">
          <el-input v-model.trim="nurseForm.nursingContent" type="textarea" :rows="3" maxlength="255" placeholder="请输入护理内容" />
        </el-form-item>
      </el-form>
      <el-alert
        v-if="currentItem.nurseNumber <= 0"
        type="warning"
        :closable="false"
        show-icon
        title="该项目剩余数量不足或已欠费，继续护理后欠费数量会继续增加。"
      />
      <template #footer>
        <div class="dialog-footer">
          <el-button @click="nurseVisible = false">取消</el-button>
          <el-button type="primary" :loading="saving" @click="submitNurse">保存护理记录</el-button>
        </div>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { Search, RefreshLeft, FirstAidKit } from '@element-plus/icons-vue'
import { get, post } from '../api/request'
import { cleanParams, genderText } from '../utils/format'

const loading = ref(false)
const customers = ref([])
const query = reactive({ name: '' })

const nowStr = () => {
  const d = new Date()
  const p = (n) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())} ${p(d.getHours())}:${p(d.getMinutes())}:${p(d.getSeconds())}`
}

const loadCustomers = async () => {
  loading.value = true
  try {
    customers.value = await get('/health/customers', cleanParams(query))
  } catch (e) {
    // ignore
  } finally {
    loading.value = false
  }
}
const reset = () => {
  query.name = ''
  loadCustomers()
}

const tagType = (tag) => (tag === '到期' || tag === '欠费' ? 'danger' : 'success')

const careVisible = ref(false)
const itemLoading = ref(false)
const current = ref({})
const items = ref([])
const loadItems = async () => {
  itemLoading.value = true
  try {
    items.value = await get('/health/customers/' + current.value.id + '/nurse-items')
  } catch (e) {
    // ignore
  } finally {
    itemLoading.value = false
  }
}
const openCare = (row) => {
  current.value = row
  items.value = []
  careVisible.value = true
  loadItems()
}

const nurseVisible = ref(false)
const saving = ref(false)
const nurseFormRef = ref()
const currentItem = ref({})
const nurseForm = reactive({
  customerNurseItemId: null,
  itemId: null,
  nursingTime: '',
  nursingCount: 1,
  nursingContent: ''
})
const nurseRules = {
  nursingTime: [{ required: true, message: '请选择护理时间', trigger: 'change' }],
  nursingCount: [{ required: true, message: '请输入护理数量', trigger: 'change' }]
}
const openNurse = (row) => {
  currentItem.value = row
  nurseForm.customerNurseItemId = row.id
  nurseForm.itemId = row.itemId
  nurseForm.nursingTime = nowStr()
  nurseForm.nursingCount = 1
  nurseForm.nursingContent = ''
  nurseVisible.value = true
}
const submitNurse = () => {
  nurseFormRef.value.validate(async (valid) => {
    if (!valid) return
    saving.value = true
    try {
      await post('/health/nurse-records', {
        customerId: current.value.id,
        customerNurseItemId: nurseForm.customerNurseItemId,
        itemId: nurseForm.itemId,
        nursingTime: nurseForm.nursingTime.replace(' ', 'T'),
        nursingCount: nurseForm.nursingCount,
        nursingContent: nurseForm.nursingContent
      })
      ElMessage.success('护理记录添加成功，护理数量已更新')
      nurseVisible.value = false
      await loadItems()
    } catch (e) {
      // ignore
    } finally {
      saving.value = false
    }
  })
}

onMounted(loadCustomers)
</script>

<style scoped>
.tip-line {
  margin-bottom: 12px;
  padding: 9px 12px;
  background: #f4f9fb;
  border-radius: 6px;
  color: #606266;
  font-size: 13px;
}
.num-danger {
  color: #f56c6c;
  font-weight: 700;
}
.num-normal {
  color: #67c23a;
  font-weight: 700;
}
</style>
