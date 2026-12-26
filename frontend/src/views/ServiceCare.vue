<template>
  <div>
    <el-card shadow="never" class="page-card">
      <div class="search-bar">
        <el-input v-model.trim="query.name" placeholder="客户姓名（模糊查询）" clearable @keyup.enter="load" />
        <el-button type="primary" :icon="Search" @click="load">查询</el-button>
        <el-button :icon="RefreshLeft" @click="reset">重置</el-button>
        <div style="flex: 1"></div>
        <span class="muted">服务关注用于监控客户护理项目的剩余数量和服务到期时间</span>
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
        <el-table-column label="护理级别" width="100" align="center">
          <template #default="{ row }">{{ row.levelName || '未设置' }}</template>
        </el-table-column>
        <el-table-column label="老人类型" width="110" align="center">
          <template #default="{ row }">
            <el-tag :type="row.nursing ? 'primary' : 'info'" effect="plain">{{ row.nursing ? '护理老人' : '自理老人' }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="140" align="center" fixed="right">
          <template #default="{ row }">
            <el-button type="primary" size="small" :icon="View" @click="openCare(row)">服务关注</el-button>
          </template>
        </el-table-column>
        <template #empty><el-empty description="暂无客户信息" /></template>
      </el-table>
    </el-card>

    <!-- 客户护理服务列表 -->
    <el-dialog v-model="careVisible" :title="'服务关注 - ' + current.customerName" width="1020px" destroy-on-close top="6vh">
      <div class="toolbar">
        <span class="muted">状态说明：到期/未到期根据服务到期日期判断；欠费/数量正常根据剩余数量判断。</span>
        <el-button type="primary" :icon="ShoppingCart" @click="openPurchase">购买护理项目</el-button>
      </div>
      <el-table v-loading="itemLoading" :data="items" stripe border>
        <el-table-column prop="itemName" label="护理项目" width="110" />
        <el-table-column prop="serialNumber" label="项目编号" width="105" />
        <el-table-column prop="servicePrice" label="价格" width="95" align="center" />
        <el-table-column prop="buyTime" label="购买日期" width="110" align="center" />
        <el-table-column prop="maturityTime" label="服务到期时间" width="120" align="center" />
        <el-table-column label="剩余数量" width="90" align="center">
          <template #default="{ row }">
            <span :class="row.nurseNumber <= 0 ? 'num-danger' : 'num-normal'">{{ row.nurseNumber }}</span>
          </template>
        </el-table-column>
        <el-table-column label="服务状态" min-width="150">
          <template #default="{ row }">
            <div class="status-tags">
              <el-tag v-for="tag in row.statusList" :key="tag" :type="tag === '到期' || tag === '欠费' ? 'danger' : 'success'" size="small">
                {{ tag }}
              </el-tag>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="140" align="center" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click="openRenew(row)">续费</el-button>
            <el-button link type="danger" @click="removeItem(row)">移除</el-button>
          </template>
        </el-table-column>
        <template #empty><el-empty description="该客户暂无护理服务项目，可点击右上方“购买护理项目”进行配置" /></template>
      </el-table>
      <template #footer>
        <div class="dialog-footer">
          <el-button type="primary" @click="careVisible = false">关闭</el-button>
        </div>
      </template>
    </el-dialog>

    <!-- 续费 -->
    <el-dialog v-model="renewVisible" title="护理项目续费" width="470px" append-to-body destroy-on-close>
      <el-form label-width="110px">
        <el-form-item label="护理项目"><span>{{ renewRow.itemName }}</span></el-form-item>
        <el-form-item label="原有数量"><span>{{ renewRow.nurseNumber }}</span></el-form-item>
        <el-form-item label="新增数量" required>
          <el-input-number v-model="renewForm.addNumber" :min="1" :max="9999" />
        </el-form-item>
        <el-form-item label="续费后总数量">
          <span class="total-number">{{ (renewRow.nurseNumber || 0) + (renewForm.addNumber || 0) }}</span>
          <span class="muted" style="margin-left: 8px">原有数量 + 新增数量</span>
        </el-form-item>
        <el-form-item label="服务到期时间" required>
          <el-date-picker
            v-model="renewForm.maturityTime"
            type="date"
            value-format="YYYY-MM-DD"
            placeholder="请选择服务到期时间"
            style="width: 100%"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <div class="dialog-footer">
          <el-button @click="renewVisible = false">取消</el-button>
          <el-button type="primary" :loading="saving" @click="submitRenew">确认续费</el-button>
        </div>
      </template>
    </el-dialog>

    <!-- 购买护理项目 -->
    <el-dialog v-model="purchaseVisible" :title="'购买护理项目 - ' + current.customerName" width="920px" append-to-body destroy-on-close top="6vh">
      <div class="section-title">可选择护理项目（仅展示当前客户未拥有的启用项目）</div>
      <div class="search-bar" style="margin-bottom: 10px">
        <el-input v-model.trim="purchaseQuery.name" placeholder="护理项目名称（模糊查询）" clearable style="width: 220px" @keyup.enter="loadAvailable" />
        <el-button :icon="Search" @click="loadAvailable">查询</el-button>
      </div>
      <el-table v-loading="availLoading" :data="available" stripe border size="small" max-height="230">
        <el-table-column prop="serialNumber" label="项目编号" width="110" />
        <el-table-column prop="nursingName" label="项目名称" min-width="120" />
        <el-table-column prop="servicePrice" label="价格" width="100" align="center" />
        <el-table-column label="执行周期/次数" width="120" align="center">
          <template #default="{ row }">{{ row.executionCycle || '-' }} / {{ row.executionTimes || '-' }}次</template>
        </el-table-column>
        <el-table-column label="操作" width="90" align="center">
          <template #default="{ row }">
            <el-button link type="primary" :disabled="isSelected(row.id)" @click="addSelected(row)">
              {{ isSelected(row.id) ? '已选' : '选择' }}
            </el-button>
          </template>
        </el-table-column>
        <template #empty><el-empty description="没有可购买的启用护理项目" :image-size="60" /></template>
      </el-table>

      <div class="section-title" style="margin-top: 16px">已选护理项目（{{ selectedItems.length }}）</div>
      <el-table :data="selectedItems" stripe border size="small" max-height="230">
        <el-table-column prop="nursingName" label="项目名称" min-width="130" />
        <el-table-column prop="servicePrice" label="价格" width="100" align="center" />
        <el-table-column label="购买数量" width="130" align="center">
          <template #default="{ row }">
            <el-input-number v-model="row.nurseNumber" :min="1" :max="9999" size="small" controls-position="right" style="width: 100px" />
          </template>
        </el-table-column>
        <el-table-column label="服务到期时间" width="170" align="center">
          <template #default="{ row }">
            <el-date-picker
              v-model="row.maturityTime"
              type="date"
              value-format="YYYY-MM-DD"
              size="small"
              :disabled-date="(d) => dateToStr(d) < todayStr()"
              style="width: 145px"
            />
          </template>
        </el-table-column>
        <el-table-column label="操作" width="80" align="center">
          <template #default="{ $index }">
            <el-button link type="danger" @click="selectedItems.splice($index, 1)">移除</el-button>
          </template>
        </el-table-column>
        <template #empty><el-empty description="请从上方列表选择需要购买的护理项目" :image-size="60" /></template>
      </el-table>
      <div class="form-tip" style="margin-top: 8px">购买数量默认为 1，服务到期时间默认为当前日期；保存后立即生效。</div>
      <template #footer>
        <div class="dialog-footer">
          <el-button @click="purchaseVisible = false">取消</el-button>
          <el-button type="primary" :loading="saving" :disabled="selectedItems.length === 0" @click="submitPurchase">保存购买</el-button>
        </div>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Search, RefreshLeft, View, ShoppingCart } from '@element-plus/icons-vue'
import { get, post, put, del } from '../api/request'
import { cleanParams, dateToStr, genderText, todayStr } from '../utils/format'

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

const careVisible = ref(false)
const itemLoading = ref(false)
const current = ref({})
const items = ref([])
const saving = ref(false)

const loadItems = async () => {
  itemLoading.value = true
  try {
    items.value = await get('/admin/customers/' + current.value.id + '/nurse-items')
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

// 续费
const renewVisible = ref(false)
const renewRow = ref({})
const renewForm = reactive({ addNumber: 1, maturityTime: '' })
const openRenew = (row) => {
  renewRow.value = row
  renewForm.addNumber = 1
  renewForm.maturityTime = row.maturityTime
  renewVisible.value = true
}
const submitRenew = async () => {
  if (!renewForm.maturityTime) {
    ElMessage.warning('请选择服务到期时间')
    return
  }
  if (!renewForm.addNumber || renewForm.addNumber < 1) {
    ElMessage.warning('新增数量必须大于 0')
    return
  }
  saving.value = true
  try {
    await put('/admin/customer-nurse-items/' + renewRow.value.id + '/renew', {
      addNumber: renewForm.addNumber,
      maturityTime: renewForm.maturityTime
    })
    ElMessage.success('续费成功')
    renewVisible.value = false
    await loadItems()
  } catch (e) {
    // ignore
  } finally {
    saving.value = false
  }
}

// 移除
const removeItem = (row) => {
  ElMessageBox.confirm(`确定移除客户【${current.value.customerName}】的护理项目【${row.itemName}】吗？移除后客户将不再享有对应的服务，请谨慎操作！`, '移除确认', {
    confirmButtonText: '确定移除',
    cancelButtonText: '取消',
    type: 'warning'
  }).then(async () => {
    try {
      await del('/admin/customer-nurse-items/' + row.id)
      ElMessage.success('护理项目已移除')
      await loadItems()
      load()
    } catch (e) {
      // ignore
    }
  }).catch(() => {})
}

// 购买
const purchaseVisible = ref(false)
const availLoading = ref(false)
const available = ref([])
const selectedItems = ref([])
const purchaseQuery = reactive({ name: '' })
const isSelected = (itemId) => selectedItems.value.some((i) => i.id === itemId)

const loadAvailable = async () => {
  availLoading.value = true
  try {
    available.value = await get('/admin/customers/' + current.value.id + '/available-nurse-items', cleanParams(purchaseQuery))
  } catch (e) {
    available.value = []
  } finally {
    availLoading.value = false
  }
}
const openPurchase = () => {
  purchaseQuery.name = ''
  selectedItems.value = []
  available.value = []
  purchaseVisible.value = true
  loadAvailable()
}
const addSelected = (row) => {
  if (isSelected(row.id)) return
  selectedItems.value.push({
    id: row.id,
    nursingName: row.nursingName,
    servicePrice: row.servicePrice,
    nurseNumber: 1,
    maturityTime: todayStr()
  })
}
const submitPurchase = async () => {
  for (const item of selectedItems.value) {
    if (!item.nurseNumber || item.nurseNumber < 1) {
      ElMessage.warning(`护理项目【${item.nursingName}】的购买数量必须大于 0`)
      return
    }
    if (!item.maturityTime) {
      ElMessage.warning(`请选择护理项目【${item.nursingName}】的服务到期时间`)
      return
    }
    if (item.maturityTime < todayStr()) {
      ElMessage.warning(`护理项目【${item.nursingName}】的服务到期时间不能早于当前日期`)
      return
    }
  }
  saving.value = true
  try {
    await post('/admin/customers/' + current.value.id + '/purchase-items', {
      items: selectedItems.value.map((i) => ({
        itemId: i.id,
        nurseNumber: i.nurseNumber,
        maturityTime: i.maturityTime
      }))
    })
    ElMessage.success('护理项目购买成功')
    purchaseVisible.value = false
    await loadItems()
    load()
  } catch (e) {
    await loadAvailable()
  } finally {
    saving.value = false
  }
}

onMounted(load)
</script>

<style scoped>
.toolbar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 12px;
  gap: 12px;
}
.section-title {
  font-weight: 600;
  color: #1d2b3a;
  margin-bottom: 8px;
  padding-left: 8px;
  border-left: 3px solid #409eff;
}
.num-danger {
  color: #f56c6c;
  font-weight: 700;
}
.num-normal {
  color: #67c23a;
  font-weight: 700;
}
.total-number {
  font-size: 18px;
  font-weight: 700;
  color: #409eff;
}
</style>
