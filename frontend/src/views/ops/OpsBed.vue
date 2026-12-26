<template>
  <div v-loading="loading">
    <el-tabs v-model="subTab" @tab-change="onTab">
      <!-- 床位与房间档案 -->
      <el-tab-pane label="床位与房间档案" name="beds">
        <div class="toolbar"><div class="section-title">房间能力档案</div><el-button :icon="Refresh" size="small" @click="loadBeds">刷新</el-button></div>
        <el-table :data="rooms" stripe border size="small" max-height="260">
          <el-table-column prop="roomNo" label="房间号" width="80" align="center" />
          <el-table-column prop="roomFloor" label="楼层" width="70" align="center" />
          <el-table-column prop="roomType" label="房间类型" width="105" />
          <el-table-column prop="capacity" label="床位数" width="70" align="center" />
          <el-table-column prop="isolationLevel" label="隔离能力" width="100" align="center" />
          <el-table-column label="负压" width="65" align="center"><template #default="{ row }">{{ row.hasNegativePressure === 1 ? '是' : '否' }}</template></el-table-column>
          <el-table-column prop="genderPolicy" label="性别政策" width="80" align="center" />
          <el-table-column prop="careZone" label="照护分区" width="110" />
          <el-table-column prop="roomStatus" label="状态" width="70" align="center" />
          <el-table-column label="操作" width="80" align="center"><template #default="{ row }"><el-button link type="primary" @click="openRoomEdit(row)">编辑</el-button></template></el-table-column>
        </el-table>
        <div class="toolbar" style="margin-top:16px"><div class="section-title">床位档案与可用状态</div><span class="muted">仅“空闲 + 服务正常 + 已启用”的床位可被分配</span></div>
        <el-table :data="beds" stripe border size="small" max-height="300">
          <el-table-column prop="roomNo" label="房间号" width="80" align="center" />
          <el-table-column prop="bedNo" label="床位号" width="90" align="center" />
          <el-table-column prop="roomType" label="房间类型" width="105" />
          <el-table-column prop="bedTypeName" label="床位类型" width="110" />
          <el-table-column label="使用状态" width="90" align="center"><template #default="{ row }"><el-tag :type="useTag(row.bedStatus)" size="small">{{ useText(row.bedStatus) }}</el-tag></template></el-table-column>
          <el-table-column label="服务状态" width="105" align="center"><template #default="{ row }"><el-tag :type="serviceTag(row.serviceStatus)" size="small" effect="plain">{{ serviceText(row.serviceStatus) }}</el-tag></template></el-table-column>
          <el-table-column label="可用" width="65" align="center"><template #default="{ row }"><span :class="isAvailable(row) ? 'num-normal' : 'muted'">{{ isAvailable(row) ? '是' : '否' }}</span></template></el-table-column>
          <el-table-column prop="customerName" label="当前住客" width="95"><template #default="{ row }">{{ row.customerName || '-' }}</template></el-table-column>
          <el-table-column label="操作" width="80" align="center" fixed="right"><template #default="{ row }"><el-button link type="primary" @click="openBedEdit(row)">编辑</el-button></template></el-table-column>
        </el-table>
      </el-tab-pane>

      <!-- 故障报修 -->
      <el-tab-pane label="故障报修与维修" name="faults">
        <div class="search-bar">
          <el-select v-model="faultStatus" placeholder="全部故障状态" clearable style="width: 150px" @change="loadFaults">
            <el-option v-for="s in ['待受理','维修中','待验收','已完成','已报废']" :key="s" :label="s" :value="s" />
          </el-select>
          <el-button type="primary" :icon="Search" @click="loadFaults">查询</el-button>
          <div style="flex: 1"></div>
          <el-button type="danger" :icon="Warning" @click="openFaultAdd">床位故障报修</el-button>
        </div>
        <el-table :data="faults" stripe border size="small">
          <el-table-column prop="roomNo" label="房间号" width="75" align="center" />
          <el-table-column prop="bedNo" label="床位号" width="90" align="center" />
          <el-table-column prop="customerName" label="住客" width="90"><template #default="{ row }">{{ row.customerName || '空床' }}</template></el-table-column>
          <el-table-column prop="faultPart" label="故障部位" width="100" />
          <el-table-column label="等级" width="75" align="center"><template #default="{ row }"><el-tag :type="row.severity === '紧急' ? 'danger' : row.severity === '重要' ? 'warning' : 'info'" size="small">{{ row.severity }}</el-tag></template></el-table-column>
          <el-table-column prop="description" label="描述" min-width="150" show-overflow-tooltip />
          <el-table-column label="状态" width="90" align="center"><template #default="{ row }"><el-tag :type="faultTag(row.status)" size="small">{{ row.status }}</el-tag></template></el-table-column>
          <el-table-column prop="reporterName" label="报修人" width="80" align="center" />
          <el-table-column prop="reportTime" label="报修时间" width="145" align="center" />
          <el-table-column prop="repairerName" label="维修人" width="80" align="center"><template #default="{ row }">{{ row.repairerName || '-' }}</template></el-table-column>
          <el-table-column prop="acceptanceResult" label="验收结果" min-width="100" show-overflow-tooltip><template #default="{ row }">{{ row.acceptanceResult || '-' }}</template></el-table-column>
          <el-table-column label="操作" width="255" align="center" fixed="right">
            <template #default="{ row }">
              <el-button v-if="row.status === '待受理'" link type="primary" @click="acceptFault(row)">受理</el-button>
              <el-button v-if="['待受理','维修中'].includes(row.status)" link type="primary" @click="openComplete(row)">维修完成</el-button>
              <el-button v-if="row.status === '待验收'" link type="success" @click="openAcceptance(row)">验收</el-button>
              <el-button v-if="row.customerId && !['已完成','已报废'].includes(row.status)" link type="warning" @click="openTransfer(row)">应急调换</el-button>
              <el-button v-if="!['已完成','已报废'].includes(row.status)" link type="danger" @click="scrapFault(row)">报废</el-button>
            </template>
          </el-table-column>
          <template #empty><el-empty description="暂无故障单" :image-size="60" /></template>
        </el-table>
      </el-tab-pane>

      <!-- 清洁消毒 -->
      <el-tab-pane label="清洁与终末消毒" name="cleaning">
        <div class="search-bar">
          <el-select v-model="cleaningStatus" placeholder="全部状态" clearable style="width: 130px" @change="loadCleanings">
            <el-option v-for="s in ['待执行','待验收','合格','不合格']" :key="s" :label="s" :value="s" />
          </el-select>
          <el-button type="primary" :icon="Search" @click="loadCleanings">查询</el-button>
        </div>
        <el-table :data="cleanings" stripe border size="small">
          <el-table-column prop="bedNo" label="床位号" width="95" align="center" />
          <el-table-column prop="roomNo" label="房间号" width="80" align="center" />
          <el-table-column label="类型" width="95" align="center"><template #default="{ row }"><el-tag :type="row.cleaningType === 'TERMINAL' ? 'danger' : 'info'" effect="plain" size="small">{{ row.cleaningType === 'TERMINAL' ? '终末消毒' : '常规清洁' }}</el-tag></template></el-table-column>
          <el-table-column prop="method" label="方式" min-width="160" show-overflow-tooltip />
          <el-table-column prop="operatorName" label="执行人" width="85" align="center" />
          <el-table-column prop="startTime" label="创建时间" width="145" align="center" />
          <el-table-column prop="finishTime" label="完成时间" width="145" align="center"><template #default="{ row }">{{ row.finishTime || '-' }}</template></el-table-column>
          <el-table-column label="状态" width="85" align="center"><template #default="{ row }"><el-tag :type="cleanTag(row.status)" size="small">{{ row.status }}</el-tag></template></el-table-column>
          <el-table-column prop="inspectorName" label="验收人" width="85" align="center"><template #default="{ row }">{{ row.inspectorName || '-' }}</template></el-table-column>
          <el-table-column prop="remark" label="备注" min-width="130" show-overflow-tooltip />
          <el-table-column label="操作" width="150" align="center" fixed="right">
            <template #default="{ row }">
              <el-button v-if="['待执行','不合格'].includes(row.status)" link type="primary" @click="finishCleaning(row)">完成消毒</el-button>
              <el-button v-if="row.status === '待验收'" link type="success" @click="openInspect(row)">验收</el-button>
            </template>
          </el-table-column>
          <template #empty><el-empty description="暂无清洁消毒记录" :image-size="60" /></template>
        </el-table>
      </el-tab-pane>

      <!-- 隔离与特批 -->
      <el-tab-pane label="隔离感控与特批" name="isolation">
        <div class="search-bar">
          <el-select v-model="isoStatus" placeholder="全部状态" clearable style="width: 130px" @change="loadIsolations">
            <el-option label="隔离中" value="隔离中" /><el-option label="已解除" value="已解除" />
          </el-select>
          <el-button type="primary" :icon="Search" @click="loadIsolations">查询</el-button>
          <div style="flex: 1"></div>
          <el-button type="primary" :icon="Plus" @click="openIsoAdd">新建隔离评估</el-button>
          <el-button type="warning" :icon="Plus" @click="openOverrideAdd">申请特批</el-button>
        </div>
        <el-table :data="isolations" stripe border size="small">
          <el-table-column prop="customerName" label="客户" width="95" />
          <el-table-column prop="roomNo" label="房间号" width="80" align="center" />
          <el-table-column prop="bedNo" label="床位号" width="90" align="center" />
          <el-table-column label="隔离类型" width="120" align="center"><template #default="{ row }"><el-tag type="danger" effect="plain" size="small">{{ isoText(row.isolationType) }}</el-tag></template></el-table-column>
          <el-table-column prop="pathogen" label="病原体/说明" min-width="120" show-overflow-tooltip />
          <el-table-column prop="startDate" label="开始日期" width="105" align="center" />
          <el-table-column prop="endDate" label="计划结束" width="105" align="center"><template #default="{ row }">{{ row.endDate || '-' }}</template></el-table-column>
          <el-table-column label="状态" width="85" align="center"><template #default="{ row }"><el-tag :type="row.status === '隔离中' ? 'danger' : 'success'" size="small">{{ row.status }}</el-tag></template></el-table-column>
          <el-table-column prop="assessorName" label="评估人" width="85" align="center" />
          <el-table-column prop="approverName" label="审批人" width="85" align="center"><template #default="{ row }">{{ row.approverName || '-' }}</template></el-table-column>
          <el-table-column prop="releaseReason" label="解除原因" min-width="120" show-overflow-tooltip><template #default="{ row }">{{ row.releaseReason || '-' }}</template></el-table-column>
          <el-table-column label="操作" width="90" align="center" fixed="right"><template #default="{ row }"><el-button v-if="row.status === '隔离中'" link type="danger" @click="releaseIsolation(row)">解除隔离</el-button></template></el-table-column>
          <template #empty><el-empty description="暂无隔离评估" :image-size="60" /></template>
        </el-table>
        <div class="section-title" style="margin-top:18px">特批申请（隔离超标 / 床位类型超标等）</div>
        <el-table :data="overrides" stripe border size="small">
          <el-table-column prop="approvalType" label="类型" width="100" align="center" />
          <el-table-column prop="customerName" label="客户" width="95" />
          <el-table-column prop="bedNo" label="床位号" width="90" align="center"><template #default="{ row }">{{ row.bedNo || '-' }}</template></el-table-column>
          <el-table-column prop="reason" label="特批原因" min-width="180" show-overflow-tooltip />
          <el-table-column prop="effectiveUntil" label="有效期至" width="105" align="center"><template #default="{ row }">{{ row.effectiveUntil || '-' }}</template></el-table-column>
          <el-table-column prop="applyByName" label="申请人" width="85" align="center" />
          <el-table-column label="状态" width="85" align="center"><template #default="{ row }"><el-tag :type="row.status === '已通过' ? 'success' : row.status === '已拒绝' ? 'danger' : 'warning'" size="small">{{ row.status }}</el-tag></template></el-table-column>
          <el-table-column prop="auditBy" label="审批人" width="85" align="center"><template #default="{ row }">{{ row.auditBy || '-' }}</template></el-table-column>
          <el-table-column prop="auditRemark" label="审批意见" min-width="120" show-overflow-tooltip><template #default="{ row }">{{ row.auditRemark || '-' }}</template></el-table-column>
          <el-table-column label="操作" width="80" align="center" fixed="right"><template #default="{ row }"><el-button v-if="row.status === '待审批'" link type="primary" @click="openOverrideAudit(row)">审批</el-button></template></el-table-column>
          <template #empty><el-empty description="暂无特批申请" :image-size="60" /></template>
        </el-table>
      </el-tab-pane>
    </el-tabs>

    <!-- 编辑房间 -->
    <el-dialog v-model="roomVisible" title="编辑房间能力档案" width="560px" destroy-on-close>
      <el-form label-width="105px">
        <el-form-item label="房间"><span>{{ roomForm.roomFloor }} / {{ roomForm.roomNo }}</span></el-form-item>
        <el-form-item label="房间类型"><el-select v-model="roomForm.roomType" filterable allow-create style="width: 100%"><el-option v-for="t in ['单人间','双人间','多人间','隔离单间','负压隔离房','认知症照护间','临终关怀间']" :key="t" :label="t" :value="t" /></el-select></el-form-item>
        <el-form-item label="床位数"><el-input-number v-model="roomForm.capacity" :min="1" :max="6" /></el-form-item>
        <el-form-item label="隔离能力"><el-select v-model="roomForm.isolationLevel" style="width: 100%"><el-option label="无" value="NONE" /><el-option label="飞沫/接触隔离" value="DROPLET" /><el-option label="空气隔离（负压）" value="AIRBORNE" /></el-select></el-form-item>
        <el-form-item label="是否负压"><el-radio-group v-model="roomForm.hasNegativePressure"><el-radio :value="0">否</el-radio><el-radio :value="1">是</el-radio></el-radio-group></el-form-item>
        <el-form-item label="性别政策"><el-select v-model="roomForm.genderPolicy" style="width: 100%"><el-option label="不限" value="不限" /><el-option label="男" value="男" /><el-option label="女" value="女" /></el-select></el-form-item>
        <el-form-item label="照护分区"><el-input v-model="roomForm.careZone" maxlength="30" /></el-form-item>
        <el-form-item label="价格档位"><el-input v-model="roomForm.priceLevel" maxlength="30" /></el-form-item>
        <el-form-item label="房间状态"><el-radio-group v-model="roomForm.roomStatus"><el-radio value="正常">正常</el-radio><el-radio value="停用">停用</el-radio></el-radio-group></el-form-item>
        <el-form-item label="备注"><el-input v-model="roomForm.remark" maxlength="255" /></el-form-item>
      </el-form>
      <template #footer><div class="dialog-footer"><el-button @click="roomVisible = false">取消</el-button><el-button type="primary" :loading="saving" @click="submitRoom">保存</el-button></div></template>
    </el-dialog>

    <!-- 编辑床位 -->
    <el-dialog v-model="bedVisible" title="编辑床位档案" width="480px" destroy-on-close>
      <el-form label-width="95px">
        <el-form-item label="床位"><span>{{ bedForm.bedNo }}（{{ bedForm.roomType }}）</span></el-form-item>
        <el-form-item label="床位类型"><el-select v-model="bedForm.bedTypeId" style="width: 100%"><el-option v-for="t in bedTypes" :key="t.id" :label="t.typeName" :value="t.id" /></el-select></el-form-item>
        <el-form-item label="服务状态"><el-select v-model="bedForm.serviceStatus" style="width: 100%"><el-option label="正常" value="NORMAL" /><el-option label="停用" value="DISABLED" /></el-select><div class="form-tip">维修中/待清洁等状态请通过故障报修或清洁流程处理</div></el-form-item>
        <el-form-item label="是否启用"><el-radio-group v-model="bedForm.isActive"><el-radio :value="1">启用</el-radio><el-radio :value="0">停用</el-radio></el-radio-group></el-form-item>
        <el-form-item label="备注"><el-input v-model="bedForm.remarks" maxlength="255" /></el-form-item>
      </el-form>
      <template #footer><div class="dialog-footer"><el-button @click="bedVisible = false">取消</el-button><el-button type="primary" :loading="saving" @click="submitBed">保存</el-button></div></template>
    </el-dialog>

    <!-- 故障报修 -->
    <el-dialog v-model="faultVisible" title="床位故障报修" width="520px" destroy-on-close>
      <el-form label-width="95px">
        <el-form-item label="故障床位" required>
          <el-select v-model="faultForm.bedId" filterable placeholder="请选择床位" style="width: 100%">
            <el-option v-for="b in beds" :key="b.bedId" :label="b.roomNo + ' / ' + b.bedNo + '（' + b.bedTypeName + '，' + (b.customerName || '空床') + '）'" :value="b.bedId" :disabled="b.serviceStatus !== 'NORMAL' || b.isActive !== 1" />
          </el-select>
        </el-form-item>
        <el-form-item label="故障部位" required>
          <el-select v-model="faultForm.faultPart" filterable allow-create style="width: 100%"><el-option v-for="p in ['床架','护栏','轮子/轮锁','升降电机','床垫/气垫泵','呼叫器','其他']" :key="p" :label="p" :value="p" /></el-select>
        </el-form-item>
        <el-form-item label="故障等级"><el-radio-group v-model="faultForm.severity"><el-radio value="一般">一般</el-radio><el-radio value="重要">重要</el-radio><el-radio value="紧急">紧急/影响安全</el-radio></el-radio-group></el-form-item>
        <el-form-item label="故障描述" required><el-input v-model.trim="faultForm.description" type="textarea" :rows="3" maxlength="500" /></el-form-item>
      </el-form>
      <div class="form-tip">空闲床报修后立即进入维修状态；在用床报修后标记故障待转移并通知家属，需尽快完成应急调床。</div>
      <template #footer><div class="dialog-footer"><el-button @click="faultVisible = false">取消</el-button><el-button type="danger" :loading="saving" @click="submitFault">提交报修</el-button></div></template>
    </el-dialog>

    <!-- 维修完成 / 验收 -->
    <el-dialog v-model="completeVisible" title="提交维修完成" width="480px" destroy-on-close>
      <el-form label-width="95px">
        <el-form-item label="故障床位"><span>{{ completeRow.roomNo }} / {{ completeRow.bedNo }}（{{ completeRow.faultPart }}）</span></el-form-item>
        <el-form-item label="维修人"><el-input v-model.trim="completeForm.repairerName" maxlength="50" placeholder="留空默认当前用户" /></el-form-item>
        <el-form-item label="维修结果" required><el-input v-model.trim="completeForm.repairResult" type="textarea" :rows="3" maxlength="500" /></el-form-item>
        <el-form-item label="维修费用"><el-input-number v-model="completeForm.cost" :min="0" :precision="2" style="width: 100%" /></el-form-item>
      </el-form>
      <template #footer><div class="dialog-footer"><el-button @click="completeVisible = false">取消</el-button><el-button type="primary" :loading="saving" @click="submitComplete">提交验收</el-button></div></template>
    </el-dialog>
    <el-dialog v-model="acceptVisible" title="维修验收" width="480px" destroy-on-close>
      <el-form label-width="95px">
        <el-form-item label="故障床位"><span>{{ acceptRow.roomNo }} / {{ acceptRow.bedNo }}</span></el-form-item>
        <el-form-item label="维修结果"><span>{{ acceptRow.repairResult }}</span></el-form-item>
        <el-form-item label="验收结果" required><el-radio-group v-model="acceptForm.acceptanceResult"><el-radio value="合格">合格</el-radio><el-radio value="不合格">不合格</el-radio></el-radio-group></el-form-item>
        <el-form-item label="验收备注"><el-input v-model.trim="acceptForm.remark" type="textarea" :rows="2" maxlength="255" /></el-form-item>
      </el-form>
      <div class="form-tip">验收合格后床位进入“待清洁消毒”，清洁验收通过后才恢复可用；若床位仍登记有人/外出，需先完成转移或退住。</div>
      <template #footer><div class="dialog-footer"><el-button @click="acceptVisible = false">取消</el-button><el-button type="primary" :loading="saving" @click="submitAcceptance">提交验收</el-button></div></template>
    </el-dialog>

    <!-- 应急调换 -->
    <el-dialog v-model="transferVisible" title="床位故障应急调换" width="540px" destroy-on-close>
      <el-alert type="warning" :closable="false" show-icon style="margin-bottom: 12px" title="应急调换将立即转移老人、失效旧床位记录、保留旧床故障状态，并通知家属。" />
      <el-form label-width="95px">
        <el-form-item label="故障床位"><span>{{ transferRow.roomNo }} / {{ transferRow.bedNo }}（住客：{{ transferRow.customerName }}）</span></el-form-item>
        <el-form-item label="调换原因"><el-input v-model.trim="transferForm.reason" maxlength="255" /></el-form-item>
        <el-form-item label="新床位" required>
          <el-select v-model="transferForm.newBedId" filterable placeholder="仅展示当前可用床位" style="width: 100%">
            <el-option v-for="b in availableBeds" :key="b.bedId" :label="b.roomNo + ' / ' + b.bedNo + '（' + b.roomType + '，' + b.bedTypeName + '）'" :value="b.bedId" />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer><div class="dialog-footer"><el-button @click="transferVisible = false">取消</el-button><el-button type="warning" :loading="saving" :disabled="!transferForm.newBedId" @click="submitTransfer">确认应急调换</el-button></div></template>
    </el-dialog>

    <!-- 清洁验收 -->
    <el-dialog v-model="inspectVisible" title="清洁消毒验收" width="450px" destroy-on-close>
      <el-form label-width="95px">
        <el-form-item label="床位"><span>{{ inspectRow.roomNo }} / {{ inspectRow.bedNo }}（{{ inspectRow.cleaningType === 'TERMINAL' ? '终末消毒' : '常规清洁' }}）</span></el-form-item>
        <el-form-item label="验收结果" required><el-radio-group v-model="inspectForm.result"><el-radio value="合格">合格</el-radio><el-radio value="不合格">不合格</el-radio></el-radio-group></el-form-item>
        <el-form-item label="验收备注"><el-input v-model.trim="inspectForm.remark" type="textarea" :rows="2" maxlength="255" /></el-form-item>
      </el-form>
      <template #footer><div class="dialog-footer"><el-button @click="inspectVisible = false">取消</el-button><el-button type="primary" :loading="saving" @click="submitInspect">提交验收</el-button></div></template>
    </el-dialog>

    <!-- 隔离评估 -->
    <el-dialog v-model="isoVisible" title="新建隔离评估" width="520px" destroy-on-close>
      <el-form label-width="105px">
        <el-form-item label="客户" required>
          <el-select v-model="isoForm.customerId" filterable placeholder="请选择在住客户" style="width: 100%"><el-option v-for="s in stays" :key="s.customerId" :label="s.customerName + '（' + s.roomNo + ' / ' + (s.bedNo || '-') + '）'" :value="s.customerId" /></el-select>
        </el-form-item>
        <el-form-item label="隔离类型" required><el-select v-model="isoForm.isolationType" style="width: 100%"><el-option v-for="(v, k) in isoTypes" :key="k" :label="v" :value="k" /></el-select></el-form-item>
        <el-form-item label="病原体/说明"><el-input v-model.trim="isoForm.pathogen" maxlength="100" placeholder="敏感信息，仅按权限展示" /></el-form-item>
        <el-form-item label="开始日期"><el-date-picker v-model="isoForm.startDate" type="date" value-format="YYYY-MM-DD" style="width: 100%" /></el-form-item>
        <el-form-item label="计划结束"><el-date-picker v-model="isoForm.endDate" type="date" value-format="YYYY-MM-DD" style="width: 100%" /></el-form-item>
        <el-form-item label="审批人"><el-input v-model.trim="isoForm.approverName" maxlength="50" /></el-form-item>
        <el-form-item label="备注"><el-input v-model.trim="isoForm.remark" type="textarea" :rows="2" maxlength="255" /></el-form-item>
      </el-form>
      <div class="form-tip">空气传播需负压隔离单人房；飞沫/接触/保护性/耐药菌/待评估需单人房。不满足时系统阻止，需先调床或申请特批。</div>
      <template #footer><div class="dialog-footer"><el-button @click="isoVisible = false">取消</el-button><el-button type="primary" :loading="saving" @click="submitIsolation">提交评估</el-button></div></template>
    </el-dialog>

    <!-- 特批 -->
    <el-dialog v-model="overrideVisible" title="申请特批" width="480px" destroy-on-close>
      <el-form label-width="95px">
        <el-form-item label="客户" required><el-select v-model="overrideForm.customerId" filterable style="width: 100%"><el-option v-for="s in stays" :key="s.customerId" :label="s.customerName + '（' + s.roomNo + '）'" :value="s.customerId" /></el-select></el-form-item>
        <el-form-item label="特批类型"><el-select v-model="overrideForm.approvalType" style="width: 100%"><el-option label="隔离超标安排" value="ISOLATION" /><el-option label="床位类型超标" value="BED_TYPE" /><el-option label="其他" value="OTHER" /></el-select></el-form-item>
        <el-form-item label="特批原因" required><el-input v-model.trim="overrideForm.reason" type="textarea" :rows="3" maxlength="500" /></el-form-item>
        <el-form-item label="有效期至"><el-date-picker v-model="overrideForm.effectiveUntil" type="date" value-format="YYYY-MM-DD" style="width: 100%" /></el-form-item>
      </el-form>
      <template #footer><div class="dialog-footer"><el-button @click="overrideVisible = false">取消</el-button><el-button type="warning" :loading="saving" @click="submitOverride">提交申请</el-button></div></template>
    </el-dialog>
    <el-dialog v-model="overrideAuditVisible" title="特批审批" width="440px" destroy-on-close>
      <el-form label-width="90px">
        <el-form-item label="申请人"><span>{{ overrideRow.customerName }} - {{ overrideRow.reason }}</span></el-form-item>
        <el-form-item label="审批结果" required><el-radio-group v-model="overrideAuditForm.auditStatus"><el-radio :value="1">通过</el-radio><el-radio :value="2">拒绝</el-radio></el-radio-group></el-form-item>
        <el-form-item label="审批意见"><el-input v-model.trim="overrideAuditForm.auditRemark" type="textarea" :rows="2" maxlength="255" /></el-form-item>
      </el-form>
      <template #footer><div class="dialog-footer"><el-button @click="overrideAuditVisible = false">取消</el-button><el-button type="primary" :loading="saving" @click="submitOverrideAudit">提交审批</el-button></div></template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Search, Plus, Refresh, Warning } from '@element-plus/icons-vue'
import { get, post, put, del } from '../../api/request'
import { cleanParams, todayStr } from '../../utils/format'

const loading = ref(false)
const saving = ref(false)
const subTab = ref('beds')
const rooms = ref([])
const beds = ref([])
const bedTypes = ref([])
const faults = ref([])
const faultStatus = ref('')
const cleanings = ref([])
const cleaningStatus = ref('')
const isolations = ref([])
const isoStatus = ref('')
const overrides = ref([])
const stays = ref([])

const useText = (s) => ({ 1: '空闲', 2: '有人', 3: '外出' }[s] || '-')
const useTag = (s) => ({ 1: 'success', 2: 'danger', 3: 'warning' }[s] || 'info')
const serviceText = (s) => ({ NORMAL: '正常', CLEANING: '待清洁', DISINFECTING: '待终末消毒', FAULT_PENDING: '故障待转移', MAINTENANCE: '维修中', DISABLED: '停用', SCRAPPED: '已报废' }[s] || s || '正常')
const serviceTag = (s) => ({ NORMAL: 'success', CLEANING: 'warning', DISINFECTING: 'warning', FAULT_PENDING: 'danger', MAINTENANCE: 'danger', DISABLED: 'info', SCRAPPED: 'info' }[s] || 'success')
const isAvailable = (b) => b.bedStatus === 1 && b.serviceStatus === 'NORMAL' && b.isActive === 1
const faultTag = (s) => ({ 待受理: 'danger', 维修中: 'warning', 待验收: 'warning', 已完成: 'success', 已报废: 'info' }[s] || 'info')
const cleanTag = (s) => ({ 待执行: 'warning', 待验收: 'warning', 合格: 'success', 不合格: 'danger' }[s] || 'info')
const isoTypes = { AIRBORNE: '空气传播隔离（负压单人房）', DROPLET: '飞沫传播隔离', CONTACT: '接触传播隔离', PROTECTIVE: '保护性隔离', MDRO: '耐药菌感染', FEVER: '不明原因发热待评估' }
const isoText = (t) => (isoTypes[t] || t || '-').replace(/（.*）/, '')

const loadBeds = async () => {
  loading.value = true
  try {
    const [r, b, t] = await Promise.all([get('/ops/rooms'), get('/ops/beds'), get('/ops/bed-types')])
    rooms.value = r; beds.value = b; bedTypes.value = t
  } catch (e) { /* ignore */ } finally { loading.value = false }
}
const loadFaults = async () => { try { faults.value = await get('/ops/faults', cleanParams({ status: faultStatus.value })) } catch (e) { /* ignore */ } }
const loadCleanings = async () => { try { cleanings.value = await get('/ops/cleanings', cleanParams({ status: cleaningStatus.value })) } catch (e) { /* ignore */ } }
const loadIsolations = async () => { try { isolations.value = await get('/ops/isolations', cleanParams({ status: isoStatus.value })) } catch (e) { /* ignore */ } }
const loadOverrides = async () => { try { overrides.value = await get('/ops/overrides') } catch (e) { /* ignore */ } }
const loadStays = async () => { try { stays.value = await get('/ops/stays') } catch (e) { /* ignore */ } }
const onTab = (name) => {
  if (name === 'beds') loadBeds()
  else if (name === 'faults') { loadFaults(); loadBeds() }
  else if (name === 'cleaning') loadCleanings()
  else if (name === 'isolation') { loadIsolations(); loadOverrides(); loadStays() }
}

// 房间/床位编辑
const roomVisible = ref(false)
const roomForm = reactive({})
const openRoomEdit = (row) => { Object.assign(roomForm, { ...row }); roomVisible.value = true }
const submitRoom = async () => {
  saving.value = true
  try { await put(`/ops/rooms/${roomForm.id}`, roomForm); ElMessage.success('房间档案保存成功'); roomVisible.value = false; loadBeds() } catch (e) { /* ignore */ } finally { saving.value = false }
}
const bedVisible = ref(false)
const bedForm = reactive({})
const openBedEdit = (row) => { Object.assign(bedForm, { bedId: row.bedId, bedNo: row.bedNo, roomType: row.roomType, bedTypeId: row.bedTypeId, serviceStatus: ['NORMAL', 'DISABLED'].includes(row.serviceStatus) ? row.serviceStatus : row.serviceStatus, isActive: row.isActive, remarks: row.remarks || '', rawService: row.serviceStatus }); bedVisible.value = true }
const submitBed = async () => {
  saving.value = true
  try {
    const payload = { bedTypeId: bedForm.bedTypeId, isActive: bedForm.isActive, remarks: bedForm.remarks }
    if (['NORMAL', 'DISABLED'].includes(bedForm.rawService)) payload.serviceStatus = bedForm.serviceStatus === 'NORMAL' ? 'NORMAL' : 'DISABLED'
    await put(`/ops/beds/${bedForm.bedId}`, payload); ElMessage.success('床位档案保存成功'); bedVisible.value = false; loadBeds()
  } catch (e) { /* ignore */ } finally { saving.value = false }
}

// 故障
const faultVisible = ref(false)
const faultForm = reactive({ bedId: null, faultPart: '床架', severity: '一般', description: '' })
const openFaultAdd = async () => {
  if (beds.value.length === 0) await loadBeds()
  Object.assign(faultForm, { bedId: null, faultPart: '床架', severity: '一般', description: '' })
  faultVisible.value = true
}
const submitFault = async () => {
  if (!faultForm.bedId || !faultForm.description) { ElMessage.warning('请选择床位并填写故障描述'); return }
  saving.value = true
  try { await post('/ops/faults', { ...faultForm }); ElMessage.success('报修成功，床位已锁定'); faultVisible.value = false; loadFaults(); loadBeds() } catch (e) { /* ignore */ } finally { saving.value = false }
}
const acceptFault = async (row) => {
  try { await put(`/ops/faults/${row.id}/accept`, {}); ElMessage.success('已受理，开始维修'); loadFaults() } catch (e) { /* ignore */ }
}
const completeVisible = ref(false)
const completeRow = ref({})
const completeForm = reactive({ repairerName: '', repairResult: '', cost: 0 })
const openComplete = (row) => { completeRow.value = row; Object.assign(completeForm, { repairerName: row.repairerName || '', repairResult: '', cost: Number(row.cost || 0) }); completeVisible.value = true }
const submitComplete = async () => {
  if (!completeForm.repairResult) { ElMessage.warning('请填写维修结果'); return }
  saving.value = true
  try { await put(`/ops/faults/${completeRow.value.id}/complete`, { ...completeForm }); ElMessage.success('已提交验收'); completeVisible.value = false; loadFaults() } catch (e) { /* ignore */ } finally { saving.value = false }
}
const acceptVisible = ref(false)
const acceptRow = ref({})
const acceptForm = reactive({ acceptanceResult: '合格', remark: '' })
const openAcceptance = (row) => { acceptRow.value = row; Object.assign(acceptForm, { acceptanceResult: '合格', remark: '' }); acceptVisible.value = true }
const submitAcceptance = async () => {
  saving.value = true
  try { await put(`/ops/faults/${acceptRow.value.id}/acceptance`, { ...acceptForm }); ElMessage.success('验收已处理'); acceptVisible.value = false; loadFaults(); loadBeds() } catch (e) { /* ignore */ } finally { saving.value = false }
}
const scrapFault = (row) => {
  ElMessageBox.confirm(`确定将床位 ${row.roomNo} / ${row.bedNo} 报废停用吗？需确保床位当前无人居住。`, '报废确认', { confirmButtonText: '确定报废', cancelButtonText: '取消', type: 'warning' }).then(async () => {
    try { await put(`/ops/faults/${row.id}/scrap`, { reason: '无法维修，批准报废' }); ElMessage.success('床位已报废停用'); loadFaults(); loadBeds() } catch (e) { /* ignore */ }
  }).catch(() => {})
}
const transferVisible = ref(false)
const transferRow = ref({})
const transferForm = reactive({ newBedId: null, reason: '床位故障应急调换' })
const availableBeds = computed(() => beds.value.filter((b) => isAvailable(b) && b.bedId !== transferRow.value.bedId))
const openTransfer = (row) => { transferRow.value = row; Object.assign(transferForm, { newBedId: null, reason: '床位故障应急调换' }); transferVisible.value = true }
const submitTransfer = async () => {
  saving.value = true
  try { await post(`/ops/faults/${transferRow.value.id}/transfer`, { ...transferForm }); ElMessage.success('应急调换成功，家属已收到通知'); transferVisible.value = false; loadFaults(); loadBeds() } catch (e) { /* ignore */ } finally { saving.value = false }
}

// 清洁
const finishCleaning = async (row) => {
  try { await put(`/ops/cleanings/${row.id}/finish`, {}); ElMessage.success('已提交验收'); loadCleanings() } catch (e) { /* ignore */ }
}
const inspectVisible = ref(false)
const inspectRow = ref({})
const inspectForm = reactive({ result: '合格', remark: '' })
const openInspect = (row) => { inspectRow.value = row; Object.assign(inspectForm, { result: '合格', remark: '' }); inspectVisible.value = true }
const submitInspect = async () => {
  saving.value = true
  try { await put(`/ops/cleanings/${inspectRow.value.id}/inspect`, { ...inspectForm }); ElMessage.success('验收已处理'); inspectVisible.value = false; loadCleanings(); loadBeds() } catch (e) { /* ignore */ } finally { saving.value = false }
}

// 隔离
const isoVisible = ref(false)
const isoForm = reactive({ customerId: null, isolationType: 'DROPLET', pathogen: '', startDate: '', endDate: '', approverName: '', remark: '' })
const openIsoAdd = async () => {
  if (stays.value.length === 0) await loadStays()
  Object.assign(isoForm, { customerId: null, isolationType: 'DROPLET', pathogen: '', startDate: todayStr(), endDate: '', approverName: '', remark: '' })
  isoVisible.value = true
}
const submitIsolation = async () => {
  if (!isoForm.customerId) { ElMessage.warning('请选择客户'); return }
  saving.value = true
  try { await post('/ops/isolations', { ...isoForm }); ElMessage.success('隔离评估已登记'); isoVisible.value = false; loadIsolations(); loadStays() } catch (e) { /* ignore */ } finally { saving.value = false }
}
const releaseIsolation = (row) => {
  ElMessageBox.confirm(`确定解除【${row.customerName}】的隔离措施吗？解除后如床位已空将自动进入终末消毒。`, '解除隔离', { confirmButtonText: '确定解除', cancelButtonText: '取消', type: 'warning' }).then(async () => {
    try { await put(`/ops/isolations/${row.id}/release`, { releaseReason: '隔离期满/医嘱解除' }); ElMessage.success('隔离措施已解除'); loadIsolations(); loadBeds(); loadStays() } catch (e) { /* ignore */ }
  }).catch(() => {})
}
const overrideVisible = ref(false)
const overrideForm = reactive({ customerId: null, approvalType: 'ISOLATION', reason: '', effectiveUntil: '' })
const openOverrideAdd = async () => {
  if (stays.value.length === 0) await loadStays()
  Object.assign(overrideForm, { customerId: null, approvalType: 'ISOLATION', reason: '', effectiveUntil: '' })
  overrideVisible.value = true
}
const submitOverride = async () => {
  if (!overrideForm.customerId || !overrideForm.reason) { ElMessage.warning('请选择客户并填写特批原因'); return }
  saving.value = true
  try { await post('/ops/overrides', { ...overrideForm }); ElMessage.success('特批申请已提交'); overrideVisible.value = false; loadOverrides() } catch (e) { /* ignore */ } finally { saving.value = false }
}
const overrideAuditVisible = ref(false)
const overrideRow = ref({})
const overrideAuditForm = reactive({ auditStatus: 1, auditRemark: '' })
const openOverrideAudit = (row) => { overrideRow.value = row; Object.assign(overrideAuditForm, { auditStatus: 1, auditRemark: '' }); overrideAuditVisible.value = true }
const submitOverrideAudit = async () => {
  saving.value = true
  try { await put(`/ops/overrides/${overrideRow.value.id}/audit`, { ...overrideAuditForm }); ElMessage.success('特批审批完成'); overrideAuditVisible.value = false; loadOverrides() } catch (e) { /* ignore */ } finally { saving.value = false }
}

onMounted(loadBeds)
</script>

<style scoped>
.toolbar { display: flex; justify-content: space-between; align-items: center; margin-bottom: 10px; }
.section-title { font-weight: 600; color: #1d2b3a; padding-left: 8px; border-left: 3px solid #409eff; line-height: 1.2; }
.num-normal { color: #67c23a; font-weight: 600; }
</style>
