<template>
  <div>
    <div class="summary-grid">
      <el-card shadow="hover" class="summary-card total">
        <div class="summary-icon"><el-icon :size="28"><OfficeBuilding /></el-icon></div>
        <div>
          <div class="summary-label">总床位数</div>
          <div class="summary-value">{{ data.total }}</div>
        </div>
      </el-card>
      <el-card shadow="hover" class="summary-card free">
        <div class="summary-icon"><el-icon :size="28"><CircleCheck /></el-icon></div>
        <div>
          <div class="summary-label">空闲床位</div>
          <div class="summary-value">{{ data.free }}</div>
        </div>
      </el-card>
      <el-card shadow="hover" class="summary-card occupied">
        <div class="summary-icon"><el-icon :size="28"><UserFilled /></el-icon></div>
        <div>
          <div class="summary-label">有人床位</div>
          <div class="summary-value">{{ data.occupied }}</div>
        </div>
      </el-card>
      <el-card shadow="hover" class="summary-card out">
        <div class="summary-icon"><el-icon :size="28"><Location /></el-icon></div>
        <div>
          <div class="summary-label">外出床位</div>
          <div class="summary-value">{{ data.out }}</div>
        </div>
      </el-card>
      <el-card shadow="hover" class="summary-card cleaning">
        <div class="summary-icon"><el-icon :size="28"><Refresh /></el-icon></div>
        <div>
          <div class="summary-label">待清洁/消毒</div>
          <div class="summary-value">{{ data.cleaning || 0 }}</div>
        </div>
      </el-card>
      <el-card shadow="hover" class="summary-card maintenance">
        <div class="summary-icon"><el-icon :size="28"><Tools /></el-icon></div>
        <div>
          <div class="summary-label">维修/停用</div>
          <div class="summary-value">{{ (data.maintenance || 0) + (data.disabled || 0) }}</div>
        </div>
      </el-card>
    </div>

    <el-card shadow="never" class="page-card">
      <div class="toolbar">
        <div class="floor-switch">
          <span class="label">楼层：</span>
          <el-radio-group v-model="floor" @change="load">
            <el-radio-button v-for="f in data.floors" :key="f" :value="f">{{ f }}</el-radio-button>
          </el-radio-group>
        </div>
        <div class="legend">
          <span class="legend-item"><i class="dot free"></i>空闲可用</span>
          <span class="legend-item"><i class="dot occupied"></i>有人</span>
          <span class="legend-item"><i class="dot out"></i>外出</span>
          <span class="legend-item"><i class="dot cleaning"></i>待消毒</span>
          <span class="legend-item"><i class="dot maintenance"></i>维修/停用</span>
          <el-button :icon="Refresh" circle plain @click="load" />
        </div>
      </div>
    </el-card>

    <div v-loading="loading">
      <el-empty v-if="!loading && data.rooms.length === 0" description="该楼层暂无房间信息" />
      <el-row v-else :gutter="14">
        <el-col v-for="room in data.rooms" :key="room.roomNo" :xs="24" :sm="12" :md="8" :lg="6" :xl="4">
          <el-card shadow="hover" class="room-card" :class="'room-' + room.roomNo">
            <div class="room-header">
              <span class="room-no">{{ room.roomNo }}</span>
              <span class="room-floor">{{ room.roomFloor }}<template v-if="room.roomType"> · {{ room.roomType }}</template></span>
            </div>
            <div class="bed-list">
              <div
                v-for="bed in room.beds"
                :key="bed.id"
                class="bed-item"
                :class="'bed-' + displayCode(bed)"
              >
                <div class="bed-top">
                  <span class="bed-no">{{ bed.bedNo }}</span>
                  <el-tag :type="displayTag(bed)" size="small" effect="dark">
                    {{ displayText(bed) }}
                  </el-tag>
                </div>
                <div class="bed-occupant">
                  <template v-if="bed.customerName">
                    <el-icon><User /></el-icon>
                    <span>{{ bed.customerName }}</span>
                    <span v-if="bed.bedTypeName" class="bed-type">{{ bed.bedTypeName }}</span>
                  </template>
                  <span v-else class="muted">{{ bed.bedTypeName || '暂无住客' }}</span>
                </div>
              </div>
              <div v-if="!room.beds || room.beds.length === 0" class="muted">暂无床位</div>
            </div>
          </el-card>
        </el-col>
      </el-row>
    </div>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { Refresh, Tools, OfficeBuilding, CircleCheck, UserFilled, Location, User } from '@element-plus/icons-vue'
import { get } from '../api/request'
import { bedStatusTag, bedStatusText } from '../utils/format'

const displayText = (bed) => {
  const s = bed.serviceStatus
  if (s === 'SCRAPPED' || bed.isActive === 0 || s === 'DISABLED') return '停用'
  if (s === 'FAULT_PENDING' || s === 'MAINTENANCE') return '维修'
  if (s === 'CLEANING' || s === 'DISINFECTING') return '待消毒'
  return bedStatusText(bed.bedStatus)
}
const displayTag = (bed) => {
  const t = displayText(bed)
  if (t === '空闲') return 'success'
  if (t === '有人') return 'danger'
  if (t === '外出') return 'warning'
  if (t === '维修') return 'danger'
  if (t === '待消毒') return 'warning'
  return 'info'
}
const displayCode = (bed) => {
  const t = displayText(bed)
  return t === '空闲' ? 1 : t === '有人' ? 2 : t === '外出' ? 3 : t === '待消毒' ? 4 : t === '维修' ? 5 : 6
}

const loading = ref(false)
const floor = ref('')
const data = reactive({
  total: 0,
  free: 0,
  occupied: 0,
  out: 0,
  floors: [],
  currentFloor: '',
  rooms: []
})

const load = async () => {
  loading.value = true
  try {
    const res = await get('/admin/beds/map', floor.value ? { floor: floor.value } : {})
    Object.assign(data, res)
    floor.value = res.currentFloor
  } catch (e) {
    // 错误已统一提示
  } finally {
    loading.value = false
  }
}

onMounted(load)
</script>

<style scoped>
.summary-grid {
  display: grid;
  grid-template-columns: repeat(6, 1fr);
  gap: 14px;
  margin-bottom: 14px;
}
.summary-card :deep(.el-card__body) {
  display: flex;
  align-items: center;
  gap: 16px;
  padding: 18px 20px;
}
.summary-icon {
  width: 54px;
  height: 54px;
  border-radius: 14px;
  display: flex;
  align-items: center;
  justify-content: center;
  color: #fff;
}
.summary-card.total .summary-icon { background: linear-gradient(135deg, #3b82f6, #60a5fa); }
.summary-card.free .summary-icon { background: linear-gradient(135deg, #10b981, #34d399); }
.summary-card.occupied .summary-icon { background: linear-gradient(135deg, #ef4444, #f87171); }
.summary-card.out .summary-icon { background: linear-gradient(135deg, #f59e0b, #fbbf24); }
.summary-card.cleaning .summary-icon { background: linear-gradient(135deg, #8b5cf6, #a78bfa); }
.summary-card.maintenance .summary-icon { background: linear-gradient(135deg, #64748b, #94a3b8); }
.summary-card :deep(.el-card__body) { padding: 16px 14px; }
.summary-label {
  color: #909399;
  font-size: 13px;
  margin-bottom: 5px;
}
.summary-value {
  font-size: 26px;
  font-weight: 700;
  color: #1d2b3a;
  line-height: 1;
}
.toolbar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 12px;
}
.floor-switch {
  display: flex;
  align-items: center;
}
.floor-switch .label {
  color: #606266;
  margin-right: 4px;
}
.legend {
  display: flex;
  align-items: center;
  gap: 16px;
  color: #606266;
  font-size: 13px;
}
.legend-item {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}
.dot {
  width: 10px;
  height: 10px;
  border-radius: 50%;
  display: inline-block;
}
.dot.free { background: #10b981; }
.dot.occupied { background: #ef4444; }
.dot.out { background: #f59e0b; }
.dot.cleaning { background: #8b5cf6; }
.dot.maintenance { background: #64748b; }
.room-card {
  margin-bottom: 14px;
  border-top: 3px solid #3b82f6;
}
.room-header {
  display: flex;
  justify-content: space-between;
  align-items: baseline;
  padding-bottom: 10px;
  margin-bottom: 10px;
  border-bottom: 1px dashed #e4e7ed;
}
.room-no {
  font-size: 18px;
  font-weight: 700;
  color: #1d2b3a;
}
.room-floor {
  color: #909399;
  font-size: 12px;
}
.bed-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.bed-item {
  border-radius: 8px;
  padding: 9px 10px;
  border: 1px solid #e4e7ed;
  background: #fafafa;
}
.bed-item.bed-1 {
  border-color: #b3e9d2;
  background: #f0fbf6;
}
.bed-item.bed-2 {
  border-color: #fbc4c4;
  background: #fef2f2;
}
.bed-item.bed-3 {
  border-color: #fcd9a0;
  background: #fffbeb;
}
.bed-item.bed-4 {
  border-color: #d8c6fb;
  background: #f7f4ff;
}
.bed-item.bed-5 {
  border-color: #f5b5b5;
  background: #fff1f1;
}
.bed-item.bed-6 {
  border-color: #d5dbe3;
  background: #f4f6f8;
}
.bed-type {
  margin-left: auto;
  font-size: 11px;
  color: #909399;
}
.bed-top {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.bed-no {
  font-weight: 600;
  color: #303133;
}
.bed-occupant {
  margin-top: 7px;
  display: flex;
  align-items: center;
  gap: 4px;
  font-size: 13px;
  color: #606266;
  min-height: 18px;
}
@media (max-width: 1300px) {
  .summary-grid {
    grid-template-columns: repeat(3, 1fr);
  }
}
@media (max-width: 720px) {
  .summary-grid {
    grid-template-columns: repeat(2, 1fr);
  }
}
</style>
