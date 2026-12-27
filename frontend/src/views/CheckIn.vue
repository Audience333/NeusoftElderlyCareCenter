<template>
  <div>
    <el-card shadow="never" class="page-card">
      <div class="search-bar">
        <el-input v-model.trim="query.name" placeholder="客户姓名（模糊查询）" clearable @keyup.enter="load" />
        <el-radio-group v-model="query.type" @change="load">
          <el-radio-button :value="0">自理老人</el-radio-button>
          <el-radio-button :value="1">护理老人</el-radio-button>
        </el-radio-group>
        <el-select v-model="query.scope" style="width: 130px" @change="load">
          <el-option label="在住客户" value="active" />
          <el-option label="已退住档案" value="discharged" />
          <el-option label="全部档案" value="all" />
        </el-select>
        <el-button type="primary" :icon="Search" @click="load">查询</el-button>
        <el-button :icon="RefreshLeft" @click="reset">重置</el-button>
        <div style="flex: 1"></div>
        <el-button type="primary" :icon="Plus" @click="openAdd">新增入住登记</el-button>
      </div>
    </el-card>

    <el-card shadow="never">
      <el-table v-loading="loading" :data="list" stripe border>
        <el-table-column prop="customerName" label="客户姓名" width="100" fixed="left" />
        <el-table-column prop="customerAge" label="年龄" width="65" align="center" />
        <el-table-column label="性别" width="65" align="center">
          <template #default="{ row }">{{ genderText(row.customerSex) }}</template>
        </el-table-column>
        <el-table-column prop="idcard" label="身份证号" min-width="170" show-overflow-tooltip />
        <el-table-column prop="bloodType" label="血型" width="70" align="center" />
        <el-table-column prop="familyMember" label="家属" width="90" />
        <el-table-column prop="contactTel" label="联系电话" width="125" />
        <el-table-column prop="buildingNo" label="楼栋" width="70" align="center" />
        <el-table-column prop="roomNo" label="房间号" width="80" align="center" />
        <el-table-column prop="bedNo" label="床位号" width="90" align="center" />
        <el-table-column prop="checkinDate" label="入住时间" width="110" align="center" />
        <el-table-column prop="expirationDate" label="合同到期时间" width="120" align="center" />
        <el-table-column label="护理级别" width="100" align="center">
          <template #default="{ row }">
            <el-tag v-if="row.levelName" type="success" effect="plain">{{ row.levelName }}</el-tag>
            <span v-else class="muted">未设置</span>
          </template>
        </el-table-column>
        <el-table-column label="健康管家" width="95" align="center">
          <template #default="{ row }">{{ row.userName || '未分配' }}</template>
        </el-table-column>
        <el-table-column label="操作" width="140" align="center" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" :icon="Edit" @click="openEdit(row)">编辑</el-button>
            <el-button link type="danger" :icon="Delete" @click="remove(row)">删除</el-button>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty description="暂无客户信息" />
        </template>
      </el-table>
    </el-card>

    <el-dialog v-model="dialogVisible" :title="form.id ? '修改客户信息' : '客户入住登记'" width="860px" destroy-on-close :close-on-click-modal="false">
      <el-form ref="formRef" :model="form" :rules="rules" label-width="110px">
        <el-row :gutter="16">
          <el-col :span="12">
            <el-form-item label="客户姓名" prop="customerName">
              <el-input v-model.trim="form.customerName" placeholder="请输入客户姓名" maxlength="20" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="性别" prop="customerSex">
              <el-radio-group v-model="form.customerSex">
                <el-radio :value="0">男</el-radio>
                <el-radio :value="1">女</el-radio>
              </el-radio-group>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="出生日期" prop="birthday">
              <el-date-picker
                v-model="form.birthday"
                type="date"
                placeholder="请选择出生日期"
                value-format="YYYY-MM-DD"
                :disabled-date="(d) => d.getTime() > Date.now()"
                style="width: 100%"
                @change="onBirthdayChange"
              />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="年龄">
              <el-input v-model="form.customerAge" disabled placeholder="根据出生日期自动计算" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="身份证号" prop="idcard">
              <el-input v-model.trim="form.idcard" placeholder="请输入身份证号" maxlength="18" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="血型" prop="bloodType">
              <el-select v-model="form.bloodType" placeholder="请选择血型" style="width: 100%">
                <el-option v-for="b in ['A', 'B', 'AB', 'O', '其他']" :key="b" :label="b" :value="b" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="家属" prop="familyMember">
              <el-input v-model.trim="form.familyMember" placeholder="请输入家属姓名" maxlength="20" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="联系电话" prop="contactTel">
              <el-input v-model.trim="form.contactTel" placeholder="请输入联系电话" maxlength="20" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="楼栋">
              <el-input v-model="form.buildingNo" disabled />
              <div class="form-tip">楼栋信息固定为 606，不进行维护</div>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="房间号" prop="roomNo">
              <el-select
                v-model="form.roomNo"
                placeholder="请选择房间（按楼层分组）"
                filterable
                :disabled="!!form.id"
                style="width: 100%"
                @change="onRoomChange"
              >
                <el-option-group v-for="group in roomGroups" :key="group.roomFloor" :label="group.roomFloor">
                  <el-option
                    v-for="room in group.rooms"
                    :key="room.roomNo"
                    :label="room.roomNo + ' 房间'"
                    :value="String(room.roomNo)"
                  />
                </el-option-group>
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="床位号" prop="bedId">
              <el-select
                v-model="form.bedId"
                placeholder="请先选择房间"
                :disabled="!!form.id || !form.roomNo"
                :loading="bedLoading"
                style="width: 100%"
              >
                <el-option v-for="bed in availableBeds" :key="bed.id" :label="bed.bedNo" :value="bed.id" />
              </el-select>
              <div v-if="form.id" class="form-tip">如需换床，请到“床位管理”中办理床位调换</div>
              <div v-else-if="form.roomNo && !bedLoading && availableBeds.length === 0" class="form-tip">该房间暂无空闲床位</div>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="入住时间" prop="checkinDate">
              <el-date-picker
                v-model="form.checkinDate"
                type="date"
                placeholder="请选择入住时间"
                value-format="YYYY-MM-DD"
                style="width: 100%"
              />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="合同到期时间" prop="expirationDate">
              <el-date-picker
                v-model="form.expirationDate"
                type="date"
                placeholder="请选择合同到期时间"
                value-format="YYYY-MM-DD"
                :disabled-date="(d) => form.checkinDate && dateToStr(d) < form.checkinDate"
                style="width: 100%"
              />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="身心状况">
              <el-input v-model="form.psychosomaticState" placeholder="请输入身心状况" maxlength="255" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="注意事项">
              <el-input v-model="form.attention" placeholder="请输入注意事项" maxlength="255" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="身高">
              <el-input v-model.trim="form.height" placeholder="如 170cm" maxlength="20" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="体重">
              <el-input v-model.trim="form.weight" placeholder="如 65kg" maxlength="20" />
            </el-form-item>
          </el-col>
        </el-row>
      </el-form>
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
import { ElMessage, ElMessageBox } from 'element-plus'
import { Search, RefreshLeft, Plus, Edit, Delete } from '@element-plus/icons-vue'
import { get, post, put, del } from '../api/request'
import { cleanParams, dateToStr, genderText, todayStr } from '../utils/format'

const loading = ref(false)
const list = ref([])
const query = reactive({ name: '', type: 0, scope: 'active' })

const load = async () => {
  loading.value = true
  try {
    list.value = await get('/admin/customers', cleanParams({ name: query.name, type: query.type, scope: query.scope }))
  } catch (e) {
    // ignore
  } finally {
    loading.value = false
  }
}
const reset = () => {
  query.name = ''
  query.type = 0
  query.scope = 'active'
  load()
}

const dialogVisible = ref(false)
const saving = ref(false)
const formRef = ref()
const roomGroups = ref([])
const vacantBeds = ref([])
const bedLoading = ref(false)
const originalBed = ref(null)

const emptyForm = () => ({
  id: null,
  customerName: '',
  customerSex: 0,
  idcard: '',
  birthday: '',
  customerAge: null,
  bloodType: '',
  familyMember: '',
  contactTel: '',
  buildingNo: '606',
  roomNo: '',
  bedId: null,
  checkinDate: todayStr(),
  expirationDate: '',
  psychosomaticState: '',
  attention: '',
  height: '',
  weight: '',
  filepath: '@/assets/tou.png'
})
const form = reactive(emptyForm())

const validateExpiration = (rule, value, callback) => {
  if (!value) {
    callback(new Error('请选择合同到期时间'))
  } else if (form.checkinDate && value < form.checkinDate) {
    callback(new Error('合同到期时间不能早于入住时间'))
  } else {
    callback()
  }
}

const rules = {
  customerName: [{ required: true, message: '请输入客户姓名', trigger: 'blur' }],
  customerSex: [{ required: true, message: '请选择性别', trigger: 'change' }],
  birthday: [{ required: true, message: '请选择出生日期', trigger: 'change' }],
  idcard: [{ required: true, message: '请输入身份证号', trigger: 'blur' }],
  bloodType: [{ required: true, message: '请选择血型', trigger: 'change' }],
  contactTel: [{ required: true, message: '请输入联系电话', trigger: 'blur' }],
  roomNo: [{ required: true, message: '请选择房间号', trigger: 'change' }],
  bedId: [{ required: true, message: '请选择床位号', trigger: 'change' }],
  checkinDate: [{ required: true, message: '请选择入住时间', trigger: 'change' }],
  expirationDate: [{ required: true, validator: validateExpiration, trigger: 'change' }]
}

// 编辑时当前床位可能不是空闲床位，需要一并展示
const availableBeds = computed(() => {
  if (form.id && originalBed.value) {
    const exists = vacantBeds.value.some((b) => b.id === originalBed.value.id)
    return exists ? vacantBeds.value : [originalBed.value, ...vacantBeds.value]
  }
  return vacantBeds.value
})

const calcAge = (birthday) => {
  if (!birthday) return null
  const [y, m, d] = birthday.split('-').map(Number)
  const now = new Date()
  let age = now.getFullYear() - y
  if (now.getMonth() + 1 < m || (now.getMonth() + 1 === m && now.getDate() < d)) age--
  return Math.max(age, 0)
}
const onBirthdayChange = (val) => {
  form.customerAge = calcAge(val)
}

const loadRooms = async () => {
  if (roomGroups.value.length > 0) return
  try {
    roomGroups.value = await get('/admin/rooms')
  } catch (e) {
    // ignore
  }
}

const fetchBeds = async (roomNo) => {
  vacantBeds.value = []
  if (!roomNo) return
  bedLoading.value = true
  try {
    vacantBeds.value = await get('/admin/rooms/' + roomNo + '/beds')
  } catch (e) {
    // ignore
  } finally {
    bedLoading.value = false
  }
}

const onRoomChange = async (roomNo) => {
  form.bedId = null
  await fetchBeds(roomNo)
}

const openAdd = async () => {
  Object.assign(form, emptyForm())
  form.expirationDate = ''
  originalBed.value = null
  vacantBeds.value = []
  dialogVisible.value = true
  await loadRooms()
}

const openEdit = async (row) => {
  Object.assign(form, emptyForm())
  Object.keys(form).forEach((key) => {
    if (row[key] !== undefined && row[key] !== null) form[key] = row[key]
  })
  form.buildingNo = '606'
  originalBed.value = { id: row.bedId, bedNo: row.bedNo }
  dialogVisible.value = true
  await loadRooms()
  await fetchBeds(form.roomNo)
}

const submit = () => {
  formRef.value.validate(async (valid) => {
    if (!valid) return
    if (form.expirationDate < form.checkinDate) {
      ElMessage.warning('合同到期时间不能早于入住时间')
      return
    }
    saving.value = true
    try {
      const payload = {
        customerName: form.customerName,
        customerSex: form.customerSex,
        idcard: form.idcard,
        birthday: form.birthday,
        customerAge: form.customerAge,
        bloodType: form.bloodType,
        familyMember: form.familyMember,
        contactTel: form.contactTel,
        buildingNo: '606',
        roomNo: form.roomNo,
        bedId: form.bedId,
        checkinDate: form.checkinDate,
        expirationDate: form.expirationDate,
        psychosomaticState: form.psychosomaticState,
        attention: form.attention,
        height: form.height,
        weight: form.weight,
        filepath: form.filepath || '@/assets/tou.png'
      }
      if (form.id) {
        await put('/admin/customers/' + form.id, payload)
        ElMessage.success('客户信息修改成功')
      } else {
        await post('/admin/customers', payload)
        ElMessage.success('客户入住登记成功')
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
  ElMessageBox.confirm(
    `确定删除客户【${row.customerName}】吗？删除后客户信息将被隐藏，当前床位将恢复为空闲，床位使用详情同时失效。`,
    '删除确认',
    { confirmButtonText: '确定删除', cancelButtonText: '取消', type: 'warning' }
  ).then(async () => {
    try {
      await del('/admin/customers/' + row.id)
      ElMessage.success('客户信息删除成功')
      load()
    } catch (e) {
      // ignore
    }
  }).catch(() => {})
}

onMounted(load)
</script>
