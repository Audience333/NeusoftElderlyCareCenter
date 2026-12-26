<template>
  <div>
    <el-card shadow="never" class="page-card">
      <div class="search-bar">
        <el-input v-model.trim="query.name" placeholder="姓名 / 账号 / 电话（模糊查询）" clearable style="width: 230px" @keyup.enter="load" />
        <el-select v-model="query.roleId" placeholder="全部角色" clearable style="width: 160px">
          <el-option v-for="r in roles" :key="r.id" :label="r.name" :value="r.id" />
        </el-select>
        <el-button type="primary" :icon="Search" @click="load">查询</el-button>
        <el-button :icon="RefreshLeft" @click="reset">重置</el-button>
        <div style="flex: 1"></div>
        <el-button type="primary" :icon="Plus" @click="openAdd">新增用户</el-button>
      </div>
    </el-card>

    <el-card shadow="never">
      <el-table v-loading="loading" :data="list" stripe border>
        <el-table-column prop="id" label="编号" width="75" align="center" />
        <el-table-column prop="nickname" label="真实姓名" width="110" />
        <el-table-column prop="username" label="系统账号" width="130" />
        <el-table-column label="系统角色" width="120" align="center">
          <template #default="{ row }">
            <el-tag :type="row.roleId === 1 ? 'danger' : 'success'" effect="plain">{{ row.roleName || '-' }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="性别" width="70" align="center">
          <template #default="{ row }">{{ userSexText(row.sex) }}</template>
        </el-table-column>
        <el-table-column prop="phoneNumber" label="电话号码" width="135" />
        <el-table-column prop="email" label="邮箱" min-width="170" show-overflow-tooltip />
        <el-table-column prop="createTime" label="创建时间" width="110" align="center" />
        <el-table-column label="操作" width="150" align="center" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" :icon="Edit" @click="openEdit(row)">编辑</el-button>
            <el-button link type="danger" :icon="Delete" :disabled="row.id === currentUserId" @click="remove(row)">删除</el-button>
          </template>
        </el-table-column>
        <template #empty><el-empty description="暂无系统用户" /></template>
      </el-table>
    </el-card>

    <el-dialog v-model="dialogVisible" :title="form.id ? '编辑用户' : '新增用户'" width="560px" destroy-on-close>
      <el-form ref="formRef" :model="form" :rules="rules" label-width="100px">
        <el-row :gutter="16">
          <el-col :span="12">
            <el-form-item label="真实姓名" prop="nickname">
              <el-input v-model.trim="form.nickname" placeholder="请输入真实姓名" maxlength="20" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="性别" prop="sex">
              <el-radio-group v-model="form.sex">
                <el-radio :value="0">女</el-radio>
                <el-radio :value="1">男</el-radio>
              </el-radio-group>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="系统账号" prop="username">
              <el-input v-model.trim="form.username" placeholder="请输入登录编码" maxlength="20" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="系统角色" prop="roleId">
              <el-select v-model="form.roleId" placeholder="请选择角色" :disabled="form.id && form.id === currentUserId" style="width: 100%">
                <el-option v-for="r in roles" :key="r.id" :label="r.name" :value="r.id" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="电话号码" prop="phoneNumber">
              <el-input v-model.trim="form.phoneNumber" placeholder="请输入电话号码" maxlength="20" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="邮箱" prop="email">
              <el-input v-model.trim="form.email" placeholder="请输入邮箱" maxlength="254" />
            </el-form-item>
          </el-col>
          <el-col :span="24">
            <el-form-item label="登录密码" prop="password">
              <el-input v-model="form.password" type="password" show-password :placeholder="form.id ? '留空表示不修改密码' : '留空则默认设置为手机号码后6位'" maxlength="20" />
            </el-form-item>
          </el-col>
        </el-row>
      </el-form>
      <div class="form-tip">员工账号由管理员在后台录入，不能自行注册；新增员工时若未填写密码，系统默认将密码设置为手机号码后 6 位。</div>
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
import { computed, onMounted, reactive, ref } from 'vue'
import { useStore } from 'vuex'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Search, RefreshLeft, Plus, Edit, Delete } from '@element-plus/icons-vue'
import { get, post, put, del } from '../api/request'
import { cleanParams, userSexText } from '../utils/format'

const store = useStore()
const currentUserId = computed(() => (store.state.user ? store.state.user.id : null))

const loading = ref(false)
const list = ref([])
const roles = ref([])
const query = reactive({ name: '', roleId: '' })

const load = async () => {
  loading.value = true
  try {
    list.value = await get('/admin/users', cleanParams(query))
  } catch (e) {
    // ignore
  } finally {
    loading.value = false
  }
}
const loadRoles = async () => {
  try {
    roles.value = await get('/admin/roles')
  } catch (e) {
    roles.value = []
  }
}
const reset = () => {
  query.name = ''
  query.roleId = ''
  load()
}

const dialogVisible = ref(false)
const saving = ref(false)
const formRef = ref()
const emptyForm = () => ({
  id: null,
  nickname: '',
  username: '',
  sex: 0,
  phoneNumber: '',
  email: '',
  roleId: roles.value.length > 1 ? roles.value[1].id : (roles.value[0] ? roles.value[0].id : null),
  password: ''
})
const form = reactive(emptyForm())
const rules = {
  nickname: [{ required: true, message: '请输入真实姓名', trigger: 'blur' }],
  username: [{ required: true, message: '请输入系统账号', trigger: 'blur' }],
  sex: [{ required: true, message: '请选择性别', trigger: 'change' }],
  phoneNumber: [{ required: true, message: '请输入电话号码', trigger: 'blur' }],
  roleId: [{ required: true, message: '请选择系统角色', trigger: 'change' }],
  email: [{ type: 'email', message: '邮箱格式不正确', trigger: 'blur' }]
}
const openAdd = () => {
  Object.assign(form, emptyForm())
  dialogVisible.value = true
}
const openEdit = (row) => {
  Object.assign(form, emptyForm())
  form.id = row.id
  form.nickname = row.nickname
  form.username = row.username
  form.sex = row.sex
  form.phoneNumber = row.phoneNumber
  form.email = row.email || ''
  form.roleId = row.roleId
  form.password = ''
  dialogVisible.value = true
}
const submit = () => {
  formRef.value.validate(async (valid) => {
    if (!valid) return
    saving.value = true
    try {
      const payload = {
        nickname: form.nickname,
        username: form.username,
        sex: form.sex,
        phoneNumber: form.phoneNumber,
        email: form.email,
        roleId: form.roleId
      }
      if (form.password) payload.password = form.password
      if (form.id) {
        await put('/admin/users/' + form.id, payload)
        ElMessage.success('用户信息修改成功')
      } else {
        await post('/admin/users', payload)
        ElMessage.success(form.password ? '用户添加成功' : '用户添加成功，初始密码为手机号码后6位')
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
  if (row.id === currentUserId.value) {
    ElMessage.warning('不能删除当前登录用户')
    return
  }
  const extra = row.roleId === 2 ? '该健康管家名下的服务客户将恢复为无管家状态；' : ''
  ElMessageBox.confirm(`确定删除用户【${row.nickname}（${row.username}）】吗？${extra}历史护理记录不受影响。`, '删除确认', {
    confirmButtonText: '确定删除',
    cancelButtonText: '取消',
    type: 'warning'
  }).then(async () => {
    try {
      await del('/admin/users/' + row.id)
      ElMessage.success('用户删除成功')
      load()
    } catch (e) {
      // ignore
    }
  }).catch(() => {})
}

onMounted(async () => {
  await loadRoles()
  load()
})
</script>
