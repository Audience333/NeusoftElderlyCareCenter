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
        <el-button @click="openRolePerm">角色权限</el-button>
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
        <el-table-column label="操作" width="250" align="center" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" :icon="Edit" @click="openEdit(row)">编辑</el-button>
            <el-button link type="warning" @click="resetPwd(row)">重置密码</el-button>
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
          <el-col :span="24" v-if="form.roleId === 3 || form.roleId === 13">
            <el-form-item label="门户功能位">
              <el-checkbox-group v-model="form.portalFlags">
                <el-checkbox v-for="f in portalFlagOptions" :key="f.value" :value="f.value">{{ f.label }}</el-checkbox>
              </el-checkbox-group>
              <div class="form-tip" style="width:100%">家属/监护人默认全量；老人本人默认仅“查看/呼叫/评价”。未勾选的功能后端接口将拒绝。</div>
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

    <!-- 角色动作权限（permission / role_permission） -->
    <el-dialog v-model="rolePermVisible" title="角色动作权限配置" width="720px" destroy-on-close>
      <el-alert type="info" :closable="false" show-icon style="margin-bottom: 12px"
                title="权限点控制运营中心等模块的写操作（如故障维修、清洁验收、特批审批、价目/合同维护等）；查询类接口对具备模块基础访问权的角色开放。" />
      <el-form label-width="90px">
        <el-form-item label="系统角色">
          <el-select v-model="rolePermRoleId" style="width: 260px" @change="loadRolePerm">
            <el-option v-for="r in roles" :key="r.id" :label="r.id + ' - ' + r.name" :value="r.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="权限点">
          <el-checkbox-group v-model="rolePermCodes" style="display:flex;flex-direction:column;gap:2px;max-height:360px;overflow:auto">
            <el-checkbox v-for="p in allPermissions" :key="p.code" :value="p.code">{{ p.name }}（{{ p.code }}）</el-checkbox>
          </el-checkbox-group>
        </el-form-item>
      </el-form>
      <template #footer>
        <div class="dialog-footer">
          <el-button @click="rolePermVisible = false">取消</el-button>
          <el-button type="primary" :loading="rolePermSaving" @click="saveRolePerm">保存角色权限</el-button>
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
  password: '',
  portalFlags: []
})
const portalFlagOptions = [
  { value: 'view', label: '查看信息' }, { value: 'pay', label: '在线支付' }, { value: 'renew', label: '在线续费' },
  { value: 'request', label: '提交申请' }, { value: 'ticket', label: '投诉/建议/工单' }, { value: 'call', label: '一键呼叫' }, { value: 'evaluate', label: '评价' }
]
const defaultFlagsFor = (roleId) => {
  if (roleId === 3) return ['view', 'pay', 'renew', 'request', 'ticket', 'call', 'evaluate']
  if (roleId === 13) return ['view', 'call', 'evaluate']
  return []
}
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
  form.portalFlags = defaultFlagsFor(form.roleId)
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
  form.portalFlags = row.portalFlags ? String(row.portalFlags).split(',') : defaultFlagsFor(row.roleId)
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
      if (form.roleId === 3 || form.roleId === 13) payload.portalFlags = form.portalFlags.join(',')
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

// 重置密码：生成 10 位临时密码，首次登录强制修改，并解除登录失败锁定
const resetPwd = (row) => {
  ElMessageBox.confirm(`确定为【${row.nickname}（${row.username}）】重置密码吗？系统将生成随机临时密码，本人首次登录后必须修改。`, '重置密码', {
    confirmButtonText: '确认重置', cancelButtonText: '取消', type: 'warning'
  }).then(async () => {
    try {
      const res = await post(`/admin/users/${row.id}/reset-password`, {})
      ElMessageBox.alert(`临时密码：${res.tempPassword}（仅显示一次，请转交本人并提醒首次登录修改）`, '密码已重置', { confirmButtonText: '我知道了', type: 'success' })
    } catch (e) { /* ignore */ }
  }).catch(() => {})
}

// 角色动作权限配置
const rolePermVisible = ref(false)
const rolePermSaving = ref(false)
const rolePermRoleId = ref(4)
const allPermissions = ref([])
const rolePermCodes = ref([])
const loadRolePerm = async () => {
  try {
    const rows = await get(`/admin/roles/${rolePermRoleId.value}/permissions`)
    rolePermCodes.value = (rows || []).map((r) => r.code)
  } catch (e) { rolePermCodes.value = [] }
}
const openRolePerm = async () => {
  try {
    if (!allPermissions.value.length) allPermissions.value = await get('/admin/permissions')
  } catch (e) { allPermissions.value = [] }
  rolePermVisible.value = true
  loadRolePerm()
}
const saveRolePerm = async () => {
  rolePermSaving.value = true
  try {
    await put(`/admin/roles/${rolePermRoleId.value}/permissions`, { codes: rolePermCodes.value })
    ElMessage.success('角色权限已更新（即时生效）')
    rolePermVisible.value = false
  } catch (e) { /* ignore */ } finally { rolePermSaving.value = false }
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
