<template>
  <div v-loading="loading">
    <el-tabs v-model="tab" @tab-change="onTab">
      <!-- 居住状态与保留床位 -->
      <el-tab-pane label="居住状态与保留床位" name="stays">
        <div class="search-bar">
          <el-input v-model.trim="stayQuery.customerName" placeholder="客户姓名" clearable @keyup.enter="loadStays" />
          <el-select v-model="stayQuery.stayStatus" placeholder="全部居住状态" clearable style="width: 150px" @change="loadStays">
            <el-option v-for="(v, k) in stayStatusMap" :key="k" :label="v" :value="k" />
          </el-select>
          <el-button type="primary" :icon="Search" @click="loadStays">查询</el-button>
          <div style="flex: 1"></div>
          <span class="muted">居住状态与床位、合同、外出/住院、保留床位联动管理</span>
        </div>
        <el-table :data="stays" stripe border size="small" max-height="320">
          <el-table-column prop="customerName" label="客户" width="95" />
          <el-table-column prop="roomNo" label="房间号" width="75" align="center" />
          <el-table-column prop="bedNo" label="床位号" width="85" align="center" />
          <el-table-column label="居住状态" width="95" align="center"><template #default="{ row }"><el-tag :type="stayStatusTag(row.stayStatus)" size="small">{{ stayStatusMap[row.stayStatus] || row.stayStatus }}</el-tag></template></el-table-column>
          <el-table-column label="居住类型" width="95" align="center"><template #default="{ row }">{{ stayTypeMap[row.stayType] || row.stayType }}</template></el-table-column>
          <el-table-column prop="isolationType" label="隔离状态" width="105" align="center"><template #default="{ row }"><el-tag v-if="row.isolationType" type="danger" effect="plain" size="small">{{ isoShort(row.isolationType) }}</el-tag><span v-else class="muted">无</span></template></el-table-column>
          <el-table-column prop="levelName" label="护理级别" width="85" align="center" />
          <el-table-column prop="userName" label="健康管家" width="85" align="center" />
          <el-table-column prop="expirationDate" label="合同到期" width="105" align="center" />
          <el-table-column label="操作" width="80" align="center" fixed="right"><template #default="{ row }"><el-button link type="primary" @click="openStayEdit(row)">编辑</el-button></template></el-table-column>
          <template #empty><el-empty description="暂无客户" :image-size="60" /></template>
        </el-table>

        <div class="toolbar" style="margin-top:18px"><div class="section-title">保留床位 / 短住 / 喘息 / 预约</div><el-button type="primary" size="small" :icon="Plus" @click="openHoldAdd">新增保留/短住</el-button></div>
        <el-table :data="holds" stripe border size="small" max-height="260">
          <el-table-column prop="customerName" label="客户" width="95" />
          <el-table-column prop="bedNo" label="床位号" width="90" align="center" />
          <el-table-column prop="holdType" label="类型" width="95" align="center" />
          <el-table-column prop="startDate" label="开始日期" width="105" align="center" />
          <el-table-column prop="endDate" label="截止日期" width="105" align="center" />
          <el-table-column label="费用" width="90" align="right"><template #default="{ row }">¥{{ Number(row.fee || 0).toFixed(2) }}</template></el-table-column>
          <el-table-column label="状态" width="85" align="center"><template #default="{ row }"><el-tag :type="row.status === '生效中' ? 'success' : row.status === '已到期' ? 'danger' : 'info'" size="small">{{ row.status }}</el-tag></template></el-table-column>
          <el-table-column prop="remark" label="备注" min-width="120" show-overflow-tooltip />
          <el-table-column label="操作" width="80" align="center"><template #default="{ row }"><el-button v-if="row.status === '生效中'" link type="danger" @click="releaseHold(row)">释放</el-button></template></el-table-column>
          <template #empty><el-empty description="暂无保留床位记录" :image-size="60" /></template>
        </el-table>
      </el-tab-pane>

      <!-- 合同与价目 -->
      <el-tab-pane label="合同与价目" name="contracts">
        <div class="search-bar">
          <el-input v-model.trim="contractQuery.customerName" placeholder="客户姓名" clearable @keyup.enter="loadContracts" />
          <el-select v-model="contractQuery.status" placeholder="全部状态" clearable style="width: 130px" @change="loadContracts">
            <el-option v-for="s in ['生效中','已到期','已终止']" :key="s" :label="s" :value="s" />
          </el-select>
          <el-button type="primary" :icon="Search" @click="loadContracts">查询</el-button>
          <div style="flex: 1"></div>
          <el-button type="primary" :icon="Plus" @click="openContractAdd">新增/续签合同</el-button>
        </div>
        <el-table :data="contracts" stripe border size="small" max-height="280">
          <el-table-column prop="customerName" label="客户" width="95" />
          <el-table-column prop="contractNo" label="合同编号" width="135" />
          <el-table-column prop="startDate" label="开始日期" width="105" align="center" />
          <el-table-column prop="endDate" label="到期日期" width="105" align="center" />
          <el-table-column label="剩余天数" width="85" align="center"><template #default="{ row }"><span :class="row.daysLeft <= 30 ? 'num-danger' : ''">{{ row.daysLeft }}</span></template></el-table-column>
          <el-table-column label="月费" width="100" align="right"><template #default="{ row }">¥{{ Number(row.monthlyFee || 0).toFixed(2) }}</template></el-table-column>
          <el-table-column label="押金" width="100" align="right"><template #default="{ row }">¥{{ Number(row.deposit || 0).toFixed(2) }}</template></el-table-column>
          <el-table-column label="状态" width="85" align="center"><template #default="{ row }"><el-tag :type="row.status === '生效中' ? 'success' : row.status === '已到期' ? 'danger' : 'info'" size="small">{{ row.status }}</el-tag></template></el-table-column>
          <el-table-column label="操作" width="90" align="center"><template #default="{ row }"><el-button link type="primary" @click="openRenew(row)">续签</el-button></template></el-table-column>
          <template #empty><el-empty description="暂无合同" :image-size="60" /></template>
        </el-table>
        <div class="toolbar" style="margin-top:18px"><div class="section-title">房型价目规则与按日折算</div><el-button type="primary" size="small" :icon="Plus" @click="openPriceAdd">新增价目</el-button></div>
        <el-table :data="priceRules" stripe border size="small" max-height="220">
          <el-table-column prop="roomType" label="房间类型" width="120" />
          <el-table-column label="日费" width="100" align="right"><template #default="{ row }">¥{{ Number(row.dailyRate).toFixed(2) }}</template></el-table-column>
          <el-table-column label="月费" width="110" align="right"><template #default="{ row }">¥{{ Number(row.monthlyRate).toFixed(2) }}</template></el-table-column>
          <el-table-column label="押金" width="105" align="right"><template #default="{ row }">¥{{ Number(row.deposit).toFixed(2) }}</template></el-table-column>
          <el-table-column prop="effectiveDate" label="生效日期" width="105" align="center" />
          <el-table-column prop="status" label="状态" width="75" align="center" />
          <el-table-column prop="remark" label="备注" min-width="130" />
          <el-table-column label="操作" width="75" align="center"><template #default="{ row }"><el-button link type="primary" @click="openPriceEdit(row)">编辑</el-button></template></el-table-column>
        </el-table>
        <div class="quote-row">
          <span class="section-title" style="margin:0">按天费用试算</span>
          <el-select v-model="quoteForm.roomType" placeholder="选择房型" style="width: 150px" @change="onQuoteRoom">
            <el-option v-for="p in priceRules" :key="p.id" :label="p.roomType + '（日费¥' + p.dailyRate + '）'" :value="p.roomType" />
          </el-select>
          <el-date-picker v-model="quoteForm.startDate" type="date" value-format="YYYY-MM-DD" placeholder="开始日期" style="width: 140px" />
          <el-date-picker v-model="quoteForm.endDate" type="date" value-format="YYYY-MM-DD" placeholder="结束日期" style="width: 140px" />
          <el-button type="primary" @click="doQuote">试算</el-button>
          <span v-if="quoteResult" class="quote-result">共 {{ quoteResult.days }} 天，日费 ¥{{ quoteResult.dailyRate }}，合计 <b>¥{{ Number(quoteResult.amount).toFixed(2) }}</b></span>
        </div>
      </el-tab-pane>

      <!-- 家属授权与知情同意 -->
      <el-tab-pane label="家属授权与知情同意" name="family">
        <div class="search-bar">
          <el-select v-model="contactQuery.customerId" placeholder="全部客户" clearable filterable style="width: 200px" @change="loadContacts">
            <el-option v-for="s in allStays" :key="s.customerId" :label="s.customerName + '（' + s.roomNo + '）'" :value="s.customerId" />
          </el-select>
          <el-button type="primary" :icon="Search" @click="loadContacts">查询</el-button>
          <div style="flex: 1"></div>
          <el-button type="primary" :icon="Plus" @click="contactVisible = true">绑定家属账号</el-button>
        </div>
        <el-table :data="contacts" stripe border size="small" max-height="260">
          <el-table-column prop="customerName" label="客户" width="95" />
          <el-table-column prop="nickname" label="家属姓名" width="95" />
          <el-table-column prop="username" label="账号" width="110" />
          <el-table-column prop="phoneNumber" label="联系电话" width="125" />
          <el-table-column prop="relation" label="关系" width="75" align="center" />
          <el-table-column label="授权接送" width="85" align="center"><template #default="{ row }"><el-tag :type="row.authorizedPickup === 1 ? 'success' : 'info'" size="small">{{ row.authorizedPickup === 1 ? '是' : '否' }}</el-tag></template></el-table-column>
          <el-table-column label="紧急联系人" width="90" align="center"><template #default="{ row }">{{ row.isEmergencyContact === 1 ? '是' : '否' }}</template></el-table-column>
          <el-table-column prop="priority" label="优先级" width="70" align="center" />
          <el-table-column label="操作" width="80" align="center"><template #default="{ row }"><el-button link type="primary" @click="openContactEdit(row)">编辑</el-button></template></el-table-column>
          <template #empty><el-empty description="暂无家属绑定" :image-size="60" /></template>
        </el-table>

        <div class="toolbar" style="margin-top:18px">
          <div class="section-title">知情同意书</div>
          <div style="display:flex;gap:8px;align-items:center">
            <el-select v-model="consentQuery.status" placeholder="全部状态" clearable size="small" style="width:120px" @change="loadConsents"><el-option label="待签署" value="待签署" /><el-option label="已签署" value="已签署" /><el-option label="已作废" value="已作废" /></el-select>
            <el-button type="primary" size="small" :icon="Plus" @click="openConsentAdd">新建知情同意</el-button>
          </div>
        </div>
        <el-table :data="consents" stripe border size="small" max-height="260">
          <el-table-column prop="customerName" label="客户" width="95" />
          <el-table-column prop="consentType" label="类型" width="110" align="center" />
          <el-table-column prop="title" label="标题" min-width="150" />
          <el-table-column prop="signedBy" label="签署人" width="90"><template #default="{ row }">{{ row.signedBy || '-' }}</template></el-table-column>
          <el-table-column prop="relation" label="关系" width="70" align="center"><template #default="{ row }">{{ row.relation || '-' }}</template></el-table-column>
          <el-table-column prop="signTime" label="签署时间" width="150" align="center"><template #default="{ row }">{{ row.signTime || '-' }}</template></el-table-column>
          <el-table-column label="状态" width="80" align="center"><template #default="{ row }"><el-tag :type="row.status === '已签署' ? 'success' : row.status === '已作废' ? 'info' : 'warning'" size="small">{{ row.status }}</el-tag></template></el-table-column>
          <el-table-column label="签署文件" width="90" align="center"><template #default="{ row }"><a v-if="row.fileUrl" :href="row.fileUrl" target="_blank" rel="noopener" style="color:#409eff">查看附件</a><span v-else>-</span></template></el-table-column>
          <el-table-column label="操作" width="80" align="center"><template #default="{ row }"><el-button link type="primary" @click="openConsentEdit(row)">编辑</el-button></template></el-table-column>
          <template #empty><el-empty description="暂无知情同意书" :image-size="60" /></template>
        </el-table>
      </el-tab-pane>

      <!-- 探视限制与通知 -->
      <el-tab-pane label="探视限制与通知" name="visit">
        <div class="search-bar">
          <el-select v-model="restrictionCustomerId" placeholder="全部客户" clearable filterable style="width: 200px" @change="loadRestrictions">
            <el-option v-for="s in allStays" :key="s.customerId" :label="s.customerName + '（' + s.roomNo + '）'" :value="s.customerId" />
          </el-select>
          <el-button type="primary" :icon="Search" @click="loadRestrictions">查询</el-button>
          <div style="flex: 1"></div>
          <el-button type="primary" :icon="Plus" @click="restrictionVisible = true">设置探视限制</el-button>
        </div>
        <el-table :data="restrictions" stripe border size="small" max-height="240">
          <el-table-column prop="customerName" label="客户" width="100" />
          <el-table-column prop="restrictionType" label="限制类型" width="110" align="center" />
          <el-table-column prop="reason" label="原因" min-width="180" show-overflow-tooltip />
          <el-table-column prop="startDate" label="开始日期" width="105" align="center" />
          <el-table-column prop="endDate" label="结束日期" width="105" align="center"><template #default="{ row }">{{ row.endDate || '长期' }}</template></el-table-column>
          <el-table-column label="状态" width="85" align="center"><template #default="{ row }"><el-tag :type="row.status === '生效中' ? 'danger' : 'info'" size="small">{{ row.status }}</el-tag></template></el-table-column>
          <el-table-column label="操作" width="80" align="center"><template #default="{ row }"><el-button v-if="row.status === '生效中'" link type="primary" @click="releaseRestriction(row)">解除</el-button></template></el-table-column>
          <template #empty><el-empty description="暂无探视限制（生效期间前台无法预约探视）" :image-size="60" /></template>
        </el-table>
        <div class="toolbar" style="margin-top:18px"><div class="section-title">家属端通知记录</div><el-button size="small" :icon="Refresh" @click="loadNotifications">刷新</el-button></div>
        <el-table :data="notifications" stripe border size="small" max-height="260">
          <el-table-column prop="customerName" label="客户" width="95"><template #default="{ row }">{{ row.customerName || '-' }}</template></el-table-column>
          <el-table-column prop="notifyType" label="类型" width="95" align="center" />
          <el-table-column prop="title" label="标题" width="150" />
          <el-table-column prop="content" label="内容" min-width="250" show-overflow-tooltip />
          <el-table-column prop="createTime" label="发送时间" width="155" align="center" />
          <template #empty><el-empty description="暂无通知记录" :image-size="60" /></template>
        </el-table>
      </el-tab-pane>

      <!-- 投诉回访 -->
      <el-tab-pane label="投诉与满意度回访" name="tickets">
        <div class="search-bar">
          <el-input v-model.trim="ticketQuery.customerName" placeholder="客户姓名" clearable @keyup.enter="loadTickets" />
          <el-select v-model="ticketQuery.status" placeholder="全部状态" clearable style="width: 130px" @change="loadTickets">
            <el-option v-for="s in ['待处理','处理中','已完成','已关闭']" :key="s" :label="s" :value="s" />
          </el-select>
          <el-button type="primary" :icon="Search" @click="loadTickets">查询</el-button>
        </div>
        <el-table :data="tickets" stripe border size="small">
          <el-table-column prop="customerName" label="客户" width="90"><template #default="{ row }">{{ row.customerName || '-' }}</template></el-table-column>
          <el-table-column prop="type" label="类型" width="70" align="center" />
          <el-table-column prop="title" label="标题" min-width="130" show-overflow-tooltip />
          <el-table-column prop="priority" label="优先级" width="75" align="center" />
          <el-table-column prop="status" label="状态" width="80" align="center" />
          <el-table-column prop="source" label="来源" width="75" align="center" />
          <el-table-column prop="handleResult" label="处理结果" min-width="130" show-overflow-tooltip />
          <el-table-column label="满意度" width="80" align="center"><template #default="{ row }">{{ row.satisfaction ? row.satisfaction + ' 分' : '-' }}</template></el-table-column>
          <el-table-column prop="followUpResult" label="回访结果" min-width="130" show-overflow-tooltip><template #default="{ row }">{{ row.followUpResult || '-' }}</template></el-table-column>
          <el-table-column prop="followUpBy" label="回访人" width="85" align="center"><template #default="{ row }">{{ row.followUpBy || '-' }}</template></el-table-column>
          <el-table-column label="操作" width="85" align="center" fixed="right"><template #default="{ row }"><el-button link type="primary" @click="openFollowUp(row)">回访</el-button></template></el-table-column>
          <template #empty><el-empty description="暂无服务工单" :image-size="60" /></template>
        </el-table>
      </el-tab-pane>
    </el-tabs>

    <!-- 居住状态编辑 -->
    <el-dialog v-model="stayVisible" title="编辑居住状态/类型" width="480px" destroy-on-close>
      <el-form label-width="105px">
        <el-form-item label="客户"><span>{{ stayForm.customerName }}</span></el-form-item>
        <el-form-item label="居住状态"><el-select v-model="stayForm.stayStatus" style="width:100%"><el-option v-for="(v, k) in stayStatusMap" :key="k" :label="v" :value="k" /></el-select></el-form-item>
        <el-form-item label="居住类型"><el-select v-model="stayForm.stayType" style="width:100%"><el-option v-for="(v, k) in stayTypeMap" :key="k" :label="v" :value="k" /></el-select></el-form-item>
        <el-form-item label="入住来源"><el-input v-model.trim="stayForm.admissionSource" maxlength="50" /></el-form-item>
        <el-form-item label="护理级别"><el-select v-model="stayForm.levelId" clearable style="width:100%"><el-option v-for="l in levels" :key="l.id" :label="l.levelName" :value="l.id" /></el-select></el-form-item>
        <el-form-item label="健康管家"><el-select v-model="stayForm.userId" clearable style="width:100%"><el-option v-for="u in staff" :key="u.id" :label="u.nickname" :value="u.id" /></el-select></el-form-item>
      </el-form>
      <template #footer><div class="dialog-footer"><el-button @click="stayVisible = false">取消</el-button><el-button type="primary" :loading="saving" @click="submitStay">保存</el-button></div></template>
    </el-dialog>
    <!-- 保留床位 -->
    <el-dialog v-model="holdVisible" title="新增保留床位/短住/喘息" width="500px" destroy-on-close>
      <el-form label-width="95px">
        <el-form-item label="客户" required><el-select v-model="holdForm.customerId" filterable style="width:100%"><el-option v-for="s in allStays" :key="s.customerId" :label="s.customerName + '（' + s.roomNo + '）'" :value="s.customerId" /></el-select></el-form-item>
        <el-form-item label="类型"><el-select v-model="holdForm.holdType" style="width:100%"><el-option v-for="t in ['保留床位','短住','喘息服务','预约']" :key="t" :label="t" :value="t" /></el-select></el-form-item>
        <el-form-item label="开始日期"><el-date-picker v-model="holdForm.startDate" type="date" value-format="YYYY-MM-DD" style="width:100%" /></el-form-item>
        <el-form-item label="截止日期" required><el-date-picker v-model="holdForm.endDate" type="date" value-format="YYYY-MM-DD" style="width:100%" /></el-form-item>
        <el-form-item label="费用"><el-input-number v-model="holdForm.fee" :min="0" :precision="2" style="width:100%" /></el-form-item>
        <el-form-item label="备注"><el-input v-model.trim="holdForm.remark" maxlength="255" /></el-form-item>
      </el-form>
      <template #footer><div class="dialog-footer"><el-button @click="holdVisible = false">取消</el-button><el-button type="primary" :loading="saving" @click="submitHold">保存</el-button></div></template>
    </el-dialog>
    <!-- 合同 -->
    <el-dialog v-model="contractVisible" title="新增合同" width="520px" destroy-on-close>
      <el-form label-width="95px">
        <el-form-item label="客户" required><el-select v-model="contractForm.customerId" filterable style="width:100%"><el-option v-for="s in allStays" :key="s.customerId" :label="s.customerName + '（' + s.roomNo + '）'" :value="s.customerId" /></el-select></el-form-item>
        <el-form-item label="合同编号"><el-input v-model.trim="contractForm.contractNo" maxlength="50" placeholder="留空自动生成" /></el-form-item>
        <el-form-item label="开始日期" required><el-date-picker v-model="contractForm.startDate" type="date" value-format="YYYY-MM-DD" style="width:100%" /></el-form-item>
        <el-form-item label="到期日期" required><el-date-picker v-model="contractForm.endDate" type="date" value-format="YYYY-MM-DD" style="width:100%" /></el-form-item>
        <el-form-item label="月费"><el-input-number v-model="contractForm.monthlyFee" :min="0" :precision="2" :step="100" style="width:100%" /></el-form-item>
        <el-form-item label="押金"><el-input-number v-model="contractForm.deposit" :min="0" :precision="2" :step="100" style="width:100%" /></el-form-item>
        <el-form-item label="备注"><el-input v-model.trim="contractForm.remark" maxlength="255" /></el-form-item>
      </el-form>
      <template #footer><div class="dialog-footer"><el-button @click="contractVisible = false">取消</el-button><el-button type="primary" :loading="saving" @click="submitContract">保存</el-button></div></template>
    </el-dialog>
    <el-dialog v-model="renewVisible" title="合同续签" width="440px" destroy-on-close>
      <el-form label-width="95px">
        <el-form-item label="客户"><span>{{ renewRow.customerName }}（当前到期 {{ renewRow.endDate }}）</span></el-form-item>
        <el-form-item label="续签到期日" required><el-date-picker v-model="renewForm.endDate" type="date" value-format="YYYY-MM-DD" style="width:100%" /></el-form-item>
        <el-form-item label="月费"><el-input-number v-model="renewForm.monthlyFee" :min="0" :precision="2" style="width:100%" /></el-form-item>
      </el-form>
      <template #footer><div class="dialog-footer"><el-button @click="renewVisible = false">取消</el-button><el-button type="primary" :loading="saving" @click="submitRenew">确认续签</el-button></div></template>
    </el-dialog>
    <!-- 价目 -->
    <el-dialog v-model="priceVisible" :title="priceForm.id ? '编辑价目' : '新增价目'" width="480px" destroy-on-close>
      <el-form label-width="95px">
        <el-form-item label="房间类型" required><el-select v-model="priceForm.roomType" filterable allow-create style="width:100%"><el-option v-for="t in ['单人间','双人间','隔离单间','负压隔离房','认知症照护间','临终关怀间']" :key="t" :label="t" :value="t" /></el-select></el-form-item>
        <el-form-item label="日费"><el-input-number v-model="priceForm.dailyRate" :min="0" :precision="2" style="width:100%" /></el-form-item>
        <el-form-item label="月费"><el-input-number v-model="priceForm.monthlyRate" :min="0" :precision="2" style="width:100%" /></el-form-item>
        <el-form-item label="押金"><el-input-number v-model="priceForm.deposit" :min="0" :precision="2" style="width:100%" /></el-form-item>
        <el-form-item label="生效日期"><el-date-picker v-model="priceForm.effectiveDate" type="date" value-format="YYYY-MM-DD" style="width:100%" /></el-form-item>
        <el-form-item label="状态"><el-radio-group v-model="priceForm.status"><el-radio value="启用">启用</el-radio><el-radio value="停用">停用</el-radio></el-radio-group></el-form-item>
        <el-form-item label="备注"><el-input v-model.trim="priceForm.remark" maxlength="255" /></el-form-item>
      </el-form>
      <template #footer><div class="dialog-footer"><el-button @click="priceVisible = false">取消</el-button><el-button type="primary" :loading="saving" @click="submitPrice">保存</el-button></div></template>
    </el-dialog>
    <!-- 家属联系人 -->
    <el-dialog v-model="contactVisible" title="绑定家属账号" width="470px" destroy-on-close>
      <el-form label-width="105px">
        <el-form-item label="客户" required><el-select v-model="contactForm.customerId" filterable style="width:100%"><el-option v-for="s in allStays" :key="s.customerId" :label="s.customerName + '（' + s.roomNo + '）'" :value="s.customerId" /></el-select></el-form-item>
        <el-form-item label="家属登录账号" required><el-input v-model.trim="contactForm.username" maxlength="50" placeholder="如 family_sun（需先创建家属角色账号）" /></el-form-item>
        <el-form-item label="关系"><el-input v-model.trim="contactForm.relation" maxlength="30" placeholder="如 女儿、儿子" /></el-form-item>
        <el-form-item label="授权接送"><el-switch v-model="contactForm.authorizedPickup" /></el-form-item>
        <el-form-item label="紧急联系人"><el-switch v-model="contactForm.isEmergencyContact" /></el-form-item>
        <el-form-item label="优先级"><el-input-number v-model="contactForm.priority" :min="1" :max="9" /></el-form-item>
      </el-form>
      <template #footer><div class="dialog-footer"><el-button @click="contactVisible = false">取消</el-button><el-button type="primary" :loading="saving" @click="submitContact">保存</el-button></div></template>
    </el-dialog>
    <el-dialog v-model="contactEditVisible" title="编辑家属授权" width="430px" destroy-on-close>
      <el-form label-width="105px">
        <el-form-item label="家属"><span>{{ contactEditRow.nickname }}（{{ contactEditRow.customerName }}）</span></el-form-item>
        <el-form-item label="关系"><el-input v-model.trim="contactEditForm.relation" maxlength="30" /></el-form-item>
        <el-form-item label="授权接送"><el-switch v-model="contactEditForm.authorizedPickup" /></el-form-item>
        <el-form-item label="紧急联系人"><el-switch v-model="contactEditForm.isEmergencyContact" /></el-form-item>
        <el-form-item label="优先级"><el-input-number v-model="contactEditForm.priority" :min="1" :max="9" /></el-form-item>
      </el-form>
      <template #footer><div class="dialog-footer"><el-button @click="contactEditVisible = false">取消</el-button><el-button type="primary" :loading="saving" @click="submitContactEdit">保存</el-button></div></template>
    </el-dialog>
    <!-- 知情同意 -->
    <el-dialog v-model="consentVisible" :title="consentForm.id ? '编辑知情同意书' : '新建知情同意书'" width="560px" destroy-on-close>
      <el-form label-width="105px">
        <el-form-item label="客户" required><el-select v-model="consentForm.customerId" filterable style="width:100%"><el-option v-for="s in allStays" :key="s.customerId" :label="s.customerName + '（' + s.roomNo + '）'" :value="s.customerId" /></el-select></el-form-item>
        <el-form-item label="同意类型" required><el-select v-model="consentForm.consentType" filterable allow-create default-first-option style="width:100%"><el-option v-for="t in ['入住知情同意','特殊治疗','约束使用','转院/外出就医','抢救','病危通知','照片使用','其他']" :key="t" :label="t" :value="t" /></el-select></el-form-item>
        <el-form-item label="标题" required><el-input v-model.trim="consentForm.title" maxlength="150" /></el-form-item>
        <el-form-item label="内容"><el-input v-model.trim="consentForm.content" type="textarea" :rows="3" maxlength="1000" /></el-form-item>
        <el-form-item label="状态"><el-radio-group v-model="consentForm.status"><el-radio value="待签署">待签署</el-radio><el-radio value="已签署">已签署</el-radio><el-radio value="已作废">已作废</el-radio></el-radio-group></el-form-item>
        <el-form-item label="签署人"><el-input v-model.trim="consentForm.signedBy" maxlength="50" /></el-form-item>
        <el-form-item label="与老人关系"><el-input v-model.trim="consentForm.relation" maxlength="30" /></el-form-item>
        <el-form-item label="签署文件">
          <div style="display:flex;gap:10px;align-items:center;flex-wrap:wrap">
            <el-upload :show-file-list="false" :http-request="uploadConsentFile" accept=".pdf,.jpg,.jpeg,.png,.doc,.docx" :disabled="uploading">
              <el-button size="small" :loading="uploading">上传签署文件</el-button>
            </el-upload>
            <a v-if="consentForm.fileUrl" :href="consentForm.fileUrl" target="_blank" rel="noopener" style="color:#409eff">已上传：查看附件</a>
            <span v-else class="form-tip">状态为“已签署”时必须上传签署文件（pdf/jpg/png/doc/docx，≤10MB）</span>
          </div>
        </el-form-item>
      </el-form>
      <template #footer><div class="dialog-footer"><el-button @click="consentVisible = false">取消</el-button><el-button type="primary" :loading="saving" @click="submitConsent">保存</el-button></div></template>
    </el-dialog>
    <!-- 探视限制 -->
    <el-dialog v-model="restrictionVisible" title="设置探视限制 / 隔离期间探视管控" width="480px" destroy-on-close>
      <el-form label-width="105px">
        <el-form-item label="客户" required><el-select v-model="restrictionForm.customerId" filterable style="width:100%"><el-option v-for="s in allStays" :key="s.customerId" :label="s.customerName + '（' + s.roomNo + '）'" :value="s.customerId" /></el-select></el-form-item>
        <el-form-item label="限制类型"><el-radio-group v-model="restrictionForm.restrictionType"><el-radio value="探视限制">探视限制</el-radio><el-radio value="隔离管控">隔离管控</el-radio><el-radio value="家属要求">家属要求</el-radio></el-radio-group></el-form-item>
        <el-form-item label="原因" required><el-input v-model.trim="restrictionForm.reason" type="textarea" :rows="2" maxlength="255" /></el-form-item>
        <el-form-item label="结束日期"><el-date-picker v-model="restrictionForm.endDate" type="date" value-format="YYYY-MM-DD" style="width:100%" placeholder="留空表示长期" /></el-form-item>
      </el-form>
      <template #footer><div class="dialog-footer"><el-button @click="restrictionVisible = false">取消</el-button><el-button type="primary" :loading="saving" @click="submitRestriction">保存</el-button></div></template>
    </el-dialog>
    <!-- 回访 -->
    <el-dialog v-model="followVisible" title="投诉/工单满意度回访" width="450px" destroy-on-close>
      <el-form label-width="95px">
        <el-form-item label="工单"><span>{{ followRow.type }} - {{ followRow.title }}</span></el-form-item>
        <el-form-item label="满意度" required><el-rate v-model="followForm.satisfaction" show-score /></el-form-item>
        <el-form-item label="回访结果"><el-input v-model.trim="followForm.followUpResult" type="textarea" :rows="3" maxlength="500" /></el-form-item>
      </el-form>
      <template #footer><div class="dialog-footer"><el-button @click="followVisible = false">取消</el-button><el-button type="primary" :loading="saving" @click="submitFollowUp">保存回访</el-button></div></template>
    </el-dialog>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Search, Plus, Refresh } from '@element-plus/icons-vue'
import request, { get, post, put } from '../../api/request'
import { cleanParams, todayStr } from '../../utils/format'

const loading = ref(false); const saving = ref(false)
const tab = ref('stays')
const stayStatusMap = { IN_RESIDENCE: '在住', OUT: '外出', HOSPITAL: '住院/转院', DISCHARGED: '已退住', DEAD: '已故', TRIAL: '试住', RUN_AWAY: '擅自离院', OVERDUE: '逾期未归' }
const stayTypeMap = { LONG_TERM: '长期住养', SHORT_TERM: '短期托养', RESPITE: '喘息服务', TRIAL: '试住', TEMP: '临时应急' }
const isoShort = (t) => ({ AIRBORNE: '空气隔离', DROPLET: '飞沫隔离', CONTACT: '接触隔离', PROTECTIVE: '保护性隔离', MDRO: '耐药菌', FEVER: '发热待评估' }[t] || t)
const stayStatusTag = (s) => ({ IN_RESIDENCE: 'success', OUT: 'warning', HOSPITAL: 'warning', DISCHARGED: 'info', DEAD: 'info', TRIAL: 'primary', RUN_AWAY: 'danger', OVERDUE: 'danger' }[s] || 'info')

const stays = ref([]); const allStays = ref([]); const levels = ref([]); const staff = ref([])
const stayQuery = reactive({ customerName: '', stayStatus: '' })
const loadStays = async () => {
  try {
    const [list, all] = await Promise.all([get('/ops/stays', cleanParams(stayQuery)), get('/ops/stays')])
    stays.value = list; allStays.value = all
  } catch (e) { /* ignore */ }
}
const holds = ref([])
const loadHolds = async () => { try { holds.value = await get('/ops/holds') } catch (e) { /* ignore */ } }
const stayVisible = ref(false); const stayForm = reactive({})
const openStayEdit = (row) => { Object.assign(stayForm, { customerId: row.customerId, customerName: row.customerName, stayStatus: row.stayStatus, stayType: row.stayType, admissionSource: row.admissionSource || '', levelId: null, userId: null }); stayVisible.value = true }
const submitStay = async () => {
  saving.value = true
  try { await put(`/ops/stays/${stayForm.customerId}`, { stayStatus: stayForm.stayStatus, stayType: stayForm.stayType, admissionSource: stayForm.admissionSource, levelId: stayForm.levelId, userId: stayForm.userId }); ElMessage.success('居住状态已更新'); stayVisible.value = false; loadStays() } catch (e) { /* ignore */ } finally { saving.value = false }
}
const holdVisible = ref(false); const holdForm = reactive({ customerId: null, holdType: '保留床位', startDate: todayStr(), endDate: '', fee: 0, remark: '' })
const openHoldAdd = () => { Object.assign(holdForm, { customerId: null, holdType: '保留床位', startDate: todayStr(), endDate: '', fee: 0, remark: '' }); holdVisible.value = true }
const submitHold = async () => {
  if (!holdForm.customerId || !holdForm.endDate) { ElMessage.warning('请选择客户和截止日期'); return }
  saving.value = true
  try { await post('/ops/holds', { ...holdForm }); ElMessage.success('保留/短住登记成功'); holdVisible.value = false; loadHolds(); loadStays() } catch (e) { /* ignore */ } finally { saving.value = false }
}
const releaseHold = (row) => { ElMessageBox.confirm(`确定释放【${row.customerName}】的${row.holdType}吗？`, '释放确认', { confirmButtonText: '确定释放', cancelButtonText: '取消', type: 'warning' }).then(async () => { try { await put(`/ops/holds/${row.id}/release`, {}); ElMessage.success('已释放'); loadHolds() } catch (e) { /* ignore */ } }).catch(() => {}) }

// 合同/价目
const contracts = ref([]); const contractQuery = reactive({ customerName: '', status: '' })
const loadContracts = async () => { try { contracts.value = await get('/ops/contracts', cleanParams(contractQuery)) } catch (e) { /* ignore */ } }
const contractVisible = ref(false); const contractForm = reactive({ customerId: null, contractNo: '', startDate: todayStr(), endDate: '', monthlyFee: 7800, deposit: 5000, remark: '' })
const openContractAdd = () => { Object.assign(contractForm, { customerId: null, contractNo: '', startDate: todayStr(), endDate: '', monthlyFee: 7800, deposit: 5000, remark: '' }); contractVisible.value = true }
const submitContract = async () => {
  if (!contractForm.customerId || !contractForm.endDate) { ElMessage.warning('请选择客户和到期日期'); return }
  saving.value = true
  try { await post('/ops/contracts', { ...contractForm }); ElMessage.success('合同保存成功'); contractVisible.value = false; loadContracts(); loadStays() } catch (e) { /* ignore */ } finally { saving.value = false }
}
const renewVisible = ref(false); const renewRow = ref({}); const renewForm = reactive({ endDate: '', monthlyFee: 0 })
const openRenew = (row) => { renewRow.value = row; Object.assign(renewForm, { endDate: '', monthlyFee: Number(row.monthlyFee || 0) }); renewVisible.value = true }
const submitRenew = async () => {
  if (!renewForm.endDate) { ElMessage.warning('请选择续签到期日'); return }
  saving.value = true
  try { await put(`/ops/contracts/${renewRow.value.id}/renew`, { ...renewForm }); ElMessage.success('合同续签成功'); renewVisible.value = false; loadContracts(); loadStays() } catch (e) { /* ignore */ } finally { saving.value = false }
}
const priceRules = ref([])
const loadPriceRules = async () => { try { priceRules.value = await get('/ops/price-rules') } catch (e) { /* ignore */ } }
const priceVisible = ref(false); const priceForm = reactive({ id: null, roomType: '单人间', dailyRate: 0, monthlyRate: 0, deposit: 0, effectiveDate: todayStr(), status: '启用', remark: '' })
const openPriceAdd = () => { Object.assign(priceForm, { id: null, roomType: '单人间', dailyRate: 0, monthlyRate: 0, deposit: 0, effectiveDate: todayStr(), status: '启用', remark: '' }); priceVisible.value = true }
const openPriceEdit = (row) => { Object.assign(priceForm, { id: row.id, roomType: row.roomType, dailyRate: Number(row.dailyRate), monthlyRate: Number(row.monthlyRate), deposit: Number(row.deposit), effectiveDate: row.effectiveDate || todayStr(), status: row.status, remark: row.remark || '' }); priceVisible.value = true }
const submitPrice = async () => {
  if (!priceForm.roomType) { ElMessage.warning('请选择房间类型'); return }
  saving.value = true
  try { await post('/ops/price-rules', { ...priceForm }); ElMessage.success('价目规则保存成功'); priceVisible.value = false; loadPriceRules() } catch (e) { /* ignore */ } finally { saving.value = false }
}
const quoteForm = reactive({ roomType: '', dailyRate: 0, monthlyRate: 0, startDate: todayStr(), endDate: todayStr() }); const quoteResult = ref(null)
const onQuoteRoom = (t) => { const p = priceRules.value.find((x) => x.roomType === t); if (p) { quoteForm.dailyRate = Number(p.dailyRate); quoteForm.monthlyRate = Number(p.monthlyRate) } }
const doQuote = async () => { try { quoteResult.value = await post('/ops/fee-quote', { ...quoteForm }) } catch (e) { /* ignore */ } }

// 家属/知情
const contacts = ref([]); const contactQuery = reactive({ customerId: '' })
const loadContacts = async () => { try { contacts.value = await get('/ops/family-contacts', cleanParams(contactQuery)) } catch (e) { /* ignore */ } }
const contactVisible = ref(false); const contactForm = reactive({ customerId: null, username: '', relation: '', authorizedPickup: false, isEmergencyContact: true, priority: 1 })
const submitContact = async () => {
  if (!contactForm.customerId || !contactForm.username) { ElMessage.warning('请选择客户并填写家属账号'); return }
  saving.value = true
  try { await post('/ops/family-contacts', { ...contactForm }); ElMessage.success('家属绑定成功'); contactVisible.value = false; loadContacts() } catch (e) { /* ignore */ } finally { saving.value = false }
}
const contactEditVisible = ref(false); const contactEditRow = ref({}); const contactEditForm = reactive({ relation: '', authorizedPickup: false, isEmergencyContact: true, priority: 1 })
const openContactEdit = (row) => { contactEditRow.value = row; Object.assign(contactEditForm, { relation: row.relation || '', authorizedPickup: row.authorizedPickup === 1, isEmergencyContact: row.isEmergencyContact === 1, priority: row.priority || 1 }); contactEditVisible.value = true }
const submitContactEdit = async () => {
  saving.value = true
  try { await put(`/ops/family-contacts/${contactEditRow.value.id}`, { ...contactEditForm }); ElMessage.success('家属授权已更新'); contactEditVisible.value = false; loadContacts() } catch (e) { /* ignore */ } finally { saving.value = false }
}
const consents = ref([]); const consentQuery = reactive({ status: '' })
const loadConsents = async () => { try { consents.value = await get('/ops/consents', cleanParams(consentQuery)) } catch (e) { /* ignore */ } }
const consentVisible = ref(false); const uploading = ref(false)
const consentForm = reactive({ id: null, customerId: null, consentType: '入住知情同意', title: '', content: '', status: '待签署', signedBy: '', relation: '', fileUrl: '' })
const openConsentAdd = () => { Object.assign(consentForm, { id: null, customerId: null, consentType: '入住知情同意', title: '', content: '', status: '待签署', signedBy: '', relation: '', fileUrl: '' }); consentVisible.value = true }
const openConsentEdit = (row) => { Object.assign(consentForm, { id: row.id, customerId: row.customerId, consentType: row.consentType, title: row.title, content: row.content || '', status: row.status, signedBy: row.signedBy || '', relation: row.relation || '', fileUrl: row.fileUrl || '' }); consentVisible.value = true }
// 上传签署文件：POST /api/ops/files（multipart）→ 返回 /uploads/xxx，保存时随同意书提交 fileUrl
const uploadConsentFile = async (opt) => {
  uploading.value = true
  try {
    const fd = new FormData()
    fd.append('file', opt.file)
    fd.append('bizType', 'CONSENT')
    const res = await request.post('/ops/files', fd)
    consentForm.fileUrl = res.data.url
    ElMessage.success('签署文件上传成功')
  } catch (e) { /* 错误提示由请求拦截器统一处理 */ } finally { uploading.value = false }
}
const submitConsent = async () => {
  if (!consentForm.customerId || !consentForm.title) { ElMessage.warning('请选择客户并填写标题'); return }
  if (consentForm.status === '已签署' && !consentForm.fileUrl) { ElMessage.warning('状态为“已签署”时必须先上传签署文件'); return }
  if (consentForm.status === '已签署' && !consentForm.signedBy) { ElMessage.warning('请填写签署人'); return }
  saving.value = true
  try { await post('/ops/consents', { ...consentForm }); ElMessage.success('知情同意书保存成功'); consentVisible.value = false; loadConsents() } catch (e) { /* ignore */ } finally { saving.value = false }
}

// 探视限制/通知
const restrictions = ref([]); const restrictionCustomerId = ref('')
const loadRestrictions = async () => { try { restrictions.value = await get('/ops/visit-restrictions', cleanParams({ customerId: restrictionCustomerId.value })) } catch (e) { /* ignore */ } }
const restrictionVisible = ref(false); const restrictionForm = reactive({ customerId: null, restrictionType: '探视限制', reason: '', endDate: '' })
const submitRestriction = async () => {
  if (!restrictionForm.customerId || !restrictionForm.reason) { ElMessage.warning('请选择客户并填写原因'); return }
  saving.value = true
  try { await post('/ops/visit-restrictions', { ...restrictionForm }); ElMessage.success('探视限制已设置'); restrictionVisible.value = false; loadRestrictions() } catch (e) { /* ignore */ } finally { saving.value = false }
}
const releaseRestriction = async (row) => { try { await put(`/ops/visit-restrictions/${row.id}/release`, {}); ElMessage.success('已解除'); loadRestrictions() } catch (e) { /* ignore */ } }
const notifications = ref([])
const loadNotifications = async () => { try { notifications.value = await get('/ops/notifications') } catch (e) { /* ignore */ } }

// 工单回访
const tickets = ref([]); const ticketQuery = reactive({ customerName: '', status: '' })
const loadTickets = async () => { try { tickets.value = await get('/ops/tickets', cleanParams(ticketQuery)) } catch (e) { /* ignore */ } }
const followVisible = ref(false); const followRow = ref({}); const followForm = reactive({ satisfaction: 5, followUpResult: '' })
const openFollowUp = (row) => { followRow.value = row; Object.assign(followForm, { satisfaction: row.satisfaction || 5, followUpResult: row.followUpResult || '' }); followVisible.value = true }
const submitFollowUp = async () => {
  saving.value = true
  try { await put(`/ops/tickets/${followRow.value.id}/followup`, { ...followForm }); ElMessage.success('回访记录已保存'); followVisible.value = false; loadTickets() } catch (e) { /* ignore */ } finally { saving.value = false }
}

const onTab = (name) => {
  if (name === 'stays') { loadStays(); loadHolds() }
  else if (name === 'contracts') { loadContracts(); loadPriceRules(); loadStays() }
  else if (name === 'family') { loadContacts(); loadConsents(); loadStays() }
  else if (name === 'visit') { loadRestrictions(); loadNotifications(); loadStays() }
  else if (name === 'tickets') loadTickets()
}
onMounted(async () => {
  loading.value = true
  try {
    const [lv, st] = await Promise.all([get('/ops/levels'), get('/ops/staff-options')])
    levels.value = lv; staff.value = st
    await loadStays(); await Promise.all([loadHolds(), loadContracts(), loadPriceRules(), loadContacts(), loadConsents(), loadRestrictions(), loadNotifications(), loadTickets()])
  } catch (e) { /* ignore */ } finally { loading.value = false }
})
</script>

<style scoped>
.toolbar { display: flex; justify-content: space-between; align-items: center; margin-bottom: 10px; }
.section-title { font-weight: 600; color: #1d2b3a; padding-left: 8px; border-left: 3px solid #409eff; line-height: 1.2; }
.num-danger { color: #f56c6c; font-weight: 700; }
.quote-row { display: flex; align-items: center; flex-wrap: wrap; gap: 10px; margin-top: 14px; padding: 10px 12px; background: #f4f9fb; border-radius: 8px; }
.quote-result { color: #303133; font-size: 13px; }
.quote-result b { color: #f56c6c; }
</style>
