<template>
  <div v-loading="loading">
    <el-tabs v-model="tab" @tab-change="onTab">
      <!-- 设备借还 -->
      <el-tab-pane label="设备借还与维保" name="devices">
        <div class="toolbar"><div class="section-title">辅助设备资产</div><el-button type="primary" size="small" :icon="Plus" @click="openDeviceAdd">新增设备</el-button></div>
        <el-table :data="devices" stripe border size="small" max-height="240">
          <el-table-column prop="name" label="设备名称" width="120" />
          <el-table-column prop="assetType" label="类型" width="85" align="center" />
          <el-table-column prop="assetCode" label="资产编号" width="100" />
          <el-table-column label="状态" width="80" align="center"><template #default="{ row }"><el-tag :type="row.status === '在库' ? 'success' : row.status === '借出' ? 'warning' : 'info'" size="small">{{ row.status }}</el-tag></template></el-table-column>
          <el-table-column prop="location" label="存放位置" width="110" />
          <el-table-column prop="remark" label="备注" min-width="150" show-overflow-tooltip />
          <el-table-column label="操作" width="80" align="center"><template #default="{ row }"><el-button link type="primary" @click="openDeviceEdit(row)">编辑</el-button></template></el-table-column>
          <template #empty><el-empty description="暂无设备" :image-size="60" /></template>
        </el-table>
        <div class="toolbar" style="margin-top:16px"><div class="section-title">借用记录</div><el-button type="primary" size="small" :icon="Plus" @click="openLoanAdd">设备借出</el-button></div>
        <el-table :data="loans" stripe border size="small" max-height="260">
          <el-table-column prop="deviceName" label="设备" width="115" />
          <el-table-column prop="customerName" label="借用老人" width="95"><template #default="{ row }">{{ row.customerName || '-' }}</template></el-table-column>
          <el-table-column prop="borrowerName" label="借用人" width="90" />
          <el-table-column prop="loanTime" label="借出时间" width="150" align="center" />
          <el-table-column prop="expectedReturnTime" label="预计归还" width="150" align="center" />
          <el-table-column prop="actualReturnTime" label="实际归还" width="150" align="center"><template #default="{ row }">{{ row.actualReturnTime || '-' }}</template></el-table-column>
          <el-table-column label="状态" width="120" align="center"><template #default="{ row }"><el-tag :type="row.status === '已归还' ? 'success' : row.overdue === 1 ? 'danger' : 'warning'" size="small">{{ row.status === '借出' && row.overdue === 1 ? '借用逾期' : row.status }}</el-tag></template></el-table-column>
          <el-table-column label="操作" width="80" align="center"><template #default="{ row }"><el-button v-if="row.status === '借出'" link type="primary" @click="returnLoan(row)">归还</el-button></template></el-table-column>
          <template #empty><el-empty description="暂无借用记录" :image-size="60" /></template>
        </el-table>
      </el-tab-pane>

      <!-- 个人物品 / 自带药 -->
      <el-tab-pane label="个人物品与自带药" name="personal">
        <div class="search-bar">
          <el-select v-model="personalCustomerId" placeholder="全部客户" clearable filterable style="width: 220px" @change="loadPersonal">
            <el-option v-for="s in stays" :key="s.customerId" :label="s.customerName + '（' + s.roomNo + '）'" :value="s.customerId" />
          </el-select>
          <el-button type="primary" :icon="Search" @click="loadPersonal">查询</el-button>
          <div style="flex: 1"></div>
          <el-button type="primary" :icon="Plus" @click="belongVisible = true">登记个人物品</el-button>
          <el-button type="warning" :icon="Plus" @click="medVisible = true">登记自带药</el-button>
        </div>
        <div class="section-title">个人物品登记 / 保管 / 归还</div>
        <el-table :data="belongings" stripe border size="small" max-height="240">
          <el-table-column prop="customerName" label="客户" width="95" />
          <el-table-column prop="itemName" label="物品名称" width="130" />
          <el-table-column prop="quantity" label="数量" width="65" align="center" />
          <el-table-column prop="keeper" label="保管人" width="85" />
          <el-table-column prop="storageLocation" label="存放位置" width="110" />
          <el-table-column label="状态" width="80" align="center"><template #default="{ row }"><el-tag :type="row.status === '在管' ? 'warning' : 'info'" size="small">{{ row.status }}</el-tag></template></el-table-column>
          <el-table-column prop="registerTime" label="登记时间" width="150" align="center" />
          <el-table-column label="操作" width="80" align="center"><template #default="{ row }"><el-button v-if="row.status === '在管'" link type="primary" @click="returnBelonging(row)">归还</el-button></template></el-table-column>
          <template #empty><el-empty description="暂无个人物品登记" :image-size="60" /></template>
        </el-table>
        <div class="section-title" style="margin-top:16px">个人自带药登记 / 保管 / 退回 / 销毁</div>
        <el-table :data="personalMeds" stripe border size="small" max-height="240">
          <el-table-column prop="customerName" label="客户" width="95" />
          <el-table-column prop="medicineName" label="药品名称" min-width="130" />
          <el-table-column prop="spec" label="规格" width="100" />
          <el-table-column prop="quantity" label="数量" width="65" align="center" />
          <el-table-column prop="expiryDate" label="有效期" width="100" align="center" />
          <el-table-column label="状态" width="85" align="center"><template #default="{ row }"><el-tag :type="row.status === '在管' ? 'warning' : 'info'" size="small">{{ row.status }}</el-tag><el-tag v-if="row.expired === 1" type="danger" size="small" style="margin-left:4px">已过期</el-tag></template></el-table-column>
          <el-table-column prop="keeper" label="保管人" width="85" />
          <el-table-column label="操作" width="140" align="center"><template #default="{ row }"><el-button v-if="row.status === '在管'" link type="primary" @click="updateMedStatus(row, '已退回')">退回</el-button><el-button v-if="row.status === '在管'" link type="danger" @click="updateMedStatus(row, '已销毁')">销毁</el-button></template></el-table-column>
          <template #empty><el-empty description="暂无自带药登记" :image-size="60" /></template>
        </el-table>
      </el-tab-pane>

      <!-- 应急预案与演练 -->
      <el-tab-pane label="应急预案与演练" name="plans">
        <div class="toolbar"><div class="section-title">应急预案库</div><el-button type="primary" size="small" :icon="Plus" @click="openPlanAdd">新增/编辑预案</el-button></div>
        <el-table :data="plans" stripe border size="small" max-height="280">
          <el-table-column prop="planType" label="预案类型" width="100" align="center" />
          <el-table-column prop="title" label="预案标题" width="150" />
          <el-table-column prop="content" label="预案内容" min-width="220" show-overflow-tooltip />
          <el-table-column prop="steps" label="处置步骤" min-width="220" show-overflow-tooltip />
          <el-table-column prop="contactTree" label="联系树" min-width="160" show-overflow-tooltip />
          <el-table-column prop="status" label="状态" width="70" align="center" />
          <el-table-column label="操作" width="80" align="center"><template #default="{ row }"><el-button link type="primary" @click="openPlanEdit(row)">编辑</el-button></template></el-table-column>
          <template #empty><el-empty description="暂无应急预案" :image-size="60" /></template>
        </el-table>
        <div class="toolbar" style="margin-top:16px"><div class="section-title">演练记录与问题整改</div><el-button type="primary" size="small" :icon="Plus" @click="openDrillAdd">登记演练</el-button></div>
        <el-table :data="drills" stripe border size="small" max-height="260">
          <el-table-column prop="drillDate" label="日期" width="105" align="center" />
          <el-table-column prop="planType" label="对应预案" width="100" align="center"><template #default="{ row }">{{ row.planType || '-' }}</template></el-table-column>
          <el-table-column prop="title" label="演练主题" min-width="150" />
          <el-table-column prop="participants" label="参与人员" min-width="130" show-overflow-tooltip />
          <el-table-column prop="issues" label="发现问题" min-width="170" show-overflow-tooltip />
          <el-table-column prop="rectification" label="整改措施" min-width="170" show-overflow-tooltip />
          <el-table-column prop="status" label="状态" width="80" align="center" />
          <el-table-column label="操作" width="80" align="center"><template #default="{ row }"><el-button link type="primary" @click="openDrillEdit(row)">编辑</el-button></template></el-table-column>
          <template #empty><el-empty description="暂无演练记录" :image-size="60" /></template>
        </el-table>
      </el-tab-pane>

      <!-- 应急物资与事件 -->
      <el-tab-pane label="应急物资与事件" name="supplies">
        <div class="toolbar"><div class="section-title">应急物资储备（库存不足/临期/过期自动预警）</div><el-button type="primary" size="small" :icon="Plus" @click="openSupplyAdd">新增物资</el-button></div>
        <el-table :data="supplies" stripe border size="small" max-height="260">
          <el-table-column prop="name" label="物资名称" width="120" />
          <el-table-column prop="category" label="类别" width="95" />
          <el-table-column prop="quantity" label="库存" width="70" align="center" />
          <el-table-column prop="unit" label="单位" width="60" align="center" />
          <el-table-column prop="minQuantity" label="最低储备" width="80" align="center" />
          <el-table-column prop="location" label="存放位置" width="100" />
          <el-table-column prop="expiryDate" label="有效期" width="100" align="center" />
          <el-table-column label="提醒" min-width="140"><template #default="{ row }"><el-tag v-if="row.lowStock === 1" type="danger" size="small" style="margin-right:4px">库存不足</el-tag><el-tag v-if="row.expired === 1" type="danger" size="small" style="margin-right:4px">已过期</el-tag><el-tag v-if="row.expiringSoon === 1" type="warning" size="small">近效期</el-tag></template></el-table-column>
          <el-table-column label="操作" width="80" align="center"><template #default="{ row }"><el-button link type="primary" @click="openSupplyEdit(row)">编辑</el-button></template></el-table-column>
          <template #empty><el-empty description="暂无应急物资" :image-size="60" /></template>
        </el-table>
        <div class="toolbar" style="margin-top:16px"><div class="section-title">突发事件处置</div><el-button type="danger" size="small" :icon="Warning" @click="eventVisible = true">上报应急事件</el-button></div>
        <el-table :data="events" stripe border size="small" max-height="240">
          <el-table-column prop="eventType" label="事件类型" width="100" />
          <el-table-column prop="title" label="标题" width="150" />
          <el-table-column prop="eventLevel" label="级别" width="70" align="center" />
          <el-table-column prop="location" label="地点" width="100" />
          <el-table-column prop="description" label="描述" min-width="190" show-overflow-tooltip />
          <el-table-column prop="commander" label="指挥人" width="85" />
          <el-table-column label="状态" width="85" align="center"><template #default="{ row }"><el-tag :type="row.status === '处置中' ? 'danger' : 'info'" size="small">{{ row.status }}</el-tag></template></el-table-column>
          <el-table-column prop="result" label="处置结果" min-width="140" show-overflow-tooltip />
          <el-table-column label="操作" width="80" align="center"><template #default="{ row }"><el-button v-if="row.status === '处置中'" link type="primary" @click="closeEvent(row)">结束</el-button></template></el-table-column>
          <template #empty><el-empty description="暂无应急事件" :image-size="60" /></template>
        </el-table>
      </el-tab-pane>

      <!-- 离线补录与备份 -->
      <el-tab-pane label="离线应急与备份恢复" name="backup">
        <div class="toolbar"><div class="section-title">系统断网/宕机离线应急登记（恢复后同步补录）</div><el-button type="primary" size="small" :icon="Plus" @click="offlineVisible = true">新增离线应急登记</el-button></div>
        <el-table :data="offlineRecords" stripe border size="small" max-height="240">
          <el-table-column prop="recordType" label="类型" width="90" align="center" />
          <el-table-column prop="content" label="登记内容" min-width="240" show-overflow-tooltip />
          <el-table-column prop="operatorName" label="登记人" width="95" />
          <el-table-column prop="createTime" label="登记时间" width="150" align="center" />
          <el-table-column label="状态" width="85" align="center"><template #default="{ row }"><el-tag :type="row.status === '已同步' ? 'success' : 'warning'" size="small">{{ row.status }}</el-tag></template></el-table-column>
          <el-table-column label="操作" width="95" align="center"><template #default="{ row }"><el-button v-if="row.status === '待同步'" link type="primary" @click="syncOffline(row)">同步补录</el-button></template></el-table-column>
          <template #empty><el-empty description="暂无离线登记" :image-size="60" /></template>
        </el-table>
        <div class="toolbar" style="margin-top:16px"><div class="section-title">数据备份与恢复演练记录</div><el-button type="primary" size="small" :icon="Plus" @click="createBackup">生成备份记录</el-button></div>
        <el-table :data="backupRecords" stripe border size="small" max-height="240">
          <el-table-column prop="backupType" label="备份类型" width="100" align="center" />
          <el-table-column prop="backupTime" label="备份时间" width="155" align="center" />
          <el-table-column prop="operatorName" label="操作人" width="95" />
          <el-table-column prop="status" label="结果" width="75" align="center" />
          <el-table-column label="恢复演练" width="95" align="center"><template #default="{ row }"><el-tag :type="row.restoreTested === 1 ? 'success' : 'warning'" size="small">{{ row.restoreTested === 1 ? '已演练' : '未演练' }}</el-tag></template></el-table-column>
          <el-table-column prop="restoreTime" label="恢复演练时间" width="155" align="center"><template #default="{ row }">{{ row.restoreTime || '-' }}</template></el-table-column>
          <el-table-column prop="remark" label="备注" min-width="150" show-overflow-tooltip />
          <el-table-column label="操作" width="100" align="center"><template #default="{ row }"><el-button v-if="row.restoreTested !== 1" link type="primary" @click="testRestore(row)">恢复演练</el-button></template></el-table-column>
          <template #empty><el-empty description="暂无备份记录" :image-size="60" /></template>
        </el-table>
      </el-tab-pane>
    </el-tabs>

    <!-- 设备编辑 -->
    <el-dialog v-model="deviceVisible" :title="deviceForm.id ? '编辑设备' : '新增设备'" width="460px" destroy-on-close>
      <el-form label-width="90px">
        <el-form-item label="设备名称" required><el-input v-model.trim="deviceForm.name" maxlength="100" /></el-form-item>
        <el-form-item label="设备类型"><el-select v-model="deviceForm.assetType" filterable allow-create style="width:100%"><el-option v-for="t in ['轮椅','氧气瓶','吸痰器','气垫床','监护仪','拐杖','其他']" :key="t" :label="t" :value="t" /></el-select></el-form-item>
        <el-form-item label="资产编号"><el-input v-model.trim="deviceForm.assetCode" maxlength="50" /></el-form-item>
        <el-form-item label="状态"><el-select v-model="deviceForm.status" style="width:100%"><el-option v-for="s in ['在库','维修','报废']" :key="s" :label="s" :value="s" /></el-select></el-form-item>
        <el-form-item label="存放位置"><el-input v-model.trim="deviceForm.location" maxlength="100" /></el-form-item>
        <el-form-item label="备注"><el-input v-model.trim="deviceForm.remark" maxlength="255" /></el-form-item>
      </el-form>
      <template #footer><div class="dialog-footer"><el-button @click="deviceVisible = false">取消</el-button><el-button type="primary" :loading="saving" @click="submitDevice">保存</el-button></div></template>
    </el-dialog>
    <!-- 借出 -->
    <el-dialog v-model="loanVisible" title="设备借出" width="460px" destroy-on-close>
      <el-form label-width="95px">
        <el-form-item label="设备" required><el-select v-model="loanForm.deviceId" filterable style="width:100%"><el-option v-for="d in devices.filter(x => x.status === '在库')" :key="d.id" :label="d.name + '（' + (d.assetCode || '-') + '）'" :value="d.id" /></el-select></el-form-item>
        <el-form-item label="借用老人"><el-select v-model="loanForm.customerId" clearable filterable style="width:100%"><el-option v-for="s in stays" :key="s.customerId" :label="s.customerName + '（' + s.roomNo + ' / ' + (s.bedNo || '-') + '）'" :value="s.customerId" /></el-select></el-form-item>
        <el-form-item label="借用人"><el-input v-model.trim="loanForm.borrowerName" maxlength="50" placeholder="留空默认用老人姓名" /></el-form-item>
        <el-form-item label="预计归还" required><el-date-picker v-model="loanForm.expectedReturnTime" type="datetime" value-format="YYYY-MM-DD HH:mm:ss" style="width:100%" /></el-form-item>
        <el-form-item label="备注"><el-input v-model.trim="loanForm.remark" maxlength="255" /></el-form-item>
      </el-form>
      <template #footer><div class="dialog-footer"><el-button @click="loanVisible = false">取消</el-button><el-button type="primary" :loading="saving" @click="submitLoan">确认借出</el-button></div></template>
    </el-dialog>
    <!-- 个人物品 -->
    <el-dialog v-model="belongVisible" title="登记个人物品" width="460px" destroy-on-close>
      <el-form label-width="95px">
        <el-form-item label="客户" required><el-select v-model="belongForm.customerId" filterable style="width:100%"><el-option v-for="s in stays" :key="s.customerId" :label="s.customerName + '（' + s.roomNo + '）'" :value="s.customerId" /></el-select></el-form-item>
        <el-form-item label="物品名称" required><el-input v-model.trim="belongForm.itemName" maxlength="100" /></el-form-item>
        <el-form-item label="数量"><el-input-number v-model="belongForm.quantity" :min="1" /></el-form-item>
        <el-form-item label="保管人"><el-input v-model.trim="belongForm.keeper" maxlength="50" /></el-form-item>
        <el-form-item label="存放位置"><el-input v-model.trim="belongForm.storageLocation" maxlength="100" /></el-form-item>
        <el-form-item label="备注"><el-input v-model.trim="belongForm.remark" maxlength="255" /></el-form-item>
      </el-form>
      <template #footer><div class="dialog-footer"><el-button @click="belongVisible = false">取消</el-button><el-button type="primary" :loading="saving" @click="submitBelong">保存</el-button></div></template>
    </el-dialog>
    <!-- 自带药 -->
    <el-dialog v-model="medVisible" title="登记个人自带药" width="460px" destroy-on-close>
      <el-form label-width="95px">
        <el-form-item label="客户" required><el-select v-model="medForm.customerId" filterable style="width:100%"><el-option v-for="s in stays" :key="s.customerId" :label="s.customerName + '（' + s.roomNo + '）'" :value="s.customerId" /></el-select></el-form-item>
        <el-form-item label="药品名称" required><el-input v-model.trim="medForm.medicineName" maxlength="100" /></el-form-item>
        <el-form-item label="规格"><el-input v-model.trim="medForm.spec" maxlength="100" /></el-form-item>
        <el-form-item label="数量"><el-input-number v-model="medForm.quantity" :min="0" /></el-form-item>
        <el-form-item label="单位"><el-input v-model.trim="medForm.unit" maxlength="20" placeholder="盒/瓶/片" /></el-form-item>
        <el-form-item label="有效期"><el-date-picker v-model="medForm.expiryDate" type="date" value-format="YYYY-MM-DD" style="width:100%" /></el-form-item>
        <el-form-item label="保管人"><el-input v-model.trim="medForm.keeper" maxlength="50" /></el-form-item>
        <el-form-item label="备注"><el-input v-model.trim="medForm.remark" maxlength="255" /></el-form-item>
      </el-form>
      <template #footer><div class="dialog-footer"><el-button @click="medVisible = false">取消</el-button><el-button type="primary" :loading="saving" @click="submitMed">保存</el-button></div></template>
    </el-dialog>
    <!-- 预案 -->
    <el-dialog v-model="planVisible" :title="planForm.id ? '编辑应急预案' : '新增应急预案'" width="620px" destroy-on-close>
      <el-form label-width="95px">
        <el-form-item label="预案类型" required><el-select v-model="planForm.planType" filterable allow-create style="width:100%"><el-option v-for="t in ['火灾','停电停水','电梯故障','极端天气','食物中毒','传染病暴发','老人走失','跌倒/医疗急救']" :key="t" :label="t" :value="t" /></el-select></el-form-item>
        <el-form-item label="标题" required><el-input v-model.trim="planForm.title" maxlength="150" /></el-form-item>
        <el-form-item label="预案内容"><el-input v-model.trim="planForm.content" type="textarea" :rows="3" maxlength="2000" /></el-form-item>
        <el-form-item label="处置步骤"><el-input v-model.trim="planForm.steps" type="textarea" :rows="3" maxlength="2000" /></el-form-item>
        <el-form-item label="联系树"><el-input v-model.trim="planForm.contactTree" type="textarea" :rows="2" maxlength="1000" /></el-form-item>
        <el-form-item label="状态"><el-radio-group v-model="planForm.status"><el-radio value="启用">启用</el-radio><el-radio value="停用">停用</el-radio></el-radio-group></el-form-item>
      </el-form>
      <template #footer><div class="dialog-footer"><el-button @click="planVisible = false">取消</el-button><el-button type="primary" :loading="saving" @click="submitPlan">保存</el-button></div></template>
    </el-dialog>
    <!-- 演练 -->
    <el-dialog v-model="drillVisible" :title="drillForm.id ? '编辑演练记录' : '登记应急演练'" width="540px" destroy-on-close>
      <el-form label-width="95px">
        <el-form-item label="对应预案"><el-select v-model="drillForm.planId" clearable style="width:100%"><el-option v-for="p in plans" :key="p.id" :label="p.planType + ' - ' + p.title" :value="p.id" /></el-select></el-form-item>
        <el-form-item label="演练主题" required><el-input v-model.trim="drillForm.title" maxlength="150" /></el-form-item>
        <el-form-item label="演练日期"><el-date-picker v-model="drillForm.drillDate" type="date" value-format="YYYY-MM-DD" style="width:100%" /></el-form-item>
        <el-form-item label="参与人员"><el-input v-model.trim="drillForm.participants" maxlength="500" /></el-form-item>
        <el-form-item label="发现问题"><el-input v-model.trim="drillForm.issues" type="textarea" :rows="2" maxlength="1000" /></el-form-item>
        <el-form-item label="整改措施"><el-input v-model.trim="drillForm.rectification" type="textarea" :rows="2" maxlength="1000" /></el-form-item>
        <el-form-item label="状态"><el-radio-group v-model="drillForm.status"><el-radio value="已完成">已完成</el-radio><el-radio value="整改中">整改中</el-radio></el-radio-group></el-form-item>
      </el-form>
      <template #footer><div class="dialog-footer"><el-button @click="drillVisible = false">取消</el-button><el-button type="primary" :loading="saving" @click="submitDrill">保存</el-button></div></template>
    </el-dialog>
    <!-- 物资 -->
    <el-dialog v-model="supplyVisible" :title="supplyForm.id ? '编辑应急物资' : '新增应急物资'" width="480px" destroy-on-close>
      <el-form label-width="95px">
        <el-form-item label="物资名称" required><el-input v-model.trim="supplyForm.name" maxlength="100" /></el-form-item>
        <el-form-item label="类别"><el-input v-model.trim="supplyForm.category" maxlength="50" /></el-form-item>
        <el-form-item label="库存数量"><el-input-number v-model="supplyForm.quantity" :min="0" /></el-form-item>
        <el-form-item label="单位"><el-input v-model.trim="supplyForm.unit" maxlength="20" /></el-form-item>
        <el-form-item label="最低储备"><el-input-number v-model="supplyForm.minQuantity" :min="0" /></el-form-item>
        <el-form-item label="存放位置"><el-input v-model.trim="supplyForm.location" maxlength="100" /></el-form-item>
        <el-form-item label="有效期"><el-date-picker v-model="supplyForm.expiryDate" type="date" value-format="YYYY-MM-DD" style="width:100%" /></el-form-item>
        <el-form-item label="备注"><el-input v-model.trim="supplyForm.remark" maxlength="255" /></el-form-item>
      </el-form>
      <template #footer><div class="dialog-footer"><el-button @click="supplyVisible = false">取消</el-button><el-button type="primary" :loading="saving" @click="submitSupply">保存</el-button></div></template>
    </el-dialog>
    <!-- 应急事件 -->
    <el-dialog v-model="eventVisible" title="上报应急事件" width="520px" destroy-on-close>
      <el-form label-width="95px">
        <el-form-item label="事件类型" required><el-select v-model="eventForm.eventType" style="width:100%"><el-option v-for="t in ['火灾','停电停水','电梯故障','极端天气','食物中毒','传染病暴发','老人走失','跌倒/医疗急救']" :key="t" :label="t" :value="t" /></el-select></el-form-item>
        <el-form-item label="标题" required><el-input v-model.trim="eventForm.title" maxlength="150" /></el-form-item>
        <el-form-item label="事件级别"><el-radio-group v-model="eventForm.eventLevel"><el-radio value="一般">一般</el-radio><el-radio value="较大">较大</el-radio><el-radio value="重大">重大</el-radio></el-radio-group></el-form-item>
        <el-form-item label="地点"><el-input v-model.trim="eventForm.location" maxlength="100" /></el-form-item>
        <el-form-item label="现场指挥"><el-input v-model.trim="eventForm.commander" maxlength="50" /></el-form-item>
        <el-form-item label="描述"><el-input v-model.trim="eventForm.description" type="textarea" :rows="3" maxlength="1000" /></el-form-item>
      </el-form>
      <template #footer><div class="dialog-footer"><el-button @click="eventVisible = false">取消</el-button><el-button type="danger" :loading="saving" @click="submitEvent">上报事件</el-button></div></template>
    </el-dialog>
    <!-- 离线 -->
    <el-dialog v-model="offlineVisible" title="离线应急登记（断网/宕机时）" width="480px" destroy-on-close>
      <el-form label-width="95px">
        <el-form-item label="登记类型"><el-select v-model="offlineForm.recordType" style="width:100%"><el-option label="应急登记" value="应急登记" /><el-option label="护理记录补录" value="护理记录补录" /><el-option label="外出/退住补录" value="外出/退住补录" /></el-select></el-form-item>
        <el-form-item label="登记人"><el-input v-model.trim="offlineForm.operatorName" maxlength="50" placeholder="留空默认当前用户" /></el-form-item>
        <el-form-item label="登记内容" required><el-input v-model.trim="offlineForm.content" type="textarea" :rows="4" maxlength="1000" placeholder="请填写时间、事件、老人、处理情况等" /></el-form-item>
      </el-form>
      <div class="form-tip">恢复联网后，在列表中点击“同步补录”完成正式归档。</div>
      <template #footer><div class="dialog-footer"><el-button @click="offlineVisible = false">取消</el-button><el-button type="primary" :loading="saving" @click="submitOffline">保存登记</el-button></div></template>
    </el-dialog>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Search, Plus, Warning } from '@element-plus/icons-vue'
import { get, post, put } from '../../api/request'
import { cleanParams, todayStr } from '../../utils/format'

const loading = ref(false); const saving = ref(false); const tab = ref('devices')
const stays = ref([])
const devices = ref([]); const loans = ref([])
const personalCustomerId = ref(''); const belongings = ref([]); const personalMeds = ref([])
const plans = ref([]); const drills = ref([]); const supplies = ref([]); const events = ref([])
const offlineRecords = ref([]); const backupRecords = ref([])

const loadStays = async () => { try { stays.value = await get('/ops/stays') } catch (e) { /* ignore */ } }
const loadDevices = async () => { try { const [d, l] = await Promise.all([get('/ops/devices'), get('/ops/device-loans')]); devices.value = d; loans.value = l } catch (e) { /* ignore */ } }
const loadPersonal = async () => { try { const [b, m] = await Promise.all([get('/ops/belongings', cleanParams({ customerId: personalCustomerId.value })), get('/ops/personal-medicines', cleanParams({ customerId: personalCustomerId.value }))]); belongings.value = b; personalMeds.value = m } catch (e) { /* ignore */ } }
const loadPlans = async () => { try { plans.value = await get('/ops/emergency-plans') } catch (e) { /* ignore */ } }
const loadDrills = async () => { try { drills.value = await get('/ops/emergency-drills') } catch (e) { /* ignore */ } }
const loadSupplies = async () => { try { supplies.value = await get('/ops/emergency-supplies') } catch (e) { /* ignore */ } }
const loadEvents = async () => { try { events.value = await get('/ops/emergency-events') } catch (e) { /* ignore */ } }
const loadOffline = async () => { try { const [o, b] = await Promise.all([get('/ops/offline-records'), get('/ops/backup-records')]); offlineRecords.value = o; backupRecords.value = b } catch (e) { /* ignore */ } }

// 设备
const deviceVisible = ref(false); const deviceForm = reactive({ id: null, name: '', assetType: '轮椅', assetCode: '', status: '在库', location: '', remark: '' })
const openDeviceAdd = () => { Object.assign(deviceForm, { id: null, name: '', assetType: '轮椅', assetCode: '', status: '在库', location: '', remark: '' }); deviceVisible.value = true }
const openDeviceEdit = (row) => { Object.assign(deviceForm, { id: row.id, name: row.name, assetType: row.assetType || '', assetCode: row.assetCode || '', status: row.status, location: row.location || '', remark: row.remark || '' }); deviceVisible.value = true }
const submitDevice = async () => { if (!deviceForm.name) { ElMessage.warning('请输入设备名称'); return } saving.value = true; try { await post('/ops/devices', { ...deviceForm }); ElMessage.success('设备保存成功'); deviceVisible.value = false; loadDevices() } catch (e) { /* ignore */ } finally { saving.value = false } }
const loanVisible = ref(false); const loanForm = reactive({ deviceId: null, customerId: null, borrowerName: '', expectedReturnTime: '', remark: '' })
const openLoanAdd = () => { const d = new Date(Date.now() + 7 * 86400000); const p = n => String(n).padStart(2, '0'); Object.assign(loanForm, { deviceId: null, customerId: null, borrowerName: '', expectedReturnTime: `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())} 18:00:00`, remark: '' }); loanVisible.value = true }
const submitLoan = async () => { if (!loanForm.deviceId) { ElMessage.warning('请选择设备'); return } saving.value = true; try { await post('/ops/device-loans', { ...loanForm }); ElMessage.success('设备借出成功'); loanVisible.value = false; loadDevices() } catch (e) { /* ignore */ } finally { saving.value = false } }
const returnLoan = async (row) => { try { await put(`/ops/device-loans/${row.id}/return`, {}); ElMessage.success('设备已归还'); loadDevices() } catch (e) { /* ignore */ } }

// 个人物品/自带药
const belongVisible = ref(false); const belongForm = reactive({ customerId: null, itemName: '', quantity: 1, keeper: '', storageLocation: '', remark: '' })
const submitBelong = async () => { if (!belongForm.customerId || !belongForm.itemName) { ElMessage.warning('请选择客户并填写物品名称'); return } saving.value = true; try { await post('/ops/belongings', { ...belongForm }); ElMessage.success('个人物品登记成功'); belongVisible.value = false; loadPersonal() } catch (e) { /* ignore */ } finally { saving.value = false } }
const returnBelonging = (row) => { ElMessageBox.confirm(`确认将物品【${row.itemName}】归还/处置？`, '物品归还', { confirmButtonText: '确认归还', cancelButtonText: '取消', type: 'warning' }).then(async () => { try { await put(`/ops/belongings/${row.id}/status`, { status: '已归还' }); ElMessage.success('已归还'); loadPersonal() } catch (e) { /* ignore */ } }).catch(() => {}) }
const medVisible = ref(false); const medForm = reactive({ customerId: null, medicineName: '', spec: '', quantity: 0, unit: '盒', expiryDate: '', keeper: '', remark: '' })
const submitMed = async () => { if (!medForm.customerId || !medForm.medicineName) { ElMessage.warning('请选择客户并填写药品名称'); return } saving.value = true; try { await post('/ops/personal-medicines', { ...medForm }); ElMessage.success('自带药登记成功'); medVisible.value = false; loadPersonal() } catch (e) { /* ignore */ } finally { saving.value = false } }
const updateMedStatus = (row, status) => { ElMessageBox.confirm(`确定将自带药【${row.medicineName}】标记为“${status}”吗？`, '状态确认', { confirmButtonText: '确定', cancelButtonText: '取消', type: 'warning' }).then(async () => { try { await put(`/ops/personal-medicines/${row.id}/status`, { status }); ElMessage.success('状态已更新'); loadPersonal() } catch (e) { /* ignore */ } }).catch(() => {}) }

// 预案/演练
const planVisible = ref(false); const planForm = reactive({ id: null, planType: '火灾', title: '', content: '', steps: '', contactTree: '', status: '启用' })
const openPlanAdd = () => { Object.assign(planForm, { id: null, planType: '火灾', title: '', content: '', steps: '', contactTree: '', status: '启用' }); planVisible.value = true }
const openPlanEdit = (row) => { Object.assign(planForm, { id: row.id, planType: row.planType, title: row.title, content: row.content || '', steps: row.steps || '', contactTree: row.contactTree || '', status: row.status }); planVisible.value = true }
const submitPlan = async () => { if (!planForm.title) { ElMessage.warning('请填写预案标题'); return } saving.value = true; try { await post('/ops/emergency-plans', { ...planForm }); ElMessage.success('应急预案保存成功'); planVisible.value = false; loadPlans() } catch (e) { /* ignore */ } finally { saving.value = false } }
const drillVisible = ref(false); const drillForm = reactive({ id: null, planId: null, title: '', drillDate: todayStr(), participants: '', issues: '', rectification: '', status: '已完成' })
const openDrillAdd = () => { Object.assign(drillForm, { id: null, planId: null, title: '', drillDate: todayStr(), participants: '', issues: '', rectification: '', status: '已完成' }); drillVisible.value = true }
const openDrillEdit = (row) => { Object.assign(drillForm, { id: row.id, planId: row.planId, title: row.title, drillDate: row.drillDate, participants: row.participants || '', issues: row.issues || '', rectification: row.rectification || '', status: row.status }); drillVisible.value = true }
const submitDrill = async () => { if (!drillForm.title) { ElMessage.warning('请填写演练主题'); return } saving.value = true; try { await post('/ops/emergency-drills', { ...drillForm }); ElMessage.success('演练记录保存成功'); drillVisible.value = false; loadDrills() } catch (e) { /* ignore */ } finally { saving.value = false } }

// 物资/事件
const supplyVisible = ref(false); const supplyForm = reactive({ id: null, name: '', category: '', quantity: 0, unit: '个', minQuantity: 0, location: '', expiryDate: '', remark: '' })
const openSupplyAdd = () => { Object.assign(supplyForm, { id: null, name: '', category: '', quantity: 0, unit: '个', minQuantity: 0, location: '', expiryDate: '', remark: '' }); supplyVisible.value = true }
const openSupplyEdit = (row) => { Object.assign(supplyForm, { id: row.id, name: row.name, category: row.category || '', quantity: row.quantity, unit: row.unit || '', minQuantity: row.minQuantity, location: row.location || '', expiryDate: row.expiryDate || '', remark: row.remark || '' }); supplyVisible.value = true }
const submitSupply = async () => { if (!supplyForm.name) { ElMessage.warning('请填写物资名称'); return } saving.value = true; try { await post('/ops/emergency-supplies', { ...supplyForm }); ElMessage.success('应急物资保存成功'); supplyVisible.value = false; loadSupplies() } catch (e) { /* ignore */ } finally { saving.value = false } }
const eventVisible = ref(false); const eventForm = reactive({ eventType: '火灾', title: '', eventLevel: '一般', location: '', commander: '', description: '' })
const submitEvent = async () => { if (!eventForm.title) { ElMessage.warning('请填写事件标题'); return } saving.value = true; try { await post('/ops/emergency-events', { ...eventForm }); ElMessage.success('应急事件已上报'); eventVisible.value = false; loadEvents() } catch (e) { /* ignore */ } finally { saving.value = false } }
const closeEvent = (row) => { ElMessageBox.prompt('请输入事件处置结果', '结束应急事件', { confirmButtonText: '确认结束', cancelButtonText: '取消', inputType: 'textarea' }).then(async ({ value }) => { try { await put(`/ops/emergency-events/${row.id}/close`, { result: value || '处置完成' }); ElMessage.success('应急事件已结束'); loadEvents() } catch (e) { /* ignore */ } }).catch(() => {}) }

// 离线/备份
const offlineVisible = ref(false); const offlineForm = reactive({ recordType: '应急登记', operatorName: '', content: '' })
const submitOffline = async () => { if (!offlineForm.content) { ElMessage.warning('请填写登记内容'); return } saving.value = true; try { await post('/ops/offline-records', { ...offlineForm }); ElMessage.success('离线登记已保存'); offlineVisible.value = false; offlineForm.content = ''; loadOffline() } catch (e) { /* ignore */ } finally { saving.value = false } }
const syncOffline = async (row) => { try { await put(`/ops/offline-records/${row.id}/sync`, {}); ElMessage.success('已同步补录'); loadOffline() } catch (e) { /* ignore */ } }
const createBackup = async () => { try { await post('/ops/backup-records', { backupType: '手动备份' }); ElMessage.success('备份记录已生成'); loadOffline() } catch (e) { /* ignore */ } }
const testRestore = async (row) => { try { await put(`/ops/backup-records/${row.id}/restore-test`, {}); ElMessage.success('恢复演练记录已保存'); loadOffline() } catch (e) { /* ignore */ } }

const onTab = (name) => {
  if (name === 'devices') loadDevices()
  else if (name === 'personal') loadPersonal()
  else if (name === 'plans') { loadPlans(); loadDrills() }
  else if (name === 'supplies') { loadSupplies(); loadEvents() }
  else if (name === 'backup') loadOffline()
}
onMounted(async () => { loading.value = true; try { await loadStays(); await Promise.all([loadDevices(), loadPersonal(), loadPlans(), loadDrills(), loadSupplies(), loadEvents(), loadOffline()]) } catch (e) { /* ignore */ } finally { loading.value = false } })
</script>

<style scoped>
.toolbar { display: flex; justify-content: space-between; align-items: center; margin-bottom: 10px; }
.section-title { font-weight: 600; color: #1d2b3a; padding-left: 8px; border-left: 3px solid #409eff; line-height: 1.2; }
</style>
