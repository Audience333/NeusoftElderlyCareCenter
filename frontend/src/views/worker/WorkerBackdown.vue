<template>
  <div>
    <el-card shadow="never" class="page-card">
      <template #header>
        <div class="card-header">
          <span>我的服务客户</span>
          <span class="muted">选择客户后可为其提交退住申请</span>
        </div>
      </template>
      <div class="search-bar">
        <el-input v-model.trim="customerQuery.name" placeholder="客户姓名（模糊查询）" clearable @keyup.enter="loadCustomers" />
        <el-button type="primary" :icon="Search" @click="loadCustomers">查询</el-button>
        <el-button :icon="RefreshLeft" @click="resetCustomers">重置</el-button>
      </div>
      <el-table v-loading="customerLoading" :data="customers" stripe border>
        <el-table-column prop="customerName" label="客户姓名" width="110" />
        <el-table-column label="性别" width="70" align="center">
          <template #default="{ row }">{{ genderText(row.customerSex) }}</template>
        </el-table-column>
        <el-table-column prop="customerAge" label="年龄" width="70" align="center" />
        <el-table-column prop="roomNo" label="房间号" width="90" align="center" />
        <el-table-column prop="bedNo" label="床位号" width="100" align="center" />
        <el-table-column prop="contactTel" label="联系电话" width="130" />
        <el-table-column prop="levelName" label="护理级别" width="100" align="center">
          <template #default="{ row }">{{ row.levelName || '未设置' }}</template>
        </el-table-column>
        <el-table-column label="操作" width="130" align="center">
          <template #default="{ row }">
            <el-button type="primary" size="small" :icon="DArrowLeft" @click="openApply(row)">退住申请</el-button>
          </template>
        </el-table-column>
        <template #empty><el-empty description="暂无服务的客户" /></template>
      </el-table>
    </el-card>

    <el-card shadow="never">
      <template #header>
        <div class="card-header">
          <span>退住申请记录</span>
          <span class="muted">审批状态由系统管理员审核后更新</span>
        </div>
      </template>
      <div class="search-bar">
        <el-input v-model.trim="appQuery.customerName" placeholder="客户姓名（模糊查询）" clearable @keyup.enter="loadApps" />
        <el-button type="primary" :icon="Search" @click="loadApps">查询</el-button>
        <el-button :icon="RefreshLeft" @click="resetApps">重置</el-button>
      </div>
      <el-table v-loading="appLoading" :data="apps" stripe border>
        <el-table-column prop="customerName" label="客户姓名" width="100" />
        <el-table-column prop="customerRoomNo" label="房间号" width="85" align="center" />
        <el-table-column prop="customerBedNo" label="床位号" width="95" align="center" />
        <el-table-column label="退住类型" width="110" align="center">
          <template #default="{ row }">
            <el-tag :type="row.retreatType === 2 ? 'warning' : 'info'" effect="plain">{{ retreatTypeText(row.retreatType) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="retreatReason" label="退住原因" min-width="150" show-overflow-tooltip />
        <el-table-column prop="retreatTime" label="退住时间" width="115" align="center" />
        <el-table-column label="审批状态" width="100" align="center">
          <template #default="{ row }">
            <el-tag :type="auditTag(row.auditStatus)">{{ auditText(row.auditStatus) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="auditPerson" label="审批人" width="95" align="center">
          <template #default="{ row }">{{ row.auditPerson || '-' }}</template>
        </el-table-column>
        <el-table-column prop="auditTime" label="审批时间" width="115" align="center">
          <template #default="{ row }">{{ row.auditTime || '-' }}</template>
        </el-table-column>
        <template #empty><el-empty description="暂无退住申请记录" /></template>
      </el-table>
    </el-card>

    <el-dialog v-model="applyVisible" title="提交退住申请" width="500px" destroy-on-close>
      <el-form ref="formRef" :model="form" :rules="rules" label-width="95px">
        <el-form-item label="客户姓名">
          <span>{{ form.customerName }}</span>
        </el-form-item>
        <el-form-item label="退住类型" prop="retreatType">
          <el-radio-group v-model="form.retreatType">
            <el-radio :value="0">正常退住</el-radio>
            <el-radio :value="1">死亡退住</el-radio>
            <el-radio :value="2">保留床位</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="退住原因" prop="retreatReason">
          <el-input v-model.trim="form.retreatReason" type="textarea" :rows="3" maxlength="100" show-word-limit placeholder="请输入退住原因" />
        </el-form-item>
        <el-form-item label="退住时间" prop="retreatTime">
          <el-date-picker v-model="form.retreatTime" type="date" value-format="YYYY-MM-DD" placeholder="请选择退住时间" style="width: 100%" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="form.remarks" placeholder="选填" maxlength="100" />
        </el-form-item>
      </el-form>
      <div class="form-tip">提交后审批状态为“已提交”，请等待系统管理员审核。</div>
      <template #footer>
        <div class="dialog-footer">
          <el-button @click="applyVisible = false">取消</el-button>
          <el-button type="primary" :loading="saving" @click="submitApply">提交申请</el-button>
        </div>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { Search, RefreshLeft, DArrowLeft } from '@element-plus/icons-vue'
import { get, post } from '../../api/request'
import { auditTag, auditText, cleanParams, genderText, retreatTypeText, todayStr } from '../../utils/format'

const customerLoading = ref(false)
const customers = ref([])
const customerQuery = reactive({ name: '' })
const loadCustomers = async () => {
  customerLoading.value = true
  try {
    customers.value = await get('/health/customers', cleanParams(customerQuery))
  } catch (e) {
    // ignore
  } finally {
    customerLoading.value = false
  }
}
const resetCustomers = () => {
  customerQuery.name = ''
  loadCustomers()
}

const appLoading = ref(false)
const apps = ref([])
const appQuery = reactive({ customerName: '' })
const loadApps = async () => {
  appLoading.value = true
  try {
    apps.value = await get('/health/backdowns', cleanParams(appQuery))
  } catch (e) {
    // ignore
  } finally {
    appLoading.value = false
  }
}
const resetApps = () => {
  appQuery.customerName = ''
  loadApps()
}

const applyVisible = ref(false)
const saving = ref(false)
const formRef = ref()
const form = reactive({
  customerId: null,
  customerName: '',
  retreatType: 0,
  retreatReason: '',
  retreatTime: todayStr(),
  remarks: ''
})
const rules = {
  retreatType: [{ required: true, message: '请选择退住类型', trigger: 'change' }],
  retreatReason: [{ required: true, message: '请输入退住原因', trigger: 'blur' }],
  retreatTime: [{ required: true, message: '请选择退住时间', trigger: 'change' }]
}
const openApply = (row) => {
  form.customerId = row.id
  form.customerName = row.customerName
  form.retreatType = 0
  form.retreatReason = ''
  form.retreatTime = todayStr()
  form.remarks = ''
  applyVisible.value = true
}
const submitApply = () => {
  formRef.value.validate(async (valid) => {
    if (!valid) return
    saving.value = true
    try {
      await post('/health/backdowns', {
        customerId: form.customerId,
        retreatType: form.retreatType,
        retreatReason: form.retreatReason,
        retreatTime: form.retreatTime,
        remarks: form.remarks
      })
      ElMessage.success('退住申请提交成功')
      applyVisible.value = false
      loadApps()
    } catch (e) {
      // ignore
    } finally {
      saving.value = false
    }
  })
}

onMounted(() => {
  loadCustomers()
  loadApps()
})
</script>

<style scoped>
.card-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  font-weight: 600;
}
</style>
