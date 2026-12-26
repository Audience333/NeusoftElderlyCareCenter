<template>
  <div>
    <el-card shadow="never" class="page-card">
      <div class="search-bar">
        <el-input v-model.trim="query.customerName" placeholder="客户姓名（模糊查询）" clearable @keyup.enter="load" />
        <el-date-picker
          v-model="query.startDate"
          type="date"
          placeholder="入住日期"
          value-format="YYYY-MM-DD"
          clearable
          style="width: 180px"
        />
        <el-select v-model="query.status" style="width: 150px">
          <el-option label="正在使用" value="using" />
          <el-option label="使用历史" value="history" />
          <el-option label="全部" value="all" />
        </el-select>
        <el-button type="primary" :icon="Search" @click="load">查询</el-button>
        <el-button :icon="RefreshLeft" @click="reset">重置</el-button>
      </div>
    </el-card>

    <el-card shadow="never">
      <el-table v-loading="loading" :data="list" stripe border>
        <el-table-column prop="customerName" label="客户姓名" min-width="100" />
        <el-table-column prop="customerPhone" label="联系电话" min-width="130" />
        <el-table-column prop="bedDetails" label="床位详情" min-width="130" />
        <el-table-column prop="roomNo" label="房间号" width="90" align="center" />
        <el-table-column prop="bedNo" label="床位号" width="100" align="center" />
        <el-table-column prop="startDate" label="入住日期" width="120" align="center" />
        <el-table-column prop="endDate" label="结束日期" width="120" align="center" />
        <el-table-column label="使用状态" width="110" align="center">
          <template #default="{ row }">
            <el-tag :type="row.isDeleted === 0 ? 'success' : 'info'" effect="plain">
              {{ row.isDeleted === 0 ? '正在使用' : '使用历史' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="220" align="center" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" :icon="EditPen" @click="openEdit(row)">修改结束时间</el-button>
            <el-button v-if="row.isDeleted === 0" link type="warning" :icon="Switch" @click="openSwap(row)">床位调换</el-button>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty description="暂无床位使用记录" />
        </template>
      </el-table>
    </el-card>

    <!-- 修改结束时间 -->
    <el-dialog v-model="editVisible" title="修改床位使用结束时间" width="440px" destroy-on-close>
      <el-form label-width="110px">
        <el-form-item label="客户姓名">
          <span>{{ editRow.customerName }}（{{ editRow.bedDetails }}）</span>
        </el-form-item>
        <el-form-item label="开始日期">
          <span>{{ editRow.startDate }}</span>
        </el-form-item>
        <el-form-item label="结束日期" required>
          <el-date-picker
            v-model="editForm.endDate"
            type="date"
            placeholder="请选择结束日期"
            value-format="YYYY-MM-DD"
            :disabled-date="(d) => editRow.startDate && dateToStr(d) < editRow.startDate"
            style="width: 100%"
          />
        </el-form-item>
      </el-form>
      <div class="form-tip">床位使用详情仅允许修改结束时间，其他信息不可修改。</div>
      <template #footer>
        <div class="dialog-footer">
          <el-button @click="editVisible = false">取消</el-button>
          <el-button type="primary" :loading="saving" @click="submitEdit">保存</el-button>
        </div>
      </template>
    </el-dialog>

    <!-- 床位调换 -->
    <el-dialog v-model="swapVisible" title="床位调换" width="500px" destroy-on-close>
      <el-alert type="info" :closable="false" show-icon style="margin-bottom: 16px">
        <template #title>床位调换只能当天办理且只能调换到空闲床位；调换后旧床位记录失效，新床位记录从当天开始。</template>
      </el-alert>
      <el-form label-width="100px">
        <el-form-item label="客户姓名">
          <span>{{ swapRow.customerName }}</span>
        </el-form-item>
        <el-form-item label="当前床位">
          <el-tag type="danger" effect="plain">{{ swapRow.bedDetails }}</el-tag>
          <span class="muted" style="margin-left: 8px">房间 {{ swapRow.roomNo }}</span>
        </el-form-item>
        <el-form-item label="新房间号" required>
          <el-select v-model="swapForm.roomNo" placeholder="请选择房间（按楼层分组）" filterable style="width: 100%" @change="onRoomChange">
            <el-option-group v-for="group in roomGroups" :key="group.roomFloor" :label="group.roomFloor">
              <el-option
                v-for="room in group.rooms"
                :key="room.roomNo"
                :label="room.roomNo + ' 房间'"
                :value="String(room.roomNo)"
                :disabled="String(room.roomNo) === String(swapRow.roomNo)"
              />
            </el-option-group>
          </el-select>
        </el-form-item>
        <el-form-item label="新床位号" required>
          <el-select v-model="swapForm.newBedId" placeholder="请先选择房间" :disabled="!swapForm.roomNo" :loading="bedLoading" style="width: 100%">
            <el-option v-for="bed in vacantBeds" :key="bed.id" :label="bed.bedNo" :value="bed.id" />
          </el-select>
          <div v-if="swapForm.roomNo && !bedLoading && vacantBeds.length === 0" class="form-tip">该房间暂无空闲床位，请选择其他房间。</div>
        </el-form-item>
      </el-form>
      <template #footer>
        <div class="dialog-footer">
          <el-button @click="swapVisible = false">取消</el-button>
          <el-button type="primary" :loading="saving" :disabled="!swapForm.newBedId" @click="submitSwap">确认调换</el-button>
        </div>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { Search, RefreshLeft, EditPen, Switch } from '@element-plus/icons-vue'
import { get, post, put } from '../api/request'
import { cleanParams, dateToStr } from '../utils/format'

const loading = ref(false)
const list = ref([])
const query = reactive({ customerName: '', startDate: '', status: 'using' })

const load = async () => {
  loading.value = true
  try {
    list.value = await get('/admin/bed-details', cleanParams(query))
  } catch (e) {
    // ignore
  } finally {
    loading.value = false
  }
}
const reset = () => {
  query.customerName = ''
  query.startDate = ''
  query.status = 'using'
  load()
}

// 修改结束时间
const editVisible = ref(false)
const editRow = ref({})
const editForm = reactive({ endDate: '' })
const saving = ref(false)
const openEdit = (row) => {
  editRow.value = row
  editForm.endDate = row.endDate
  editVisible.value = true
}
const submitEdit = async () => {
  if (!editForm.endDate) {
    ElMessage.warning('请选择结束日期')
    return
  }
  saving.value = true
  try {
    await put('/admin/bed-details/' + editRow.value.id, { endDate: editForm.endDate })
    ElMessage.success('床位结束时间修改成功')
    editVisible.value = false
    load()
  } catch (e) {
    // ignore
  } finally {
    saving.value = false
  }
}

// 床位调换
const swapVisible = ref(false)
const swapRow = ref({})
const swapForm = reactive({ roomNo: '', newBedId: null })
const roomGroups = ref([])
const vacantBeds = ref([])
const bedLoading = ref(false)
const openSwap = async (row) => {
  swapRow.value = row
  swapForm.roomNo = ''
  swapForm.newBedId = null
  vacantBeds.value = []
  swapVisible.value = true
  try {
    roomGroups.value = await get('/admin/rooms')
  } catch (e) {
    // ignore
  }
}
const onRoomChange = async (roomNo) => {
  swapForm.newBedId = null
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
const submitSwap = async () => {
  if (!swapForm.newBedId) {
    ElMessage.warning('请选择新床位')
    return
  }
  saving.value = true
  try {
    await post('/admin/bed-details/swap', { customerId: swapRow.value.customerId, newBedId: swapForm.newBedId })
    ElMessage.success('床位调换成功')
    swapVisible.value = false
    load()
  } catch (e) {
    // ignore
  } finally {
    saving.value = false
  }
}

onMounted(load)
</script>
