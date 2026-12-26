<template>
  <div>
    <el-card shadow="never" class="page-card">
      <div class="workbench-banner">
        <div>
          <div class="banner-title">前台 / 客服工作台</div>
          <div class="banner-sub">客户基本资料查询（敏感信息脱敏）、探视登记、服务工单、家属申请处理与活动管理</div>
        </div>
      </div>
    </el-card>

    <el-card shadow="never">
      <el-tabs v-model="activeTab" @tab-change="onTabChange">
        <!-- 客户查询 -->
        <el-tab-pane label="客户查询" name="customers">
          <div class="search-bar">
            <el-input v-model.trim="customerQuery.name" placeholder="客户姓名（模糊查询）" clearable @keyup.enter="loadCustomers" />
            <el-button type="primary" :icon="Search" @click="loadCustomers">查询</el-button>
            <el-button :icon="RefreshLeft" @click="resetCustomers">重置</el-button>
            <div style="flex: 1"></div>
            <span class="muted">前台仅可查看客户基本资料、床位及家属联系方式，身份证号已脱敏</span>
          </div>
          <el-table v-loading="customerLoading" :data="customerList" stripe border>
            <el-table-column prop="customerName" label="客户姓名" width="100" />
            <el-table-column label="性别" width="65" align="center"><template #default="{ row }">{{ genderText(row.customerSex) }}</template></el-table-column>
            <el-table-column prop="customerAge" label="年龄" width="65" align="center" />
            <el-table-column prop="idcardMasked" label="身份证号（脱敏）" width="180" />
            <el-table-column prop="buildingNo" label="楼栋" width="70" align="center" />
            <el-table-column prop="roomNo" label="房间号" width="85" align="center" />
            <el-table-column prop="bedNo" label="床位号" width="95" align="center" />
            <el-table-column prop="familyMember" label="家属" width="90" />
            <el-table-column prop="contactTel" label="联系电话" width="125" />
            <el-table-column prop="checkinDate" label="入住日期" width="110" align="center" />
            <el-table-column prop="expirationDate" label="合同到期" width="110" align="center" />
            <template #empty><el-empty description="暂无客户信息" /></template>
          </el-table>
        </el-tab-pane>

        <!-- 探视登记 -->
        <el-tab-pane label="探视登记" name="visits">
          <div class="search-bar">
            <el-input v-model.trim="visitQuery.customerName" placeholder="客户姓名（模糊查询）" clearable @keyup.enter="loadVisits" />
            <el-select v-model="visitQuery.status" placeholder="全部状态" clearable style="width: 140px" @change="loadVisits">
              <el-option v-for="s in ['已预约','已到访','已完成','已取消']" :key="s" :label="s" :value="s" />
            </el-select>
            <el-button type="primary" :icon="Search" @click="loadVisits">查询</el-button>
            <el-button :icon="RefreshLeft" @click="resetVisits">重置</el-button>
            <div style="flex: 1"></div>
            <el-button type="primary" :icon="Plus" @click="openVisitAdd">新增探视登记</el-button>
          </div>
          <el-table v-loading="visitLoading" :data="visits" stripe border>
            <el-table-column prop="customerName" label="探视客户" width="100" />
            <el-table-column prop="roomNo" label="房间号" width="80" align="center" />
            <el-table-column prop="bedNo" label="床位号" width="95" align="center" />
            <el-table-column prop="visitorName" label="探视人" width="90" />
            <el-table-column prop="visitorPhone" label="探视人电话" width="125" />
            <el-table-column prop="relation" label="关系" width="80" />
            <el-table-column label="探视时间" width="165" align="center"><template #default="{ row }">{{ formatDateTime(row.visitTime) }}</template></el-table-column>
            <el-table-column prop="purpose" label="探视事由" min-width="120" show-overflow-tooltip />
            <el-table-column label="状态" width="90" align="center">
              <template #default="{ row }"><el-tag :type="visitTag(row.status)">{{ row.status }}</el-tag></template>
            </el-table-column>
            <el-table-column prop="remark" label="备注" min-width="120" show-overflow-tooltip />
            <el-table-column label="操作" width="100" align="center" fixed="right">
              <template #default="{ row }"><el-button link type="primary" @click="openVisitStatus(row)">更新状态</el-button></template>
            </el-table-column>
            <template #empty><el-empty description="暂无探视登记" /></template>
          </el-table>
        </el-tab-pane>

        <!-- 服务工单 -->
        <el-tab-pane label="服务工单" name="tickets">
          <div class="search-bar">
            <el-input v-model.trim="ticketQuery.customerName" placeholder="客户姓名（模糊查询）" clearable @keyup.enter="loadTickets" />
            <el-select v-model="ticketQuery.type" placeholder="全部类型" clearable style="width: 120px" @change="loadTickets">
              <el-option v-for="t in ['呼叫','投诉','建议','评价','工单']" :key="t" :label="t" :value="t" />
            </el-select>
            <el-select v-model="ticketQuery.status" placeholder="全部状态" clearable style="width: 130px" @change="loadTickets">
              <el-option v-for="s in ['待处理','处理中','已完成','已关闭']" :key="s" :label="s" :value="s" />
            </el-select>
            <el-button type="primary" :icon="Search" @click="loadTickets">查询</el-button>
            <el-button :icon="RefreshLeft" @click="resetTickets">重置</el-button>
            <div style="flex: 1"></div>
            <el-button type="primary" :icon="Plus" @click="openTicketAdd">新建服务工单</el-button>
          </div>
          <el-table v-loading="ticketLoading" :data="tickets" stripe border>
            <el-table-column prop="customerName" label="客户" width="90"><template #default="{ row }">{{ row.customerName || '-' }}</template></el-table-column>
            <el-table-column prop="type" label="类型" width="75" align="center" />
            <el-table-column prop="title" label="标题" min-width="140" show-overflow-tooltip />
            <el-table-column prop="content" label="内容" min-width="160" show-overflow-tooltip />
            <el-table-column label="优先级" width="80" align="center"><template #default="{ row }"><el-tag :type="row.priority === '紧急' ? 'danger' : row.priority === '重要' ? 'warning' : 'info'" effect="plain" size="small">{{ row.priority }}</el-tag></template></el-table-column>
            <el-table-column prop="source" label="来源" width="80" align="center" />
            <el-table-column label="状态" width="90" align="center"><template #default="{ row }"><el-tag :type="ticketTag(row.status)">{{ row.status }}</el-tag></template></el-table-column>
            <el-table-column prop="handler" label="处理人" width="90" align="center"><template #default="{ row }">{{ row.handler || '-' }}</template></el-table-column>
            <el-table-column prop="handleResult" label="处理结果" min-width="140" show-overflow-tooltip><template #default="{ row }">{{ row.handleResult || '-' }}</template></el-table-column>
            <el-table-column label="操作" width="90" align="center" fixed="right">
              <template #default="{ row }"><el-button link type="primary" @click="openTicketHandle(row)">处理</el-button></template>
            </el-table-column>
            <template #empty><el-empty description="暂无服务工单" /></template>
          </el-table>
        </el-tab-pane>

        <!-- 家属申请 -->
        <el-tab-pane label="家属申请" name="requests">
          <div class="search-bar">
            <el-select v-model="requestStatus" placeholder="全部状态" clearable style="width: 150px" @change="loadRequests">
              <el-option v-for="s in ['待处理','已联系','已完成','已取消']" :key="s" :label="s" :value="s" />
            </el-select>
            <el-button type="primary" :icon="Search" @click="loadRequests">查询</el-button>
          </div>
          <el-table v-loading="requestLoading" :data="requests" stripe border>
            <el-table-column prop="customerName" label="客户" width="100" />
            <el-table-column prop="roomNo" label="房间号" width="80" align="center" />
            <el-table-column label="意向类型" width="100" align="center"><template #default="{ row }">{{ requestTypeText(row.requestType) }}</template></el-table-column>
            <el-table-column prop="content" label="申请说明" min-width="180" show-overflow-tooltip />
            <el-table-column prop="expectTime" label="期望时间" width="110" align="center"><template #default="{ row }">{{ row.expectTime || '-' }}</template></el-table-column>
            <el-table-column prop="submitter" label="提交人" width="110" />
            <el-table-column label="状态" width="90" align="center"><template #default="{ row }"><el-tag :type="row.status === '待处理' ? 'warning' : row.status === '已完成' ? 'success' : row.status === '已取消' ? 'info' : 'primary'">{{ row.status }}</el-tag></template></el-table-column>
            <el-table-column prop="handleRemark" label="处理反馈" min-width="150" show-overflow-tooltip><template #default="{ row }">{{ row.handleRemark || '-' }}</template></el-table-column>
            <el-table-column prop="handler" label="处理人" width="90" align="center"><template #default="{ row }">{{ row.handler || '-' }}</template></el-table-column>
            <el-table-column prop="createTime" label="提交时间" width="160" align="center" />
            <el-table-column label="操作" width="90" align="center" fixed="right">
              <template #default="{ row }"><el-button link type="primary" :disabled="row.status === '已完成' || row.status === '已取消'" @click="openRequestHandle(row)">处理</el-button></template>
            </el-table-column>
            <template #empty><el-empty description="暂无家属申请" /></template>
          </el-table>
        </el-tab-pane>

        <!-- 活动管理 -->
        <el-tab-pane label="活动管理" name="activities">
          <div class="search-bar">
            <el-button type="primary" :icon="Search" @click="loadActivities">刷新活动</el-button>
            <div style="flex: 1"></div>
            <el-button type="primary" :icon="Plus" @click="openActivityAdd">新增活动</el-button>
          </div>
          <el-table v-loading="activityLoading" :data="activities" stripe border>
            <el-table-column prop="title" label="活动标题" min-width="150" />
            <el-table-column label="活动时间" width="165" align="center"><template #default="{ row }">{{ formatDateTime(row.activityTime) }}</template></el-table-column>
            <el-table-column prop="location" label="活动地点" width="110" />
            <el-table-column prop="description" label="活动内容" min-width="160" show-overflow-tooltip />
            <el-table-column prop="notice" label="活动注意事项" min-width="150" show-overflow-tooltip />
            <el-table-column label="状态" width="90" align="center"><template #default="{ row }"><el-tag :type="row.status === '报名中' ? 'success' : row.status === '已结束' ? 'info' : 'warning'">{{ row.status }}</el-tag></template></el-table-column>
            <el-table-column prop="signupCount" label="报名人数" width="90" align="center" />
            <el-table-column label="操作" width="200" align="center" fixed="right">
              <template #default="{ row }">
                <el-button link type="primary" @click="openSignups(row)">报名/签到</el-button>
                <el-button link type="primary" @click="openActivityEdit(row)">编辑</el-button>
                <el-button link type="danger" @click="removeActivity(row)">删除</el-button>
              </template>
            </el-table-column>
            <template #empty><el-empty description="暂无活动" /></template>
          </el-table>
        </el-tab-pane>
      </el-tabs>
    </el-card>

    <!-- 探视新增 -->
    <el-dialog v-model="visitAddVisible" title="新增探视登记" width="540px" destroy-on-close>
      <el-form ref="visitFormRef" :model="visitForm" :rules="visitRules" label-width="100px">
        <el-form-item label="探视客户" prop="customerId">
          <el-select v-model="visitForm.customerId" placeholder="请选择客户" filterable style="width: 100%">
            <el-option v-for="c in customerOptions" :key="c.id" :label="c.customerName + '（' + c.roomNo + ' / ' + (c.bedNo || '-') + '）'" :value="c.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="探视人" prop="visitorName"><el-input v-model.trim="visitForm.visitorName" maxlength="50" placeholder="请输入探视人姓名" /></el-form-item>
        <el-form-item label="探视人电话" prop="visitorPhone"><el-input v-model.trim="visitForm.visitorPhone" maxlength="30" placeholder="请输入联系电话" /></el-form-item>
        <el-form-item label="与老人关系"><el-input v-model.trim="visitForm.relation" maxlength="30" placeholder="如：儿子、女儿" /></el-form-item>
        <el-form-item label="探视时间" prop="visitTime">
          <el-date-picker v-model="visitForm.visitTime" type="datetime" value-format="YYYY-MM-DD HH:mm:ss" placeholder="请选择探视时间" style="width: 100%" />
        </el-form-item>
        <el-form-item label="探视事由"><el-input v-model.trim="visitForm.purpose" maxlength="255" placeholder="请输入探视事由" /></el-form-item>
        <el-form-item label="备注"><el-input v-model.trim="visitForm.remark" maxlength="255" placeholder="选填" /></el-form-item>
      </el-form>
      <template #footer><div class="dialog-footer"><el-button @click="visitAddVisible = false">取消</el-button><el-button type="primary" :loading="saving" @click="submitVisit">保存登记</el-button></div></template>
    </el-dialog>

    <!-- 探视状态 -->
    <el-dialog v-model="visitStatusVisible" title="更新探视状态" width="430px" destroy-on-close>
      <el-form label-width="90px">
        <el-form-item label="客户"><span>{{ visitRow.customerName }}（{{ visitRow.visitorName }} 探视）</span></el-form-item>
        <el-form-item label="状态" required>
          <el-radio-group v-model="visitStatusForm.status"><el-radio v-for="s in ['已预约','已到访','已完成','已取消']" :key="s" :value="s">{{ s }}</el-radio></el-radio-group>
        </el-form-item>
        <el-form-item label="备注"><el-input v-model.trim="visitStatusForm.remark" type="textarea" :rows="2" maxlength="255" /></el-form-item>
      </el-form>
      <template #footer><div class="dialog-footer"><el-button @click="visitStatusVisible = false">取消</el-button><el-button type="primary" :loading="saving" @click="submitVisitStatus">保存</el-button></div></template>
    </el-dialog>

    <!-- 工单新增 -->
    <el-dialog v-model="ticketAddVisible" title="新建服务工单" width="520px" destroy-on-close>
      <el-form ref="ticketFormRef" :model="ticketForm" :rules="ticketRules" label-width="90px">
        <el-form-item label="客户"><el-select v-model="ticketForm.customerId" placeholder="可选，选择关联客户" filterable clearable style="width: 100%"><el-option v-for="c in customerOptions" :key="c.id" :label="c.customerName + '（' + c.roomNo + '）'" :value="c.id" /></el-select></el-form-item>
        <el-form-item label="类型" prop="type"><el-select v-model="ticketForm.type" style="width: 100%"><el-option v-for="t in ['投诉','建议','评价','呼叫','工单']" :key="t" :label="t" :value="t" /></el-select></el-form-item>
        <el-form-item label="优先级" prop="priority"><el-radio-group v-model="ticketForm.priority"><el-radio value="普通">普通</el-radio><el-radio value="重要">重要</el-radio><el-radio value="紧急">紧急</el-radio></el-radio-group></el-form-item>
        <el-form-item label="标题" prop="title"><el-input v-model.trim="ticketForm.title" maxlength="100" placeholder="请输入工单标题" /></el-form-item>
        <el-form-item label="内容"><el-input v-model.trim="ticketForm.content" type="textarea" :rows="3" maxlength="500" placeholder="请输入详细内容" /></el-form-item>
      </el-form>
      <template #footer><div class="dialog-footer"><el-button @click="ticketAddVisible = false">取消</el-button><el-button type="primary" :loading="saving" @click="submitTicket">保存</el-button></div></template>
    </el-dialog>

    <!-- 工单处理 -->
    <el-dialog v-model="ticketHandleVisible" title="处理服务工单" width="500px" destroy-on-close>
      <el-descriptions :column="1" border size="small" style="margin-bottom: 14px">
        <el-descriptions-item label="工单">{{ ticketRow.type }} · {{ ticketRow.title }}</el-descriptions-item>
        <el-descriptions-item label="内容">{{ ticketRow.content || '-' }}</el-descriptions-item>
        <el-descriptions-item label="来源/客户">{{ ticketRow.source }} · {{ ticketRow.customerName || '未关联客户' }}</el-descriptions-item>
      </el-descriptions>
      <el-form label-width="90px">
        <el-form-item label="处理状态" required><el-radio-group v-model="ticketHandleForm.status"><el-radio v-for="s in ['待处理','处理中','已完成','已关闭']" :key="s" :value="s">{{ s }}</el-radio></el-radio-group></el-form-item>
        <el-form-item label="处理结果"><el-input v-model.trim="ticketHandleForm.handleResult" type="textarea" :rows="3" maxlength="500" placeholder="请填写处理结果" /></el-form-item>
      </el-form>
      <template #footer><div class="dialog-footer"><el-button @click="ticketHandleVisible = false">取消</el-button><el-button type="primary" :loading="saving" @click="submitTicketHandle">保存</el-button></div></template>
    </el-dialog>

    <!-- 家属申请处理 -->
    <el-dialog v-model="requestHandleVisible" title="处理家属申请" width="480px" destroy-on-close>
      <el-descriptions :column="1" border size="small" style="margin-bottom: 14px">
        <el-descriptions-item label="客户">{{ requestRow.customerName }}</el-descriptions-item>
        <el-descriptions-item label="意向">{{ requestTypeText(requestRow.requestType) }}</el-descriptions-item>
        <el-descriptions-item label="申请说明">{{ requestRow.content }}</el-descriptions-item>
        <el-descriptions-item label="期望时间">{{ requestRow.expectTime || '-' }}</el-descriptions-item>
      </el-descriptions>
      <el-form label-width="90px">
        <el-form-item label="处理状态" required><el-radio-group v-model="requestHandleForm.status"><el-radio v-for="s in ['待处理','已联系','已完成','已取消']" :key="s" :value="s">{{ s }}</el-radio></el-radio-group></el-form-item>
        <el-form-item label="处理反馈"><el-input v-model.trim="requestHandleForm.handleRemark" type="textarea" :rows="3" maxlength="255" placeholder="请填写与家属沟通的结果" /></el-form-item>
      </el-form>
      <template #footer><div class="dialog-footer"><el-button @click="requestHandleVisible = false">取消</el-button><el-button type="primary" :loading="saving" @click="submitRequestHandle">保存</el-button></div></template>
    </el-dialog>

    <!-- 活动新增/编辑 -->
    <el-dialog v-model="activityVisible" :title="activityForm.id ? '编辑活动' : '新增活动'" width="560px" destroy-on-close>
      <el-form ref="activityFormRef" :model="activityForm" :rules="activityRules" label-width="105px">
        <el-form-item label="活动标题" prop="title"><el-input v-model.trim="activityForm.title" maxlength="100" placeholder="请输入活动标题" /></el-form-item>
        <el-form-item label="活动时间" prop="activityTime"><el-date-picker v-model="activityForm.activityTime" type="datetime" value-format="YYYY-MM-DD HH:mm:ss" placeholder="请选择活动时间" style="width: 100%" /></el-form-item>
        <el-form-item label="活动地点"><el-input v-model.trim="activityForm.location" maxlength="100" placeholder="如：一楼活动室" /></el-form-item>
        <el-form-item label="活动内容"><el-input v-model.trim="activityForm.description" type="textarea" :rows="2" maxlength="500" /></el-form-item>
        <el-form-item label="活动注意事项"><el-input v-model.trim="activityForm.notice" type="textarea" :rows="2" maxlength="255" placeholder="如：穿宽松衣物、行动不便者由护工陪同" /></el-form-item>
        <el-form-item label="活动状态"><el-radio-group v-model="activityForm.status"><el-radio v-for="s in ['报名中','进行中','已结束']" :key="s" :value="s">{{ s }}</el-radio></el-radio-group></el-form-item>
      </el-form>
      <template #footer><div class="dialog-footer"><el-button @click="activityVisible = false">取消</el-button><el-button type="primary" :loading="saving" @click="submitActivity">保存</el-button></div></template>
    </el-dialog>

    <!-- 活动报名/签到 -->
    <el-dialog v-model="signupVisible" :title="'报名与签到 - ' + signupActivity.title" width="900px" destroy-on-close top="6vh">
      <el-alert type="info" :closable="false" show-icon style="margin-bottom: 12px">
        <template #title>活动注意事项：{{ signupActivity.notice || '无' }}；活动时间：{{ formatDateTime(signupActivity.activityTime) }}；地点：{{ signupActivity.location || '-' }}</template>
      </el-alert>
      <div class="search-bar">
        <el-select v-model="signupCustomerId" placeholder="选择要报名的老人" filterable style="width: 260px">
          <el-option v-for="c in customerOptions" :key="c.id" :label="c.customerName + '（' + c.roomNo + ' / ' + (c.bedNo || '-') + '）'" :value="c.id" />
        </el-select>
        <el-button type="primary" :icon="Plus" :loading="saving" @click="addSignup">添加报名</el-button>
      </div>
      <el-table v-loading="signupLoading" :data="signups" stripe border size="small" max-height="360">
        <el-table-column prop="customerName" label="老人姓名" width="100" />
        <el-table-column prop="roomNo" label="房间号" width="85" align="center" />
        <el-table-column prop="bedNo" label="床位号" width="95" align="center" />
        <el-table-column prop="customerAttention" label="注意事项" min-width="130" show-overflow-tooltip><template #default="{ row }">{{ row.customerAttention || '-' }}</template></el-table-column>
        <el-table-column label="状态" width="85" align="center"><template #default="{ row }"><el-tag :type="row.status === '已签到' ? 'success' : row.status === '已取消' ? 'info' : 'warning'" size="small">{{ row.status }}</el-tag></template></el-table-column>
        <el-table-column prop="checkinTime" label="签到时间" width="155" align="center"><template #default="{ row }">{{ formatDateTime(row.checkinTime) || '-' }}</template></el-table-column>
        <el-table-column prop="serviceHours" label="服务时长" width="85" align="center" />
        <el-table-column label="操作" width="130" align="center">
          <template #default="{ row }">
            <el-button v-if="row.status === '已报名'" link type="primary" @click="checkinSignup(row)">签到</el-button>
            <el-button link type="danger" @click="removeSignup(row)">移除</el-button>
          </template>
        </el-table-column>
        <template #empty><el-empty description="暂无报名人员" :image-size="60" /></template>
      </el-table>
      <template #footer><div class="dialog-footer"><el-button type="primary" @click="signupVisible = false">完成</el-button></div></template>
    </el-dialog>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Search, RefreshLeft, Plus } from '@element-plus/icons-vue'
import { get, post, put, del } from '../api/request'
import { cleanParams, formatDateTime, genderText } from '../utils/format'

const activeTab = ref('customers')
const saving = ref(false)

// 客户选项与列表
const customerOptions = ref([])
const customerList = ref([])
const customerLoading = ref(false)
const customerQuery = reactive({ name: '' })
const loadCustomerOptions = async () => {
  try { customerOptions.value = await get('/reception/customers') } catch (e) { customerOptions.value = [] }
}
const loadCustomers = async () => {
  customerLoading.value = true
  try { customerList.value = await get('/reception/customers', cleanParams(customerQuery)) } catch (e) { /* ignore */ } finally { customerLoading.value = false }
}
const resetCustomers = () => { customerQuery.name = ''; loadCustomers() }

// 探视
const visitLoading = ref(false)
const visits = ref([])
const visitQuery = reactive({ customerName: '', status: '' })
const loadVisits = async () => {
  visitLoading.value = true
  try { visits.value = await get('/reception/visits', cleanParams(visitQuery)) } catch (e) { /* ignore */ } finally { visitLoading.value = false }
}
const resetVisits = () => { visitQuery.customerName = ''; visitQuery.status = ''; loadVisits() }
const visitTag = (s) => ({ 已预约: 'warning', 已到访: 'primary', 已完成: 'success', 已取消: 'info' }[s] || 'info')
const visitAddVisible = ref(false)
const visitFormRef = ref()
const visitForm = reactive({ customerId: null, visitorName: '', visitorPhone: '', relation: '', visitTime: '', purpose: '', remark: '' })
const visitRules = {
  customerId: [{ required: true, message: '请选择探视客户', trigger: 'change' }],
  visitorName: [{ required: true, message: '请输入探视人姓名', trigger: 'blur' }],
  visitorPhone: [{ required: true, message: '请输入探视人电话', trigger: 'blur' }],
  visitTime: [{ required: true, message: '请选择探视时间', trigger: 'change' }]
}
const openVisitAdd = async () => {
  if (customerOptions.value.length === 0) await loadCustomerOptions()
  Object.assign(visitForm, { customerId: null, visitorName: '', visitorPhone: '', relation: '', visitTime: '', purpose: '', remark: '' })
  visitAddVisible.value = true
}
const submitVisit = () => {
  visitFormRef.value.validate(async (valid) => {
    if (!valid) return
    saving.value = true
    try {
      await post('/reception/visits', { ...visitForm })
      ElMessage.success('探视登记成功')
      visitAddVisible.value = false
      loadVisits()
    } catch (e) { /* ignore */ } finally { saving.value = false }
  })
}
const visitStatusVisible = ref(false)
const visitRow = ref({})
const visitStatusForm = reactive({ status: '已到访', remark: '' })
const openVisitStatus = (row) => { visitRow.value = row; visitStatusForm.status = row.status === '已预约' ? '已到访' : row.status === '已到访' ? '已完成' : row.status; visitStatusForm.remark = row.remark || ''; visitStatusVisible.value = true }
const submitVisitStatus = async () => {
  saving.value = true
  try {
    await put(`/reception/visits/${visitRow.value.id}`, { ...visitStatusForm })
    ElMessage.success('探视状态已更新')
    visitStatusVisible.value = false
    loadVisits()
  } catch (e) { /* ignore */ } finally { saving.value = false }
}

// 工单
const ticketLoading = ref(false)
const tickets = ref([])
const ticketQuery = reactive({ customerName: '', type: '', status: '' })
const loadTickets = async () => {
  ticketLoading.value = true
  try { tickets.value = await get('/reception/tickets', cleanParams(ticketQuery)) } catch (e) { /* ignore */ } finally { ticketLoading.value = false }
}
const resetTickets = () => { ticketQuery.customerName = ''; ticketQuery.type = ''; ticketQuery.status = ''; loadTickets() }
const ticketTag = (s) => ({ 待处理: 'danger', 处理中: 'warning', 已完成: 'success', 已关闭: 'info' }[s] || 'info')
const ticketAddVisible = ref(false)
const ticketFormRef = ref()
const ticketForm = reactive({ customerId: null, type: '投诉', priority: '普通', title: '', content: '' })
const ticketRules = {
  type: [{ required: true, message: '请选择类型', trigger: 'change' }],
  title: [{ required: true, message: '请输入工单标题', trigger: 'blur' }]
}
const openTicketAdd = async () => {
  if (customerOptions.value.length === 0) await loadCustomerOptions()
  Object.assign(ticketForm, { customerId: null, type: '投诉', priority: '普通', title: '', content: '' })
  ticketAddVisible.value = true
}
const submitTicket = () => {
  ticketFormRef.value.validate(async (valid) => {
    if (!valid) return
    saving.value = true
    try {
      await post('/reception/tickets', { ...ticketForm })
      ElMessage.success('服务工单已创建')
      ticketAddVisible.value = false
      loadTickets()
    } catch (e) { /* ignore */ } finally { saving.value = false }
  })
}
const ticketHandleVisible = ref(false)
const ticketRow = ref({})
const ticketHandleForm = reactive({ status: '处理中', handleResult: '' })
const openTicketHandle = (row) => { ticketRow.value = row; ticketHandleForm.status = row.status === '待处理' ? '处理中' : row.status === '处理中' ? '已完成' : row.status; ticketHandleForm.handleResult = row.handleResult || ''; ticketHandleVisible.value = true }
const submitTicketHandle = async () => {
  saving.value = true
  try {
    await put(`/reception/tickets/${ticketRow.value.id}`, { ...ticketHandleForm })
    ElMessage.success('服务工单已更新')
    ticketHandleVisible.value = false
    loadTickets()
  } catch (e) { /* ignore */ } finally { saving.value = false }
}

// 家属申请
const requestLoading = ref(false)
const requests = ref([])
const requestStatus = ref('')
const loadRequests = async () => {
  requestLoading.value = true
  try { requests.value = await get('/reception/family-requests', cleanParams({ status: requestStatus.value })) } catch (e) { /* ignore */ } finally { requestLoading.value = false }
}
const requestTypeText = (t) => ({ VISIT: '探视意向', OUTWARD: '外出意向', BACKDOWN: '退住意向', RENEW: '续费意向' }[t] || t)
const requestHandleVisible = ref(false)
const requestRow = ref({})
const requestHandleForm = reactive({ status: '已联系', handleRemark: '' })
const openRequestHandle = (row) => { requestRow.value = row; requestHandleForm.status = row.status === '待处理' ? '已联系' : '已完成'; requestHandleForm.handleRemark = row.handleRemark || ''; requestHandleVisible.value = true }
const submitRequestHandle = async () => {
  saving.value = true
  try {
    await put(`/reception/family-requests/${requestRow.value.id}`, { ...requestHandleForm })
    ElMessage.success('家属申请处理已更新')
    requestHandleVisible.value = false
    loadRequests()
  } catch (e) { /* ignore */ } finally { saving.value = false }
}

// 活动
const activityLoading = ref(false)
const activities = ref([])
const loadActivities = async () => {
  activityLoading.value = true
  try { activities.value = await get('/reception/activities') } catch (e) { /* ignore */ } finally { activityLoading.value = false }
}
const activityVisible = ref(false)
const activityFormRef = ref()
const emptyActivity = () => ({ id: null, title: '', activityTime: '', location: '', description: '', notice: '', status: '报名中' })
const activityForm = reactive(emptyActivity())
const activityRules = {
  title: [{ required: true, message: '请输入活动标题', trigger: 'blur' }],
  activityTime: [{ required: true, message: '请选择活动时间', trigger: 'change' }]
}
const openActivityAdd = () => { Object.assign(activityForm, emptyActivity()); activityVisible.value = true }
const openActivityEdit = (row) => { Object.assign(activityForm, emptyActivity()); Object.keys(activityForm).forEach((k) => { if (row[k] !== undefined) activityForm[k] = row[k] }); activityVisible.value = true }
const submitActivity = () => {
  activityFormRef.value.validate(async (valid) => {
    if (!valid) return
    saving.value = true
    try {
      const payload = {
        title: activityForm.title, activityTime: activityForm.activityTime, location: activityForm.location,
        description: activityForm.description, notice: activityForm.notice, status: activityForm.status
      }
      if (activityForm.id) {
        await put(`/reception/activities/${activityForm.id}`, payload)
        ElMessage.success('活动更新成功')
      } else {
        await post('/reception/activities', payload)
        ElMessage.success('活动创建成功')
      }
      activityVisible.value = false
      loadActivities()
    } catch (e) { /* ignore */ } finally { saving.value = false }
  })
}
const removeActivity = (row) => {
  ElMessageBox.confirm(`确定删除活动【${row.title}】吗？`, '删除确认', { confirmButtonText: '确定删除', cancelButtonText: '取消', type: 'warning' }).then(async () => {
    try {
      await del(`/reception/activities/${row.id}`)
      ElMessage.success('活动已删除')
      loadActivities()
    } catch (e) { /* ignore */ }
  }).catch(() => {})
}
const signupVisible = ref(false)
const signupLoading = ref(false)
const signupActivity = ref({})
const signups = ref([])
const signupCustomerId = ref(null)
const loadSignups = async () => {
  signupLoading.value = true
  try { signups.value = await get(`/reception/activities/${signupActivity.value.id}/signups`) } catch (e) { /* ignore */ } finally { signupLoading.value = false }
}
const openSignups = async (row) => {
  signupActivity.value = row
  signupCustomerId.value = null
  signups.value = []
  signupVisible.value = true
  if (customerOptions.value.length === 0) await loadCustomerOptions()
  loadSignups()
}
const addSignup = async () => {
  if (!signupCustomerId.value) { ElMessage.warning('请选择要报名的老人'); return }
  saving.value = true
  try {
    await post(`/reception/activities/${signupActivity.value.id}/signups`, { customerId: signupCustomerId.value })
    ElMessage.success('报名成功')
    signupCustomerId.value = null
    loadSignups()
    loadActivities()
  } catch (e) { /* ignore */ } finally { saving.value = false }
}
const checkinSignup = (row) => {
  ElMessageBox.prompt('请输入本次志愿服务时长（小时）', '活动签到', {
    confirmButtonText: '确认签到', cancelButtonText: '取消', inputValue: '1',
    inputPattern: /^\d+(\.\d)?$/, inputErrorMessage: '请输入 0-9.9 之间的小时数'
  }).then(async ({ value }) => {
    try {
      await put(`/reception/signups/${row.id}/checkin`, { status: '已签到', serviceHours: Number(value) })
      ElMessage.success('签到成功')
      loadSignups()
    } catch (e) { /* ignore */ }
  }).catch(() => {})
}
const removeSignup = (row) => {
  ElMessageBox.confirm(`确定移除【${row.customerName}】的活动报名记录吗？`, '移除确认', { confirmButtonText: '确定移除', cancelButtonText: '取消', type: 'warning' }).then(async () => {
    try {
      await del(`/reception/signups/${row.id}`)
      ElMessage.success('报名记录已移除')
      loadSignups()
      loadActivities()
    } catch (e) { /* ignore */ }
  }).catch(() => {})
}

const onTabChange = (name) => {
  if (name === 'customers') loadCustomers()
  else if (name === 'visits') loadVisits()
  else if (name === 'tickets') loadTickets()
  else if (name === 'requests') loadRequests()
  else if (name === 'activities') loadActivities()
}

onMounted(() => { loadCustomerOptions(); loadCustomers() })
</script>

<style scoped>
.workbench-banner { display: flex; justify-content: space-between; align-items: center; }
.banner-title { font-size: 18px; font-weight: 700; color: #1d2b3a; }
.banner-sub { margin-top: 5px; color: #909399; font-size: 13px; }
</style>
