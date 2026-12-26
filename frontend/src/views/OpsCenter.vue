<template>
  <div>
    <el-card shadow="never" class="page-card">
      <div class="ops-header">
        <div>
          <div class="ops-title">运营中心 · 四阶段优化工作台</div>
          <div class="ops-sub">床位全生命周期、故障维修与消毒、隔离感控、居住流动、照护闭环、合同收费、家属授权、物资应急与预警分析一体化管理</div>
        </div>
        <el-tag type="success" effect="plain" round>{{ roleText }}</el-tag>
      </div>
    </el-card>

    <el-card shadow="never">
      <el-tabs v-model="active">
        <el-tab-pane v-if="showAll" label="预警分析（P3）" name="alerts" />
        <el-tab-pane label="床位运维（P0/P1）" name="bed" />
        <el-tab-pane v-if="showAll" label="照护闭环（P1）" name="care" />
        <el-tab-pane v-if="showAll" label="居住/合同/家属（P0/P1）" name="resident" />
        <el-tab-pane label="设备/物资/应急（P2）" name="support" />
      </el-tabs>
      <OpsAlerts v-if="active === 'alerts' && showAll" />
      <OpsBed v-else-if="active === 'bed'" />
      <OpsCare v-else-if="active === 'care' && showAll" />
      <OpsResident v-else-if="active === 'resident' && showAll" />
      <OpsSupport v-else-if="active === 'support'" />
    </el-card>
  </div>
</template>

<script setup>
import { computed, ref } from 'vue'
import { useStore } from 'vuex'
import OpsAlerts from './ops/OpsAlerts.vue'
import OpsBed from './ops/OpsBed.vue'
import OpsCare from './ops/OpsCare.vue'
import OpsResident from './ops/OpsResident.vue'
import OpsSupport from './ops/OpsSupport.vue'

const store = useStore()
const roleId = computed(() => store.getters.roleId)
const showAll = computed(() => roleId.value !== 14)
const active = ref(roleId.value === 14 ? 'bed' : 'alerts')
const roleText = computed(() => (roleId.value === 14 ? '后勤/维修员视图' : store.state.roleName || '运营角色'))
</script>

<style scoped>
.ops-header { display: flex; justify-content: space-between; align-items: center; gap: 12px; flex-wrap: wrap; }
.ops-title { font-size: 18px; font-weight: 700; color: #1d2b3a; }
.ops-sub { margin-top: 5px; color: #909399; font-size: 13px; }
</style>
