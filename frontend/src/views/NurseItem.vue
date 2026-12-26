<template>
  <div>
    <el-card shadow="never" class="page-card">
      <div class="search-bar">
        <el-input v-model.trim="query.name" placeholder="护理项目名称（模糊查询）" clearable @keyup.enter="load" />
        <span class="filter-label">状态：</span>
        <el-radio-group v-model="query.status" @change="load">
          <el-radio-button :value="1">启用</el-radio-button>
          <el-radio-button :value="2">停用</el-radio-button>
        </el-radio-group>
        <el-button type="primary" :icon="Search" @click="load">查询</el-button>
        <el-button :icon="RefreshLeft" @click="reset">重置</el-button>
        <div style="flex: 1"></div>
        <el-button type="primary" :icon="Plus" @click="openAdd">添加护理项目</el-button>
      </div>
    </el-card>

    <el-card shadow="never">
      <el-table v-loading="loading" :data="list" stripe border>
        <el-table-column prop="serialNumber" label="项目编号" width="120" />
        <el-table-column prop="nursingName" label="项目名称" min-width="130" />
        <el-table-column prop="servicePrice" label="价格" width="110" align="center" />
        <el-table-column label="状态" width="90" align="center">
          <template #default="{ row }">
            <el-tag :type="row.status === 1 ? 'success' : 'danger'">{{ statusText(row.status) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="executionCycle" label="执行周期" width="100" align="center" />
        <el-table-column prop="executionTimes" label="执行次数" width="90" align="center" />
        <el-table-column prop="message" label="描述" min-width="160" show-overflow-tooltip />
        <el-table-column label="操作" width="150" align="center" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" :icon="Edit" @click="openEdit(row)">编辑</el-button>
            <el-button link type="danger" :icon="Delete" @click="remove(row)">删除</el-button>
          </template>
        </el-table-column>
        <template #empty><el-empty description="暂无护理项目信息" /></template>
      </el-table>
    </el-card>

    <el-dialog v-model="dialogVisible" :title="form.id ? '修改护理项目' : '添加护理项目'" width="620px" destroy-on-close>
      <el-form ref="formRef" :model="form" :rules="rules" label-width="100px">
        <el-row :gutter="16">
          <el-col :span="12">
            <el-form-item label="项目编号" prop="serialNumber">
              <el-input v-model.trim="form.serialNumber" placeholder="如 HLXM0021" maxlength="20" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="项目名称" prop="nursingName">
              <el-input v-model.trim="form.nursingName" placeholder="请输入护理项目名称" maxlength="55" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="价格" prop="servicePrice">
              <el-input v-model.trim="form.servicePrice" placeholder="如 20元/次 或 免费" maxlength="55" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="状态" prop="status">
              <el-radio-group v-model="form.status">
                <el-radio :value="1">启用</el-radio>
                <el-radio :value="2">停用</el-radio>
              </el-radio-group>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="执行周期" prop="executionCycle">
              <el-select v-model="form.executionCycle" placeholder="请选择或输入" filterable allow-create default-first-option style="width: 100%">
                <el-option v-for="c in ['每天', '每周', '每月']" :key="c" :label="c" :value="c" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="执行次数" prop="executionTimes">
              <el-input v-model.trim="form.executionTimes" placeholder="如 2" maxlength="20" />
            </el-form-item>
          </el-col>
          <el-col :span="24">
            <el-form-item label="描述">
              <el-input v-model="form.message" type="textarea" :rows="3" maxlength="100" show-word-limit placeholder="请输入护理项目描述" />
            </el-form-item>
          </el-col>
        </el-row>
      </el-form>
      <div class="form-tip">修改状态为“停用”或删除项目时，系统会同步将该项目从护理级别项目配置中剔除，但不会影响客户已有的护理项目。</div>
      <template #footer>
        <div class="dialog-footer">
          <el-button @click="dialogVisible = false">取消</el-button>
          <el-button type="primary" :loading="saving" @click="submit">保存</el-button>
        </div>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Search, RefreshLeft, Plus, Edit, Delete } from '@element-plus/icons-vue'
import { get, post, put, del } from '../api/request'
import { cleanParams, statusText } from '../utils/format'

const loading = ref(false)
const list = ref([])
const query = reactive({ name: '', status: 1 })

const load = async () => {
  loading.value = true
  try {
    list.value = await get('/admin/nurse-items', cleanParams(query))
  } catch (e) {
    // ignore
  } finally {
    loading.value = false
  }
}
const reset = () => {
  query.name = ''
  query.status = 1
  load()
}

const dialogVisible = ref(false)
const saving = ref(false)
const formRef = ref()
const emptyForm = () => ({
  id: null,
  serialNumber: '',
  nursingName: '',
  servicePrice: '',
  status: 1,
  executionCycle: '每天',
  executionTimes: '1',
  message: ''
})
const form = reactive(emptyForm())
const rules = {
  serialNumber: [{ required: true, message: '请输入项目编号', trigger: 'blur' }],
  nursingName: [{ required: true, message: '请输入项目名称', trigger: 'blur' }],
  servicePrice: [{ required: true, message: '请输入价格', trigger: 'blur' }],
  status: [{ required: true, message: '请选择状态', trigger: 'change' }],
  executionCycle: [{ required: true, message: '请选择执行周期', trigger: 'change' }],
  executionTimes: [{ required: true, message: '请输入执行次数', trigger: 'blur' }]
}
const openAdd = () => {
  Object.assign(form, emptyForm())
  dialogVisible.value = true
}
const openEdit = (row) => {
  Object.assign(form, emptyForm())
  Object.keys(form).forEach((key) => {
    if (row[key] !== undefined) form[key] = row[key]
  })
  dialogVisible.value = true
}
const submit = () => {
  formRef.value.validate(async (valid) => {
    if (!valid) return
    saving.value = true
    try {
      const payload = {
        serialNumber: form.serialNumber,
        nursingName: form.nursingName,
        servicePrice: form.servicePrice,
        status: form.status,
        executionCycle: form.executionCycle,
        executionTimes: form.executionTimes,
        message: form.message
      }
      if (form.id) {
        const oldStatus = (list.value.find((i) => i.id === form.id) || {}).status
        await put('/admin/nurse-items/' + form.id, payload)
        ElMessage.success(oldStatus === 1 && form.status === 2 ? '修改成功，已从护理级别项目中剔除' : '护理项目修改成功')
      } else {
        await post('/admin/nurse-items', payload)
        ElMessage.success('护理项目添加成功')
      }
      dialogVisible.value = false
      load()
    } catch (e) {
      // ignore
    } finally {
      saving.value = false
    }
  })
}

const remove = (row) => {
  ElMessageBox.confirm(`确定删除护理项目【${row.nursingName}】吗？删除后该项目将从护理级别项目配置中剔除，但不会影响客户已有的护理项目。`, '删除确认', {
    confirmButtonText: '确定删除',
    cancelButtonText: '取消',
    type: 'warning'
  }).then(async () => {
    try {
      await del('/admin/nurse-items/' + row.id)
      ElMessage.success('护理项目删除成功')
      load()
    } catch (e) {
      // ignore
    }
  }).catch(() => {})
}

onMounted(load)
</script>

<style scoped>
.filter-label {
  color: #606266;
}
</style>
