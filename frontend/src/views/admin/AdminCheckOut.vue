<template>
  <div>
    <el-card shadow="never" class="page-card">
      <div class="search-bar">
        <el-input v-model.trim="query.customerName" placeholder="客户姓名（模糊查询）" clearable @keyup.enter="load" />
        <el-button type="primary" :icon="Search" @click="load">查询</el-button>
        <el-button :icon="RefreshLeft" @click="reset">重置</el-button>
      </div>
    </el-card>

    <el-card shadow="never">
      <el-table v-loading="loading" :data="list" stripe border>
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
        <el-table-column prop="remarks" label="备注" min-width="120" show-overflow-tooltip />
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
        <el-table-column label="操作" width="100" align="center" fixed="right">
          <template #default="{ row }">
            <el-button v-if="row.auditStatus === 0" type="primary" size="small" :icon="Stamp" @click="openAudit(row)">审批</el-button>
            <span v-else class="muted">已处理</span>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty description="暂无退住登记信息" />
        </template>
      </el-table>
    </el-card>

    <el-dialog v-model="auditVisible" title="退住申请审批" width="470px" destroy-on-close>
      <el-descriptions :column="1" border size="small">
        <el-descriptions-item label="客户姓名">{{ auditRow.customerName }}</el-descriptions-item>
        <el-descriptions-item label="退住类型">{{ retreatTypeText(auditRow.retreatType) }}</el-descriptions-item>
        <el-descriptions-item label="退住时间">{{ auditRow.retreatTime }}</el-descriptions-item>
        <el-descriptions-item label="退住原因">{{ auditRow.retreatReason || '-' }}</el-descriptions-item>
      </el-descriptions>
      <el-alert type="info" :closable="false" show-icon style="margin: 14px 0">
        <template #title>
          <template v-if="auditForm.auditStatus === 1 && (auditRow.retreatType === 0 || auditRow.retreatType === 1)">
            审核通过后，该客户当前正在使用的床位状态将修改为“空闲”。
          </template>
          <template v-else-if="auditForm.auditStatus === 1 && auditRow.retreatType === 2">
            保留床位审核通过后，床位状态保持不变。
          </template>
          <template v-else>审批不通过不会改变床位状态。</template>
        </template>
      </el-alert>
      <el-form label-width="90px">
        <el-form-item label="审批结果" required>
          <el-radio-group v-model="auditForm.auditStatus">
            <el-radio :value="1">通过</el-radio>
            <el-radio :value="2">不通过</el-radio>
          </el-radio-group>
        </el-form-item>
      </el-form>
      <template #footer>
        <div class="dialog-footer">
          <el-button @click="auditVisible = false">取消</el-button>
          <el-button type="primary" :loading="saving" @click="submitAudit">提交审批</el-button>
        </div>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { Search, RefreshLeft, Stamp } from '@element-plus/icons-vue'
import { get, put } from '../../api/request'
import { auditTag, auditText, retreatTypeText, cleanParams } from '../../utils/format'

const loading = ref(false)
const list = ref([])
const query = reactive({ customerName: '' })

const load = async () => {
  loading.value = true
  try {
    list.value = await get('/admin/backdowns', cleanParams(query))
  } catch (e) {
    // ignore
  } finally {
    loading.value = false
  }
}
const reset = () => {
  query.customerName = ''
  load()
}

const auditVisible = ref(false)
const auditRow = ref({})
const auditForm = reactive({ auditStatus: 1 })
const saving = ref(false)
const openAudit = (row) => {
  auditRow.value = row
  auditForm.auditStatus = 1
  auditVisible.value = true
}
const submitAudit = async () => {
  saving.value = true
  try {
    await put('/admin/backdowns/' + auditRow.value.id + '/audit', { auditStatus: auditForm.auditStatus })
    ElMessage.success('退住申请审批完成')
    auditVisible.value = false
    load()
  } catch (e) {
    // ignore
  } finally {
    saving.value = false
  }
}

onMounted(load)
</script>
