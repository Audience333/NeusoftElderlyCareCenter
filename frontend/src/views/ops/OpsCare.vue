<template>
  <div v-loading="loading">
    <el-tabs v-model="tab" @tab-change="onTab">
      <!-- 评估复评 -->
      <el-tab-pane label="评估与复评" name="assess">
        <div class="search-bar">
          <el-input v-model.trim="assessQuery.customerName" placeholder="客户姓名（模糊查询）" clearable @keyup.enter="loadAssessments" />
          <el-button type="primary" :icon="Search" @click="loadAssessments">查询</el-button>
          <div style="flex: 1"></div>
          <el-button type="primary" :icon="Plus" @click="openAssessAdd">新增评估/复评</el-button>
        </div>
        <el-table :data="assessments" stripe border size="small">
          <el-table-column prop="customerName" label="客户" width="95" />
          <el-table-column prop="assessType" label="类型" width="70" align="center" />
          <el-table-column prop="assessDate" label="评估日期" width="105" align="center" />
          <el-table-column prop="selfcareScore" label="自理" width="60" align="center" />
          <el-table-column prop="cognitionScore" label="认知" width="60" align="center" />
          <el-table-column prop="mobilityScore" label="行动" width="60" align="center" />
          <el-table-column prop="riskScore" label="风险" width="60" align="center" />
          <el-table-column label="风险提示" min-width="150"><template #default="{ row }"><el-tag v-for="t in riskTags(row)" :key="t" type="danger" effect="plain" size="small" style="margin-right:4px">{{ t }}</el-tag><span v-if="!riskTags(row).length" class="muted">-</span></template></el-table-column>
          <el-table-column prop="resultLevelName" label="建议级别" width="90" align="center"><template #default="{ row }">{{ row.resultLevelName || '-' }}</template></el-table-column>
          <el-table-column prop="nextAssessDate" label="下次复评" width="105" align="center"><template #default="{ row }">{{ row.nextAssessDate || '-' }}</template></el-table-column>
          <el-table-column prop="suggestion" label="评估建议" min-width="140" show-overflow-tooltip />
          <el-table-column prop="assessorName" label="评估人" width="85" align="center" />
          <template #empty><el-empty description="暂无评估记录" :image-size="60" /></template>
        </el-table>
      </el-tab-pane>

      <!-- 风险标签 -->
      <el-tab-pane label="风险标签" name="tags">
        <div class="search-bar">
          <el-select v-model="tagQuery.customerId" placeholder="全部客户" clearable filterable style="width: 200px" @change="loadTags">
            <el-option v-for="s in stays" :key="s.customerId" :label="s.customerName + '（' + s.roomNo + ' / ' + (s.bedNo || '-') + '）'" :value="s.customerId" />
          </el-select>
          <el-button type="primary" :icon="Search" @click="loadTags">查询</el-button>
          <div style="flex: 1"></div>
          <el-button type="primary" :icon="Plus" @click="tagVisible = true">添加风险标签</el-button>
        </div>
        <el-table :data="tags" stripe border size="small">
          <el-table-column prop="customerName" label="客户" width="100" />
          <el-table-column label="风险标签" width="140"><template #default="{ row }"><el-tag type="danger" effect="plain">{{ row.tagName }}</el-tag></template></el-table-column>
          <el-table-column prop="tagLevel" label="风险等级" width="90" align="center" />
          <el-table-column prop="remark" label="备注" min-width="200" />
          <el-table-column prop="createTime" label="创建时间" width="155" align="center" />
          <el-table-column label="操作" width="80" align="center"><template #default="{ row }"><el-button link type="danger" @click="removeTag(row)">移除</el-button></template></el-table-column>
          <template #empty><el-empty description="暂无风险标签" :image-size="60" /></template>
        </el-table>
      </el-tab-pane>

      <!-- 护理计划 -->
      <el-tab-pane label="护理计划" name="plans">
        <div class="search-bar">
          <el-select v-model="planCustomerId" placeholder="全部客户" clearable filterable style="width: 220px" @change="loadPlans">
            <el-option v-for="s in stays" :key="s.customerId" :label="s.customerName + '（' + s.roomNo + '）'" :value="s.customerId" />
          </el-select>
          <el-button type="primary" :icon="Search" @click="loadPlans">查询</el-button>
          <div style="flex: 1"></div>
          <el-button type="primary" :icon="Plus" @click="openPlanAdd">新建护理计划</el-button>
        </div>
        <el-table :data="plans" stripe border size="small">
          <el-table-column prop="customerName" label="客户" width="100" />
          <el-table-column prop="planName" label="计划名称" min-width="150" />
          <el-table-column prop="levelName" label="对应护理级别" width="110" align="center"><template #default="{ row }">{{ row.levelName || '-' }}</template></el-table-column>
          <el-table-column prop="goal" label="护理目标" min-width="180" show-overflow-tooltip />
          <el-table-column label="状态" width="85" align="center"><template #default="{ row }"><el-tag :type="row.status === '生效中' ? 'success' : 'info'" size="small">{{ row.status }}</el-tag></template></el-table-column>
          <el-table-column prop="remark" label="备注" min-width="120" show-overflow-tooltip />
          <el-table-column prop="createTime" label="创建时间" width="155" align="center" />
          <template #empty><el-empty description="暂无护理计划" :image-size="60" /></template>
        </el-table>
      </el-tab-pane>

      <!-- 护理任务 -->
      <el-tab-pane label="护理任务" name="tasks">
        <div class="search-bar">
          <el-input v-model.trim="taskQuery.customerName" placeholder="客户姓名" clearable @keyup.enter="loadTasks" />
          <el-select v-model="taskQuery.status" placeholder="全部状态" clearable style="width: 130px" @change="loadTasks">
            <el-option label="待执行" value="待执行" /><el-option label="已完成" value="已完成" /><el-option label="已取消" value="已取消" />
          </el-select>
          <el-button type="primary" :icon="Search" @click="loadTasks">查询</el-button>
          <div style="flex: 1"></div>
          <el-button type="primary" :icon="Plus" @click="openTaskAdd">新增护理任务</el-button>
        </div>
        <el-table :data="tasks" stripe border size="small">
          <el-table-column prop="customerName" label="客户" width="90" />
          <el-table-column prop="roomNo" label="房间号" width="75" align="center" />
          <el-table-column prop="bedNo" label="床位号" width="85" align="center" />
          <el-table-column prop="taskType" label="任务类型" width="90" align="center" />
          <el-table-column prop="title" label="任务内容" min-width="150" show-overflow-tooltip />
          <el-table-column prop="dueTime" label="截止时间" width="155" align="center" />
          <el-table-column prop="assignedName" label="负责人" width="85" align="center"><template #default="{ row }">{{ row.assignedName || '未分配' }}</template></el-table-column>
          <el-table-column label="状态" width="125" align="center"><template #default="{ row }"><el-tag :type="row.status === '已完成' ? 'success' : row.status === '已取消' ? 'info' : row.overdue === 1 ? 'danger' : 'warning'" size="small">{{ row.status === '待执行' && row.overdue === 1 ? '已逾期' : row.status }}</el-tag></template></el-table-column>
          <el-table-column prop="completeRemark" label="完成说明" min-width="120" show-overflow-tooltip />
          <el-table-column label="操作" width="120" align="center" fixed="right">
            <template #default="{ row }">
              <el-button v-if="row.status === '待执行'" link type="primary" @click="openCompleteTask(row)">完成</el-button>
              <el-button v-if="row.status === '待执行'" link type="danger" @click="cancelTask(row)">取消</el-button>
            </template>
          </el-table-column>
          <template #empty><el-empty description="暂无护理任务" :image-size="60" /></template>
        </el-table>
      </el-tab-pane>

      <!-- 交接班与排班 -->
      <el-tab-pane label="交接班与排班" name="handover">
        <div class="toolbar"><div class="section-title">交接班记录</div><el-button type="primary" size="small" :icon="Plus" @click="handoverVisible = true">新增交接班</el-button></div>
        <el-table :data="handovers" stripe border size="small" max-height="280">
          <el-table-column prop="shiftDate" label="日期" width="105" align="center" />
          <el-table-column prop="shiftName" label="班次" width="75" align="center" />
          <el-table-column prop="fromName" label="交班人" width="85" align="center" />
          <el-table-column prop="toName" label="接班人" width="85" align="center"><template #default="{ row }">{{ row.toName || '-' }}</template></el-table-column>
          <el-table-column prop="content" label="交接内容" min-width="220" show-overflow-tooltip />
          <el-table-column prop="unresolved" label="未完成事项" min-width="160" show-overflow-tooltip />
          <el-table-column prop="createTime" label="登记时间" width="155" align="center" />
          <template #empty><el-empty description="暂无交接班记录" :image-size="60" /></template>
        </el-table>
        <div class="toolbar" style="margin-top:18px">
          <div class="section-title">员工排班</div>
          <div style="display:flex;gap:8px;align-items:center">
            <el-date-picker v-model="scheduleDate" type="date" value-format="YYYY-MM-DD" placeholder="按日期筛选" size="small" style="width:140px" @change="loadSchedules" />
            <el-button type="primary" size="small" :icon="Plus" @click="scheduleVisible = true">新增排班</el-button>
          </div>
        </div>
        <el-table :data="schedules" stripe border size="small" max-height="260">
          <el-table-column prop="workDate" label="日期" width="110" align="center" />
          <el-table-column prop="staffName" label="员工" width="100" />
          <el-table-column prop="roleId" label="角色" width="95" align="center"><template #default="{ row }">{{ roleText(row.roleId) }}</template></el-table-column>
          <el-table-column label="班次" width="90" align="center"><template #default="{ row }"><el-tag :type="row.shiftName === '夜班' ? 'info' : row.shiftName === '休息' ? 'success' : 'warning'" size="small">{{ row.shiftName }}</el-tag></template></el-table-column>
          <el-table-column prop="remark" label="备注" min-width="140" />
          <el-table-column label="操作" width="80" align="center"><template #default="{ row }"><el-button link type="danger" @click="removeSchedule(row)">删除</el-button></template></el-table-column>
          <template #empty><el-empty description="暂无排班" :image-size="60" /></template>
        </el-table>
      </el-tab-pane>
    </el-tabs>

    <!-- 评估对话框 -->
    <el-dialog v-model="assessVisible" title="新增评估/复评" width="660px" destroy-on-close top="5vh">
      <el-form label-width="105px">
        <el-row :gutter="12">
          <el-col :span="12"><el-form-item label="客户" required><el-select v-model="assessForm.customerId" filterable style="width:100%"><el-option v-for="s in stays" :key="s.customerId" :label="s.customerName + '（' + s.roomNo + '）'" :value="s.customerId" /></el-select></el-form-item></el-col>
          <el-col :span="12"><el-form-item label="评估类型"><el-select v-model="assessForm.assessType" style="width:100%"><el-option v-for="t in ['入院','定期','返院','变更']" :key="t" :label="t" :value="t" /></el-select></el-form-item></el-col>
          <el-col :span="12"><el-form-item label="评估日期"><el-date-picker v-model="assessForm.assessDate" type="date" value-format="YYYY-MM-DD" style="width:100%" /></el-form-item></el-col>
          <el-col :span="12"><el-form-item label="下次复评"><el-date-picker v-model="assessForm.nextAssessDate" type="date" value-format="YYYY-MM-DD" style="width:100%" /></el-form-item></el-col>
          <el-col :span="6"><el-form-item label="自理"><el-input-number v-model="assessForm.selfcareScore" :min="0" :max="100" controls-position="right" style="width:100%" /></el-form-item></el-col>
          <el-col :span="6"><el-form-item label="认知"><el-input-number v-model="assessForm.cognitionScore" :min="0" :max="100" controls-position="right" style="width:100%" /></el-form-item></el-col>
          <el-col :span="6"><el-form-item label="行动"><el-input-number v-model="assessForm.mobilityScore" :min="0" :max="100" controls-position="right" style="width:100%" /></el-form-item></el-col>
          <el-col :span="6"><el-form-item label="风险"><el-input-number v-model="assessForm.riskScore" :min="0" :max="100" controls-position="right" style="width:100%" /></el-form-item></el-col>
          <el-col :span="6"><el-form-item label="跌倒"><el-select v-model="assessForm.fallRisk" clearable style="width:100%"><el-option v-for="r in risks" :key="r" :label="r" :value="r" /></el-select></el-form-item></el-col>
          <el-col :span="6"><el-form-item label="压疮"><el-select v-model="assessForm.pressureRisk" clearable style="width:100%"><el-option v-for="r in risks" :key="r" :label="r" :value="r" /></el-select></el-form-item></el-col>
          <el-col :span="6"><el-form-item label="吞咽"><el-select v-model="assessForm.swallowRisk" clearable style="width:100%"><el-option v-for="r in risks" :key="r" :label="r" :value="r" /></el-select></el-form-item></el-col>
          <el-col :span="6"><el-form-item label="走失"><el-select v-model="assessForm.wanderRisk" clearable style="width:100%"><el-option v-for="r in risks" :key="r" :label="r" :value="r" /></el-select></el-form-item></el-col>
          <el-col :span="12"><el-form-item label="建议护理级别"><el-select v-model="assessForm.resultLevelId" clearable style="width:100%"><el-option v-for="l in levels" :key="l.id" :label="l.levelName" :value="l.id" /></el-select></el-form-item></el-col>
          <el-col :span="12"><el-form-item label="同步调整级别"><el-switch v-model="assessForm.applyLevel" active-text="同步修改客户护理级别" /></el-form-item></el-col>
          <el-col :span="24"><el-form-item label="评估建议"><el-input v-model.trim="assessForm.suggestion" type="textarea" :rows="2" maxlength="500" /></el-form-item></el-col>
        </el-row>
      </el-form>
      <template #footer><div class="dialog-footer"><el-button @click="assessVisible = false">取消</el-button><el-button type="primary" :loading="saving" @click="submitAssess">保存</el-button></div></template>
    </el-dialog>

    <!-- 标签 -->
    <el-dialog v-model="tagVisible" title="添加风险标签" width="460px" destroy-on-close>
      <el-form label-width="90px">
        <el-form-item label="客户" required><el-select v-model="tagForm.customerId" filterable style="width:100%"><el-option v-for="s in stays" :key="s.customerId" :label="s.customerName + '（' + s.roomNo + '）'" :value="s.customerId" /></el-select></el-form-item>
        <el-form-item label="风险标签" required><el-select v-model="tagForm.tagName" filterable allow-create default-first-option style="width:100%"><el-option v-for="t in ['跌倒高风险','压疮高风险','吞咽困难/噎食','走失风险','坠床风险','吸氧需求','留置管路','约束','认知障碍','临终关怀']" :key="t" :label="t" :value="t" /></el-select></el-form-item>
        <el-form-item label="风险等级"><el-radio-group v-model="tagForm.tagLevel"><el-radio value="高">高</el-radio><el-radio value="中">中</el-radio><el-radio value="低">低</el-radio></el-radio-group></el-form-item>
        <el-form-item label="备注"><el-input v-model.trim="tagForm.remark" maxlength="255" /></el-form-item>
      </el-form>
      <template #footer><div class="dialog-footer"><el-button @click="tagVisible = false">取消</el-button><el-button type="primary" :loading="saving" @click="submitTag">保存</el-button></div></template>
    </el-dialog>

    <!-- 计划 -->
    <el-dialog v-model="planVisible" title="新建护理计划" width="520px" destroy-on-close>
      <el-form label-width="105px">
        <el-form-item label="客户" required><el-select v-model="planForm.customerId" filterable style="width:100%"><el-option v-for="s in stays" :key="s.customerId" :label="s.customerName + '（' + s.roomNo + '）'" :value="s.customerId" /></el-select></el-form-item>
        <el-form-item label="计划名称" required><el-input v-model.trim="planForm.planName" maxlength="100" /></el-form-item>
        <el-form-item label="对应护理级别"><el-select v-model="planForm.levelId" clearable style="width:100%"><el-option v-for="l in levels" :key="l.id" :label="l.levelName" :value="l.id" /></el-select></el-form-item>
        <el-form-item label="护理目标"><el-input v-model.trim="planForm.goal" type="textarea" :rows="2" maxlength="255" /></el-form-item>
        <el-form-item label="备注"><el-input v-model.trim="planForm.remark" maxlength="255" /></el-form-item>
      </el-form>
      <template #footer><div class="dialog-footer"><el-button @click="planVisible = false">取消</el-button><el-button type="primary" :loading="saving" @click="submitPlan">保存</el-button></div></template>
    </el-dialog>

    <!-- 任务 -->
    <el-dialog v-model="taskVisible" title="新增护理任务" width="540px" destroy-on-close>
      <el-form label-width="95px">
        <el-form-item label="客户" required><el-select v-model="taskForm.customerId" filterable style="width:100%"><el-option v-for="s in stays" :key="s.customerId" :label="s.customerName + '（' + s.roomNo + ' / ' + (s.bedNo || '-') + '）'" :value="s.customerId" /></el-select></el-form-item>
        <el-form-item label="任务类型"><el-select v-model="taskForm.taskType" filterable allow-create default-first-option style="width:100%"><el-option v-for="t in ['翻身','喂药','测量血压','巡视','协助进食','口腔护理','其他']" :key="t" :label="t" :value="t" /></el-select></el-form-item>
        <el-form-item label="任务内容" required><el-input v-model.trim="taskForm.title" maxlength="100" /></el-form-item>
        <el-form-item label="截止时间" required><el-date-picker v-model="taskForm.dueTime" type="datetime" value-format="YYYY-MM-DD HH:mm:ss" style="width:100%" /></el-form-item>
        <el-form-item label="负责人"><el-select v-model="taskForm.assignedUserId" clearable filterable style="width:100%"><el-option v-for="u in staff" :key="u.id" :label="u.nickname + '（' + u.roleName + '）'" :value="u.id" /></el-select></el-form-item>
      </el-form>
      <template #footer><div class="dialog-footer"><el-button @click="taskVisible = false">取消</el-button><el-button type="primary" :loading="saving" @click="submitTask">保存</el-button></div></template>
    </el-dialog>
    <el-dialog v-model="completeTaskVisible" title="完成任务" width="430px" destroy-on-close>
      <el-form label-width="90px">
        <el-form-item label="任务"><span>{{ completeTaskRow.customerName }} - {{ completeTaskRow.title }}</span></el-form-item>
        <el-form-item label="完成说明"><el-input v-model.trim="completeTaskForm.completeRemark" type="textarea" :rows="2" maxlength="500" /></el-form-item>
      </el-form>
      <template #footer><div class="dialog-footer"><el-button @click="completeTaskVisible = false">取消</el-button><el-button type="primary" :loading="saving" @click="submitCompleteTask">确认完成</el-button></div></template>
    </el-dialog>

    <!-- 交接班 -->
    <el-dialog v-model="handoverVisible" title="新增交接班记录" width="540px" destroy-on-close>
      <el-form label-width="95px">
        <el-form-item label="日期"><el-date-picker v-model="handoverForm.shiftDate" type="date" value-format="YYYY-MM-DD" style="width:100%" /></el-form-item>
        <el-form-item label="班次"><el-radio-group v-model="handoverForm.shiftName"><el-radio value="早班">早班</el-radio><el-radio value="中班">中班</el-radio><el-radio value="夜班">夜班</el-radio></el-radio-group></el-form-item>
        <el-form-item label="接班人"><el-select v-model="handoverForm.toUserId" clearable filterable style="width:100%"><el-option v-for="u in staff" :key="u.id" :label="u.nickname + '（' + u.roleName + '）'" :value="u.id" /></el-select></el-form-item>
        <el-form-item label="交接内容" required><el-input v-model.trim="handoverForm.content" type="textarea" :rows="3" maxlength="2000" /></el-form-item>
        <el-form-item label="未完成事项"><el-input v-model.trim="handoverForm.unresolved" type="textarea" :rows="2" maxlength="1000" /></el-form-item>
      </el-form>
      <template #footer><div class="dialog-footer"><el-button @click="handoverVisible = false">取消</el-button><el-button type="primary" :loading="saving" @click="submitHandover">保存</el-button></div></template>
    </el-dialog>

    <!-- 排班 -->
    <el-dialog v-model="scheduleVisible" title="新增排班" width="440px" destroy-on-close>
      <el-form label-width="85px">
        <el-form-item label="员工" required><el-select v-model="scheduleForm.staffId" filterable style="width:100%"><el-option v-for="u in staff" :key="u.id" :label="u.nickname + '（' + u.roleName + '）'" :value="u.id" /></el-select></el-form-item>
        <el-form-item label="日期" required><el-date-picker v-model="scheduleForm.workDate" type="date" value-format="YYYY-MM-DD" style="width:100%" /></el-form-item>
        <el-form-item label="班次" required><el-radio-group v-model="scheduleForm.shiftName"><el-radio value="早班">早班</el-radio><el-radio value="中班">中班</el-radio><el-radio value="夜班">夜班</el-radio><el-radio value="休息">休息</el-radio></el-radio-group></el-form-item>
        <el-form-item label="备注"><el-input v-model.trim="scheduleForm.remark" maxlength="255" /></el-form-item>
      </el-form>
      <template #footer><div class="dialog-footer"><el-button @click="scheduleVisible = false">取消</el-button><el-button type="primary" :loading="saving" @click="submitSchedule">保存</el-button></div></template>
    </el-dialog>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Search, Plus } from '@element-plus/icons-vue'
import { get, post, put, del } from '../../api/request'
import { cleanParams, todayStr } from '../../utils/format'

const loading = ref(false)
const saving = ref(false)
const tab = ref('assess')
const stays = ref([]); const levels = ref([]); const staff = ref([])
const risks = ['低', '中', '高']
const roleText = (id) => ({ 1: '管理员', 2: '健康管家', 4: '护士', 6: '前台', 14: '后勤维修' }[id] || '员工')

const assessments = ref([]); const assessQuery = reactive({ customerName: '' })
const loadAssessments = async () => { try { assessments.value = await get('/ops/assessments', cleanParams(assessQuery)) } catch (e) { /* ignore */ } }
const riskTags = (row) => [row.fallRisk && row.fallRisk !== '低' ? '跌倒:' + row.fallRisk : '', row.pressureRisk && row.pressureRisk !== '低' ? '压疮:' + row.pressureRisk : '', row.swallowRisk && row.swallowRisk !== '低' ? '吞咽:' + row.swallowRisk : '', row.wanderRisk && row.wanderRisk !== '低' ? '走失:' + row.wanderRisk : ''].filter(Boolean)
const assessVisible = ref(false)
const emptyAssess = () => ({ customerId: null, assessType: '定期', assessDate: todayStr(), nextAssessDate: '', selfcareScore: 70, cognitionScore: 70, mobilityScore: 70, riskScore: 30, fallRisk: '中', pressureRisk: '中', swallowRisk: '低', wanderRisk: '低', resultLevelId: null, applyLevel: false, suggestion: '' })
const assessForm = reactive(emptyAssess())
const openAssessAdd = () => { Object.assign(assessForm, emptyAssess()); assessVisible.value = true }
const submitAssess = async () => {
  if (!assessForm.customerId) { ElMessage.warning('请选择客户'); return }
  saving.value = true
  try { await post('/ops/assessments', { ...assessForm }); ElMessage.success('评估保存成功'); assessVisible.value = false; loadAssessments(); loadStays() } catch (e) { /* ignore */ } finally { saving.value = false }
}

const tags = ref([]); const tagQuery = reactive({ customerId: '' })
const loadTags = async () => { try { tags.value = await get('/ops/care-tags', cleanParams(tagQuery)) } catch (e) { /* ignore */ } }
const tagVisible = ref(false); const tagForm = reactive({ customerId: null, tagName: '', tagLevel: '中', remark: '' })
const submitTag = async () => {
  if (!tagForm.customerId || !tagForm.tagName) { ElMessage.warning('请选择客户和风险标签'); return }
  saving.value = true
  try { await post('/ops/care-tags', { ...tagForm }); ElMessage.success('风险标签已添加'); tagVisible.value = false; loadTags() } catch (e) { /* ignore */ } finally { saving.value = false }
}
const removeTag = async (row) => { try { await del(`/ops/care-tags/${row.id}`); ElMessage.success('已移除'); loadTags() } catch (e) { /* ignore */ } }

const plans = ref([]); const planCustomerId = ref('')
const loadPlans = async () => { try { plans.value = await get('/ops/care-plans', cleanParams({ customerId: planCustomerId.value })) } catch (e) { /* ignore */ } }
const planVisible = ref(false); const planForm = reactive({ customerId: null, planName: '', goal: '', levelId: null, remark: '' })
const openPlanAdd = () => { Object.assign(planForm, { customerId: null, planName: '', goal: '', levelId: null, remark: '' }); planVisible.value = true }
const submitPlan = async () => {
  if (!planForm.customerId || !planForm.planName) { ElMessage.warning('请选择客户并填写计划名称'); return }
  saving.value = true
  try { await post('/ops/care-plans', { ...planForm }); ElMessage.success('护理计划保存成功'); planVisible.value = false; loadPlans() } catch (e) { /* ignore */ } finally { saving.value = false }
}

const tasks = ref([]); const taskQuery = reactive({ customerName: '', status: '' })
const loadTasks = async () => { try { tasks.value = await get('/ops/care-tasks', cleanParams(taskQuery)) } catch (e) { /* ignore */ } }
const taskVisible = ref(false); const taskForm = reactive({ customerId: null, taskType: '翻身', title: '', dueTime: '', assignedUserId: null })
const openTaskAdd = () => { const d = new Date(Date.now() + 4 * 3600 * 1000); const p = (n) => String(n).padStart(2, '0'); const due = `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())} ${p(d.getHours())}:00:00`; Object.assign(taskForm, { customerId: null, taskType: '翻身', title: '', dueTime: due, assignedUserId: null }); taskVisible.value = true }
const submitTask = async () => {
  if (!taskForm.customerId || !taskForm.title || !taskForm.dueTime) { ElMessage.warning('请填写客户、任务内容和截止时间'); return }
  saving.value = true
  try { await post('/ops/care-tasks', { ...taskForm }); ElMessage.success('护理任务已创建'); taskVisible.value = false; loadTasks() } catch (e) { /* ignore */ } finally { saving.value = false }
}
const completeTaskVisible = ref(false); const completeTaskRow = ref({}); const completeTaskForm = reactive({ completeRemark: '' })
const openCompleteTask = (row) => { completeTaskRow.value = row; completeTaskForm.completeRemark = ''; completeTaskVisible.value = true }
const submitCompleteTask = async () => {
  saving.value = true
  try { await put(`/ops/care-tasks/${completeTaskRow.value.id}/complete`, { ...completeTaskForm }); ElMessage.success('任务已完成'); completeTaskVisible.value = false; loadTasks() } catch (e) { /* ignore */ } finally { saving.value = false }
}
const cancelTask = (row) => { ElMessageBox.confirm(`确定取消任务【${row.title}】吗？`, '取消任务', { confirmButtonText: '确定', cancelButtonText: '再想想', type: 'warning' }).then(async () => { try { await put(`/ops/care-tasks/${row.id}/cancel`, {}); ElMessage.success('已取消'); loadTasks() } catch (e) { /* ignore */ } }).catch(() => {}) }

const handovers = ref([])
const loadHandovers = async () => { try { handovers.value = await get('/ops/handovers') } catch (e) { /* ignore */ } }
const handoverVisible = ref(false); const handoverForm = reactive({ shiftDate: todayStr(), shiftName: '早班', toUserId: null, content: '', unresolved: '' })
const submitHandover = async () => {
  if (!handoverForm.content) { ElMessage.warning('请填写交接内容'); return }
  saving.value = true
  try { await post('/ops/handovers', { ...handoverForm }); ElMessage.success('交接班记录已保存'); handoverVisible.value = false; loadHandovers() } catch (e) { /* ignore */ } finally { saving.value = false }
}
const schedules = ref([]); const scheduleDate = ref('')
const loadSchedules = async () => { try { schedules.value = await get('/ops/schedules', cleanParams({ workDate: scheduleDate.value })) } catch (e) { /* ignore */ } }
const scheduleVisible = ref(false); const scheduleForm = reactive({ staffId: null, workDate: todayStr(), shiftName: '早班', remark: '' })
const submitSchedule = async () => {
  if (!scheduleForm.staffId) { ElMessage.warning('请选择员工'); return }
  saving.value = true
  try { await post('/ops/schedules', { ...scheduleForm }); ElMessage.success('排班成功'); scheduleVisible.value = false; loadSchedules() } catch (e) { /* ignore */ } finally { saving.value = false }
}
const removeSchedule = async (row) => { try { await del(`/ops/schedules/${row.id}`); ElMessage.success('排班已删除'); loadSchedules() } catch (e) { /* ignore */ } }

const loadStays = async () => { try { stays.value = await get('/ops/stays') } catch (e) { /* ignore */ } }
const onTab = (name) => {
  if (name === 'assess') loadAssessments()
  else if (name === 'tags') loadTags()
  else if (name === 'plans') loadPlans()
  else if (name === 'tasks') loadTasks()
  else if (name === 'handover') { loadHandovers(); loadSchedules() }
}
onMounted(async () => {
  loading.value = true
  try {
    const [lv, st] = await Promise.all([get('/ops/levels'), get('/ops/staff-options')])
    levels.value = lv; staff.value = st
    await loadStays()
  } catch (e) { /* ignore */ } finally { loading.value = false }
  loadAssessments()
})
</script>

<style scoped>
.toolbar { display: flex; justify-content: space-between; align-items: center; margin-bottom: 10px; }
.section-title { font-weight: 600; color: #1d2b3a; padding-left: 8px; border-left: 3px solid #409eff; line-height: 1.2; }
</style>
