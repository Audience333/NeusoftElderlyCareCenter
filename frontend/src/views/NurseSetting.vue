<template>
  <div>
    <el-card shadow="never" class="page-card">
      <div class="search-bar">
        <el-input v-model.trim="query.name" placeholder="客户姓名（模糊查询）" clearable @keyup.enter="load" />
        <el-button type="primary" :icon="Search" @click="load">查询</el-button>
        <el-button :icon="RefreshLeft" @click="reset">重置</el-button>
        <div style="flex: 1"></div>
        <span class="muted">未设置护理级别的客户才能设置；已设置护理级别的客户需先移除后再重新设置</span>
      </div>
    </el-card>

    <el-card shadow="never">
      <el-table v-loading="loading" :data="list" stripe border>
        <el-table-column prop="customerName" label="客户姓名" width="110" />
        <el-table-column label="性别" width="70" align="center">
          <template #default="{ row }">{{ genderText(row.customerSex) }}</template>
        </el-table-column>
        <el-table-column prop="customerAge" label="年龄" width="70" align="center" />
        <el-table-column prop="roomNo" label="房间号" width="90" align="center" />
        <el-table-column prop="bedNo" label="床位号" width="100" align="center" />
        <el-table-column prop="contactTel" label="联系电话" width="130" />
        <el-table-column label="护理级别" width="120" align="center">
          <template #default="{ row }">
            <el-tag v-if="row.levelName" type="success" effect="plain">{{ row.levelName }}</el-tag>
            <span v-else class="muted">未设置</span>
          </template>
        </el-table-column>
        <el-table-column label="老人类型" width="110" align="center">
          <template #default="{ row }">
            <el-tag :type="row.nursing ? 'primary' : 'info'" effect="plain">{{ row.nursing ? '护理老人' : '自理老人' }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="190" align="center" fixed="right">
          <template #default="{ row }">
            <el-button v-if="!row.levelId" type="primary" size="small" :icon="Setting" @click="openSet(row)">设置护理级别</el-button>
            <el-button v-else type="danger" size="small" :icon="Delete" @click="removeLevel(row)">移除护理级别</el-button>
          </template>
        </el-table-column>
        <template #empty><el-empty description="暂无客户信息" /></template>
      </el-table>
    </el-card>

    <el-dialog v-model="setVisible" :title="'设置护理级别 - ' + current.customerName" width="880px" destroy-on-close top="6vh">
      <el-alert type="warning" :closable="false" show-icon style="margin-bottom: 14px">
        <template #title>护理级别设置后不可直接更改，如需更改请先移除护理级别再重新设置；移除时会同时移除该客户当前级别的所有护理项目。</template>
      </el-alert>
      <el-form label-width="100px">
        <el-form-item label="护理级别" required>
          <el-select v-model="levelId" placeholder="请选择护理级别" style="width: 300px" @change="onLevelChange">
            <el-option v-for="lv in levels" :key="lv.id" :label="lv.levelName" :value="lv.id" />
          </el-select>
        </el-form-item>
      </el-form>

      <template v-if="levelId">
        <div class="section-title">批量添加护理项目（默认全部选中）</div>
        <div v-loading="itemLoading">
          <el-table :data="levelItems" stripe border size="small" max-height="330">
            <el-table-column width="50" align="center">
              <template #default="{ row }">
                <el-checkbox v-model="row.checked" />
              </template>
            </el-table-column>
            <el-table-column prop="serialNumber" label="项目编号" width="105" />
            <el-table-column prop="nursingName" label="项目名称" min-width="100" />
            <el-table-column prop="servicePrice" label="价格" width="90" align="center" />
            <el-table-column label="执行周期" width="110" align="center">
              <template #default="{ row }">{{ row.executionCycle || '-' }} / {{ row.executionTimes || '-' }}次</template>
            </el-table-column>
            <el-table-column label="购买数量" width="115" align="center">
              <template #default="{ row }">
                <el-input-number v-model="row.nurseNumber" :min="1" :max="999" size="small" controls-position="right" style="width: 90px" :disabled="!row.checked" />
              </template>
            </el-table-column>
            <el-table-column label="购买服务日期" width="140" align="center">
              <template #default="{ row }">
                <span>{{ row.buyTime }}</span>
              </template>
            </el-table-column>
            <el-table-column label="服务到期日期" width="150" align="center">
              <template #default="{ row }">
                <el-date-picker
                  v-model="row.maturityTime"
                  type="date"
                  value-format="YYYY-MM-DD"
                  size="small"
                  :disabled="!row.checked"
                  :disabled-date="(d) => dateToStr(d) < row.buyTime"
                  style="width: 130px"
                />
              </template>
            </el-table-column>
            <template #empty><el-empty description="该护理级别暂未配置护理项目" :image-size="60" /></template>
          </el-table>
        </div>
        <div class="form-tip" style="margin-top: 8px">
          购买服务日期默认为当前系统时间，购买数量默认为 1，服务到期日期默认为 3 个月后；已选 {{ selectedCount }} 项。
        </div>
      </template>

      <template #footer>
        <div class="dialog-footer">
          <el-button @click="setVisible = false">取消</el-button>
          <el-button type="primary" :loading="saving" :disabled="!levelId" @click="submitSet">保存设置</el-button>
        </div>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Search, RefreshLeft, Setting, Delete } from '@element-plus/icons-vue'
import { get, post, put, del } from '../api/request'
import { addMonthsStr, cleanParams, dateToStr, genderText, todayStr } from '../utils/format'

const loading = ref(false)
const list = ref([])
const query = reactive({ name: '' })

const load = async () => {
  loading.value = true
  try {
    list.value = await get('/admin/customers', cleanParams({ name: query.name }))
  } catch (e) {
    // ignore
  } finally {
    loading.value = false
  }
}
const reset = () => {
  query.name = ''
  load()
}

const setVisible = ref(false)
const saving = ref(false)
const itemLoading = ref(false)
const current = ref({})
const levels = ref([])
const levelId = ref(null)
const levelItems = ref([])

const selectedCount = computed(() => levelItems.value.filter((i) => i.checked).length)

const openSet = async (row) => {
  current.value = row
  levelId.value = null
  levelItems.value = []
  setVisible.value = true
  try {
    levels.value = await get('/admin/nurse-levels', { status: 1 })
  } catch (e) {
    levels.value = []
  }
}

const onLevelChange = async (id) => {
  levelItems.value = []
  if (!id) return
  itemLoading.value = true
  try {
    const items = await get('/admin/nurse-levels/' + id + '/items')
    const buy = todayStr()
    const maturity = addMonthsStr(buy, 3)
    levelItems.value = items.map((i) => ({
      ...i,
      checked: true,
      nurseNumber: 1,
      buyTime: buy,
      maturityTime: maturity
    }))
  } catch (e) {
    levelItems.value = []
  } finally {
    itemLoading.value = false
  }
}

const submitSet = async () => {
  if (!levelId.value) {
    ElMessage.warning('请选择护理级别')
    return
  }
  const selected = levelItems.value.filter((i) => i.checked)
  for (const item of selected) {
    if (!item.nurseNumber || item.nurseNumber < 1) {
      ElMessage.warning(`护理项目【${item.nursingName}】的购买数量必须大于 0`)
      return
    }
    if (!item.maturityTime) {
      ElMessage.warning(`请选择护理项目【${item.nursingName}】的服务到期日期`)
      return
    }
    if (item.maturityTime < item.buyTime) {
      ElMessage.warning(`护理项目【${item.nursingName}】的服务到期日期不能早于购买日期`)
      return
    }
  }
  saving.value = true
  let levelSaved = false
  try {
    await put('/admin/customers/' + current.value.id + '/nurse-level', { levelId: levelId.value })
    levelSaved = true
    if (selected.length > 0) {
      await post('/admin/customers/' + current.value.id + '/nurse-items', {
        items: selected.map((i) => ({
          itemId: i.id,
          nurseNumber: i.nurseNumber,
          buyTime: i.buyTime,
          maturityTime: i.maturityTime
        }))
      })
    }
    ElMessage.success('护理级别及护理项目设置成功')
    setVisible.value = false
    load()
  } catch (e) {
    if (levelSaved) {
      // 级别已设置成功但项目添加失败时，刷新客户列表以反映最新状态
      load()
    }
  } finally {
    saving.value = false
  }
}

const removeLevel = (row) => {
  ElMessageBox.confirm(
    `确定移除客户【${row.customerName}】的护理级别【${row.levelName}】吗？移除后客户护理级别将置空，并级联移除该客户在当前级别下的所有护理项目详情，请谨慎操作！`,
    '移除护理级别',
    { confirmButtonText: '确定移除', cancelButtonText: '取消', type: 'warning', confirmButtonClass: 'el-button--danger' }
  ).then(async () => {
    try {
      await del('/admin/customers/' + row.id + '/nurse-level')
      ElMessage.success('护理级别移除成功')
      load()
    } catch (e) {
      // ignore
    }
  }).catch(() => {})
}

onMounted(load)
</script>

<style scoped>
.section-title {
  font-weight: 600;
  color: #1d2b3a;
  margin-bottom: 8px;
  padding-left: 8px;
  border-left: 3px solid #409eff;
}
</style>
