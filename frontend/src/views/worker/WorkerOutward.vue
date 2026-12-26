<template>
  <div>
    <el-card shadow="never" class="page-card">
      <template #header>
        <div class="card-header">
          <span>我的服务客户</span>
          <span class="muted">选择客户后可为其提交外出申请</span>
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
            <el-button type="primary" size="small" :icon="Location" @click="openApply(row)">外出申请</el-button>
          </template>
        </el-table-column>
        <template #empty><el-empty description="暂无服务的客户" /></template>
      </el-table>
    </el-card>

    <el-card shadow="never">
      <template #header>
        <div class="card-header">
          <span>外出申请记录</span>
          <span class="muted">老人回院后请及时登记实际回院时间</span>
        </div>
      </template>
      <div class="search-bar">
        <el-input v-model.trim="appQuery.customerName" placeholder="客户姓名（模糊查询）" clearable @keyup.enter="loadApps" />
        <el-button type="primary" :icon="Search" @click="loadApps">查询</el-button>
        <el-button :icon="RefreshLeft" @click="resetApps">重置</el-button>
      </div>
      <el-table v-loading="appLoading" :data="apps" stripe border>
        <el-table-column prop="customerName" label="客户姓名" width="100" />
        <el-table-column prop="outgoingReason" label="外出事由" min-width="130" show-overflow-tooltip />
        <el-table-column prop="outgoingTime" label="外出时间" width="110" align="center" />
        <el-table-column prop="expectedReturnTime" label="预计回院时间" width="115" align="center" />
        <el-table-column label="实际回院时间" width="115" align="center">
          <template #default="{ row }">{{ row.actualReturnTime || '未回院' }}</template>
        </el-table-column>
        <el-table-column prop="escorted" label="陪同人" width="85" />
        <el-table-column prop="escortedTel" label="陪同人电话" width="125" />
        <el-table-column label="审批状态" width="100" align="center">
          <template #default="{ row }">
            <el-tag :type="auditTag(row.auditStatus)">{{ auditText(row.auditStatus) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="120" align="center" fixed="right">
          <template #default="{ row }">
            <el-button v-if="!row.actualReturnTime" type="success" size="small" :icon="Clock" @click="openReturn(row)">回院登记</el-button>
            <span v-else class="muted">已回院</span>
          </template>
        </el-table-column>
        <template #empty><el-empty description="暂无外出申请记录" /></template>
      </el-table>
    </el-card>

    <!-- 外出申请 -->
    <el-dialog v-model="applyVisible" title="提交外出申请" width="540px" destroy-on-close>
      <el-form ref="formRef" :model="form" :rules="rules" label-width="100px">
        <el-form-item label="客户姓名">
          <span>{{ form.customerName }}</span>
        </el-form-item>
        <el-form-item label="外出事由" prop="outgoingReason">
          <el-input v-model.trim="form.outgoingReason" placeholder="请输入外出事由" maxlength="100" />
        </el-form-item>
        <el-form-item label="外出时间" prop="outgoingTime">
          <el-date-picker v-model="form.outgoingTime" type="date" value-format="YYYY-MM-DD" placeholder="请选择外出时间" style="width: 100%" />
        </el-form-item>
        <el-form-item label="预计回院时间" prop="expectedReturnTime">
          <el-date-picker
            v-model="form.expectedReturnTime"
            type="date"
            value-format="YYYY-MM-DD"
            placeholder="请选择预计回院时间"
            :disabled-date="(d) => form.outgoingTime && dateToStr(d) < form.outgoingTime"
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item label="陪同人">
          <el-input v-model.trim="form.escorted" placeholder="请输入陪同人姓名" maxlength="50" />
        </el-form-item>
        <el-form-item label="与老人关系">
          <el-input v-model.trim="form.relation" placeholder="如：父子、母女" maxlength="50" />
        </el-form-item>
        <el-form-item label="陪同人电话">
          <el-input v-model.trim="form.escortedTel" placeholder="请输入陪同人电话" maxlength="50" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="form.remarks" placeholder="选填" maxlength="100" />
        </el-form-item>
      </el-form>
      <div class="form-tip">提交后审批状态为“已提交”，管理员审核通过后床位状态将变为“外出”。</div>
      <template #footer>
        <div class="dialog-footer">
          <el-button @click="applyVisible = false">取消</el-button>
          <el-button type="primary" :loading="saving" @click="submitApply">提交申请</el-button>
        </div>
      </template>
    </el-dialog>

    <!-- 回院登记 -->
    <el-dialog v-model="returnVisible" title="回院登记" width="430px" destroy-on-close>
      <el-form label-width="100px">
        <el-form-item label="客户姓名"><span>{{ returnRow.customerName }}</span></el-form-item>
        <el-form-item label="外出时间"><span>{{ returnRow.outgoingTime }}</span></el-form-item>
        <el-form-item label="实际回院时间" required>
          <el-date-picker
            v-model="returnForm.actualReturnTime"
            type="date"
            value-format="YYYY-MM-DD"
            placeholder="请选择实际回院时间"
            :disabled-date="(d) => returnRow.outgoingTime && dateToStr(d) < returnRow.outgoingTime"
            style="width: 100%"
          />
        </el-form-item>
      </el-form>
      <div class="form-tip">登记回院时间后，若该外出申请已审核通过，客户当前床位状态将恢复为“有人”。</div>
      <template #footer>
        <div class="dialog-footer">
          <el-button @click="returnVisible = false">取消</el-button>
          <el-button type="primary" :loading="saving" @click="submitReturn">确认登记</el-button>
        </div>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { Search, RefreshLeft, Location, Clock } from '@element-plus/icons-vue'
import { get, post, put } from '../../api/request'
import { addDaysStr, auditTag, auditText, cleanParams, dateToStr, genderText, todayStr } from '../../utils/format'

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
    apps.value = await get('/health/outwards', cleanParams(appQuery))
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
  outgoingReason: '',
  outgoingTime: todayStr(),
  expectedReturnTime: addDaysStr(todayStr(), 1),
  escorted: '',
  relation: '',
  escortedTel: '',
  remarks: ''
})
const validateExpected = (rule, value, callback) => {
  if (!value) callback(new Error('请选择预计回院时间'))
  else if (form.outgoingTime && value < form.outgoingTime) callback(new Error('预计回院时间不能早于外出时间'))
  else callback()
}
const rules = {
  outgoingReason: [{ required: true, message: '请输入外出事由', trigger: 'blur' }],
  outgoingTime: [{ required: true, message: '请选择外出时间', trigger: 'change' }],
  expectedReturnTime: [{ required: true, validator: validateExpected, trigger: 'change' }]
}
const openApply = (row) => {
  form.customerId = row.id
  form.customerName = row.customerName
  form.outgoingReason = ''
  form.outgoingTime = todayStr()
  form.expectedReturnTime = addDaysStr(todayStr(), 1)
  form.escorted = ''
  form.relation = ''
  form.escortedTel = ''
  form.remarks = ''
  applyVisible.value = true
}
const submitApply = () => {
  formRef.value.validate(async (valid) => {
    if (!valid) return
    saving.value = true
    try {
      await post('/health/outwards', {
        customerId: form.customerId,
        outgoingReason: form.outgoingReason,
        outgoingTime: form.outgoingTime,
        expectedReturnTime: form.expectedReturnTime,
        escorted: form.escorted,
        relation: form.relation,
        escortedTel: form.escortedTel,
        remarks: form.remarks
      })
      ElMessage.success('外出申请提交成功')
      applyVisible.value = false
      loadApps()
    } catch (e) {
      // ignore
    } finally {
      saving.value = false
    }
  })
}

const returnVisible = ref(false)
const returnRow = ref({})
const returnForm = reactive({ actualReturnTime: todayStr() })
const openReturn = (row) => {
  returnRow.value = row
  returnForm.actualReturnTime = todayStr()
  returnVisible.value = true
}
const submitReturn = async () => {
  if (!returnForm.actualReturnTime) {
    ElMessage.warning('请选择实际回院时间')
    return
  }
  saving.value = true
  try {
    await put('/health/outwards/' + returnRow.value.id + '/return', { actualReturnTime: returnForm.actualReturnTime })
    ElMessage.success('回院登记成功')
    returnVisible.value = false
    loadApps()
  } catch (e) {
    // ignore
  } finally {
    saving.value = false
  }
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
