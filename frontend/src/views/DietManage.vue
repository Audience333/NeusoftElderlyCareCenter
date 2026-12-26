<template>
  <div>
    <el-card shadow="never" class="page-card">
      <div class="page-banner">
        <div>
          <div class="banner-title">膳食管理</div>
          <div class="banner-sub">查看老人饮食偏好与禁忌，维护菜品库，编排每周膳食日历</div>
        </div>
      </div>
    </el-card>

    <el-card shadow="never">
      <el-tabs v-model="activeTab" @tab-change="onTabChange">
        <!-- 饮食偏好 -->
        <el-tab-pane label="饮食偏好" name="preferences">
          <div class="search-bar">
            <el-input v-model.trim="prefQuery.customerName" placeholder="客户姓名（模糊查询）" clearable @keyup.enter="loadPreferences" />
            <el-button type="primary" :icon="Search" @click="loadPreferences">查询</el-button>
            <el-button :icon="RefreshLeft" @click="() => { prefQuery.customerName = ''; loadPreferences() }">重置</el-button>
            <div style="flex: 1"></div>
            <el-button type="primary" :icon="Plus" @click="openPrefAdd">新增饮食偏好</el-button>
          </div>
          <el-table v-loading="prefLoading" :data="preferences" stripe border>
            <el-table-column prop="customerName" label="客户姓名" width="110" />
            <el-table-column prop="roomNo" label="房间号" width="90" align="center" />
            <el-table-column prop="bedNo" label="床位号" width="100" align="center" />
            <el-table-column prop="preferences" label="饮食喜好 / 忌口" min-width="200" />
            <el-table-column prop="attention" label="疾病 / 健康注意" min-width="160" show-overflow-tooltip />
            <el-table-column prop="remark" label="配餐备注" min-width="140" show-overflow-tooltip />
            <el-table-column label="操作" width="90" align="center" fixed="right">
              <template #default="{ row }"><el-button link type="primary" @click="openPrefEdit(row)">编辑</el-button></template>
            </el-table-column>
            <template #empty><el-empty description="暂无饮食偏好记录" /></template>
          </el-table>
        </el-tab-pane>

        <!-- 菜品库 -->
        <el-tab-pane label="菜品库" name="foods">
          <div class="search-bar">
            <el-input v-model.trim="foodQuery.name" placeholder="食品名称（模糊查询）" clearable @keyup.enter="loadFoods" />
            <el-select v-model="foodQuery.type" placeholder="全部类型" clearable style="width: 130px" @change="loadFoods">
              <el-option v-for="t in foodTypes" :key="t" :label="t" :value="t" />
            </el-select>
            <el-button type="primary" :icon="Search" @click="loadFoods">查询</el-button>
            <div style="flex: 1"></div>
            <el-button type="primary" :icon="Plus" @click="openFoodAdd">新增食品</el-button>
          </div>
          <el-table v-loading="foodLoading" :data="foods" stripe border>
            <el-table-column prop="id" label="编号" width="70" align="center" />
            <el-table-column prop="foodName" label="食品名称" min-width="140" />
            <el-table-column prop="foodType" label="食品类型" width="100" align="center" />
            <el-table-column label="价格" width="100" align="center"><template #default="{ row }">¥{{ Number(row.price).toFixed(2) }}</template></el-table-column>
            <el-table-column label="清真" width="80" align="center"><template #default="{ row }"><el-tag :type="row.isHalal === 1 ? 'success' : 'info'" effect="plain" size="small">{{ row.isHalal === 1 ? '是' : '否' }}</el-tag></template></el-table-column>
            <el-table-column prop="foodImg" label="图片" width="120"><template #default="{ row }">{{ row.foodImg || '-' }}</template></el-table-column>
            <el-table-column label="操作" width="140" align="center" fixed="right">
              <template #default="{ row }">
                <el-button link type="primary" @click="openFoodEdit(row)">编辑</el-button>
                <el-button link type="danger" @click="removeFood(row)">删除</el-button>
              </template>
            </el-table-column>
            <template #empty><el-empty description="暂无食品" /></template>
          </el-table>
        </el-tab-pane>

        <!-- 膳食日历 -->
        <el-tab-pane label="膳食日历" name="meals">
          <div class="search-bar">
            <el-select v-model="mealQuery.weekDay" placeholder="全部星期" clearable style="width: 120px" @change="loadMeals">
              <el-option v-for="w in weekDays" :key="w" :label="w" :value="w" />
            </el-select>
            <el-select v-model="mealQuery.mealType" placeholder="全部餐次" clearable style="width: 130px" @change="loadMeals">
              <el-option label="早餐" :value="1" /><el-option label="午餐" :value="2" /><el-option label="晚餐" :value="3" />
            </el-select>
            <el-button type="primary" :icon="Search" @click="loadMeals">查询</el-button>
            <el-button :icon="RefreshLeft" @click="() => { mealQuery.weekDay = ''; mealQuery.mealType = ''; loadMeals() }">重置</el-button>
            <div style="flex: 1"></div>
            <el-button type="primary" :icon="Plus" @click="openMealAdd">添加膳食</el-button>
          </div>
          <el-table v-loading="mealLoading" :data="meals" stripe border>
            <el-table-column prop="weekDay" label="星期" width="85" align="center" />
            <el-table-column label="餐次" width="85" align="center"><template #default="{ row }">{{ mealTypeText(row.mealType) }}</template></el-table-column>
            <el-table-column prop="foodName" label="食品名称" min-width="140" />
            <el-table-column prop="foodType" label="类型" width="90" align="center" />
            <el-table-column label="价格" width="90" align="center"><template #default="{ row }">¥{{ Number(row.price).toFixed(2) }}</template></el-table-column>
            <el-table-column label="清真" width="75" align="center"><template #default="{ row }">{{ row.isHalal === 1 ? '是' : '否' }}</template></el-table-column>
            <el-table-column prop="taste" label="口味" width="90" align="center" />
            <el-table-column label="操作" width="140" align="center" fixed="right">
              <template #default="{ row }">
                <el-button link type="primary" @click="openMealEdit(row)">编辑</el-button>
                <el-button link type="danger" @click="removeMeal(row)">移除</el-button>
              </template>
            </el-table-column>
            <template #empty><el-empty description="暂无膳食安排" /></template>
          </el-table>
        </el-tab-pane>
      </el-tabs>
    </el-card>

    <!-- 偏好 -->
    <el-dialog v-model="prefVisible" :title="prefForm.id ? '编辑饮食偏好' : '新增饮食偏好'" width="520px" destroy-on-close>
      <el-form label-width="110px">
        <el-form-item label="客户" required>
          <el-select v-model="prefForm.customerId" placeholder="请选择客户" filterable :disabled="!!prefForm.id" style="width: 100%">
            <el-option v-for="c in customers" :key="c.id" :label="c.customerName + '（' + c.roomNo + '）'" :value="c.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="饮食喜好/忌口"><el-input v-model.trim="prefForm.preferences" type="textarea" :rows="2" maxlength="30" show-word-limit placeholder="如：不吃辣，爱吃青菜" /></el-form-item>
        <el-form-item label="疾病/健康注意"><el-input v-model.trim="prefForm.attention" maxlength="30" placeholder="如：糖尿病、高血压" /></el-form-item>
        <el-form-item label="配餐备注"><el-input v-model.trim="prefForm.remark" maxlength="30" placeholder="如：少糖、多青菜" /></el-form-item>
      </el-form>
      <template #footer><div class="dialog-footer"><el-button @click="prefVisible = false">取消</el-button><el-button type="primary" :loading="saving" @click="submitPref">保存</el-button></div></template>
    </el-dialog>

    <!-- 食品 -->
    <el-dialog v-model="foodVisible" :title="foodForm.id ? '编辑食品' : '新增食品'" width="500px" destroy-on-close>
      <el-form label-width="90px">
        <el-form-item label="食品名称" required><el-input v-model.trim="foodForm.foodName" maxlength="30" /></el-form-item>
        <el-form-item label="食品类型" required>
          <el-select v-model="foodForm.foodType" filterable allow-create default-first-option style="width: 100%"><el-option v-for="t in foodTypes" :key="t" :label="t" :value="t" /></el-select>
        </el-form-item>
        <el-form-item label="价格" required><el-input-number v-model="foodForm.price" :min="0" :precision="2" :step="1" style="width: 100%" /></el-form-item>
        <el-form-item label="是否清真"><el-radio-group v-model="foodForm.isHalal"><el-radio :value="0">否</el-radio><el-radio :value="1">是</el-radio></el-radio-group></el-form-item>
        <el-form-item label="图片路径"><el-input v-model.trim="foodForm.foodImg" maxlength="100" placeholder="如 bread.jpg" /></el-form-item>
      </el-form>
      <template #footer><div class="dialog-footer"><el-button @click="foodVisible = false">取消</el-button><el-button type="primary" :loading="saving" @click="submitFood">保存</el-button></div></template>
    </el-dialog>

    <!-- 膳食 -->
    <el-dialog v-model="mealVisible" :title="mealForm.id ? '编辑膳食安排' : '添加膳食安排'" width="480px" destroy-on-close>
      <el-form label-width="90px">
        <el-form-item label="星期" required><el-select v-model="mealForm.weekDay" style="width: 100%"><el-option v-for="w in weekDays" :key="w" :label="w" :value="w" /></el-select></el-form-item>
        <el-form-item label="餐次" required><el-radio-group v-model="mealForm.mealType"><el-radio :value="1">早餐</el-radio><el-radio :value="2">午餐</el-radio><el-radio :value="3">晚餐</el-radio></el-radio-group></el-form-item>
        <el-form-item label="食品" required>
          <el-select v-model="mealForm.foodId" filterable placeholder="请选择食品" style="width: 100%"><el-option v-for="f in foodOptions" :key="f.id" :label="f.foodName + '（' + f.foodType + ' ¥' + Number(f.price).toFixed(2) + '）'" :value="f.id" /></el-select>
        </el-form-item>
        <el-form-item label="口味"><el-select v-model="mealForm.taste" clearable style="width: 100%"><el-option v-for="t in ['正常','少糖','多糖','少盐','多盐']" :key="t" :label="t" :value="t" /></el-select></el-form-item>
      </el-form>
      <template #footer><div class="dialog-footer"><el-button @click="mealVisible = false">取消</el-button><el-button type="primary" :loading="saving" @click="submitMeal">保存</el-button></div></template>
    </el-dialog>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Search, RefreshLeft, Plus } from '@element-plus/icons-vue'
import { get, post, del } from '../api/request'
import { cleanParams } from '../utils/format'

const activeTab = ref('preferences')
const saving = ref(false)
const weekDays = ['周一', '周二', '周三', '周四', '周五', '周六', '周日']
const foodTypes = ['主食', '大荤', '小荤', '素材', '汤', '其他']
const mealTypeText = (t) => ({ 1: '早餐', 2: '午餐', 3: '晚餐' }[t] || '-')

const customers = ref([])
const loadCustomers = async () => { try { customers.value = await get('/diet/customers') } catch (e) { /* ignore */ } }

// 偏好
const prefLoading = ref(false)
const preferences = ref([])
const prefQuery = reactive({ customerName: '' })
const loadPreferences = async () => {
  prefLoading.value = true
  try { preferences.value = await get('/diet/preferences', cleanParams(prefQuery)) } catch (e) { /* ignore */ } finally { prefLoading.value = false }
}
const prefVisible = ref(false)
const prefForm = reactive({ id: null, customerId: null, preferences: '', attention: '', remark: '' })
const openPrefAdd = async () => {
  if (customers.value.length === 0) await loadCustomers()
  Object.assign(prefForm, { id: null, customerId: null, preferences: '', attention: '', remark: '' })
  prefVisible.value = true
}
const openPrefEdit = async (row) => {
  if (customers.value.length === 0) await loadCustomers()
  Object.assign(prefForm, { id: row.id, customerId: row.customerId, preferences: row.preferences, attention: row.attention, remark: row.remark })
  prefVisible.value = true
}
const submitPref = async () => {
  if (!prefForm.customerId) { ElMessage.warning('请选择客户'); return }
  saving.value = true
  try {
    await post('/diet/preferences', { ...prefForm })
    ElMessage.success('饮食偏好保存成功')
    prefVisible.value = false
    loadPreferences()
  } catch (e) { /* ignore */ } finally { saving.value = false }
}

// 食品
const foodLoading = ref(false)
const foods = ref([])
const foodQuery = reactive({ name: '', type: '' })
const loadFoods = async () => {
  foodLoading.value = true
  try { foods.value = await get('/diet/foods', cleanParams(foodQuery)) } catch (e) { /* ignore */ } finally { foodLoading.value = false }
}
const foodVisible = ref(false)
const foodForm = reactive({ id: null, foodName: '', foodType: '主食', price: 0, isHalal: 0, foodImg: '' })
const openFoodAdd = () => { Object.assign(foodForm, { id: null, foodName: '', foodType: '主食', price: 0, isHalal: 0, foodImg: '' }); foodVisible.value = true }
const openFoodEdit = (row) => { Object.assign(foodForm, { id: row.id, foodName: row.foodName, foodType: row.foodType, price: Number(row.price), isHalal: row.isHalal, foodImg: row.foodImg || '' }); foodVisible.value = true }
const submitFood = async () => {
  if (!foodForm.foodName || !foodForm.foodType) { ElMessage.warning('请填写食品名称和类型'); return }
  saving.value = true
  try {
    await post('/diet/foods', { ...foodForm })
    ElMessage.success('食品保存成功')
    foodVisible.value = false
    loadFoods()
    loadFoodOptions()
  } catch (e) { /* ignore */ } finally { saving.value = false }
}
const removeFood = (row) => {
  ElMessageBox.confirm(`确定删除食品【${row.foodName}】吗？`, '删除确认', { confirmButtonText: '确定删除', cancelButtonText: '取消', type: 'warning' }).then(async () => {
    try { await del(`/diet/foods/${row.id}`); ElMessage.success('食品已删除'); loadFoods(); loadFoodOptions() } catch (e) { /* ignore */ }
  }).catch(() => {})
}

// 膳食
const mealLoading = ref(false)
const meals = ref([])
const mealQuery = reactive({ weekDay: '', mealType: '' })
const foodOptions = ref([])
const loadFoodOptions = async () => { try { foodOptions.value = await get('/diet/foods') } catch (e) { /* ignore */ } }
const loadMeals = async () => {
  mealLoading.value = true
  try { meals.value = await get('/diet/meals', cleanParams(mealQuery)) } catch (e) { /* ignore */ } finally { mealLoading.value = false }
}
const mealVisible = ref(false)
const mealForm = reactive({ id: null, weekDay: '周一', mealType: 1, foodId: null, taste: '正常' })
const openMealAdd = async () => {
  if (foodOptions.value.length === 0) await loadFoodOptions()
  Object.assign(mealForm, { id: null, weekDay: '周一', mealType: 1, foodId: null, taste: '正常' })
  mealVisible.value = true
}
const openMealEdit = async (row) => {
  if (foodOptions.value.length === 0) await loadFoodOptions()
  Object.assign(mealForm, { id: row.id, weekDay: row.weekDay, mealType: row.mealType, foodId: row.foodId, taste: row.taste || '正常' })
  mealVisible.value = true
}
const submitMeal = async () => {
  if (!mealForm.foodId) { ElMessage.warning('请选择食品'); return }
  saving.value = true
  try {
    await post('/diet/meals', { ...mealForm })
    ElMessage.success('膳食安排保存成功')
    mealVisible.value = false
    loadMeals()
  } catch (e) { /* ignore */ } finally { saving.value = false }
}
const removeMeal = (row) => {
  ElMessageBox.confirm(`确定移除【${row.weekDay}${mealTypeText(row.mealType)}】的【${row.foodName}】吗？`, '移除确认', { confirmButtonText: '确定移除', cancelButtonText: '取消', type: 'warning' }).then(async () => {
    try { await del(`/diet/meals/${row.id}`); ElMessage.success('膳食安排已移除'); loadMeals() } catch (e) { /* ignore */ }
  }).catch(() => {})
}

const onTabChange = (name) => {
  if (name === 'preferences') loadPreferences()
  else if (name === 'foods') loadFoods()
  else if (name === 'meals') { loadMeals(); loadFoodOptions() }
}
onMounted(() => { loadPreferences(); loadCustomers(); loadFoodOptions() })
</script>

<style scoped>
.page-banner { display: flex; justify-content: space-between; align-items: center; }
.banner-title { font-size: 18px; font-weight: 700; color: #1d2b3a; }
.banner-sub { margin-top: 5px; color: #909399; font-size: 13px; }
</style>
