<template>
  <div class="family-page">
    <div class="family-shell">
      <header class="family-header">
        <div>
          <div class="brand">东软颐养中心</div>
          <div class="sub">{{ isElder ? '长者自助端' : '家属端' }}</div>
        </div>
        <div class="header-right">
          <span class="user-name">{{ user.nickname }}</span>
          <el-button size="small" round plain @click="logout">退出</el-button>
        </div>
      </header>

      <div v-loading="loading" class="family-body">
        <template v-if="overview">
          <div class="elder-card">
            <div class="elder-avatar">{{ (customer.customerName || '长').slice(0, 1) }}</div>
            <div class="elder-main">
              <div class="elder-name">
                {{ customer.customerName }}
                <el-tag size="small" effect="plain" round>{{ genderText(customer.customerSex) }} · {{ customer.customerAge }}岁</el-tag>
              </div>
              <div class="elder-meta">床位：{{ customer.buildingNo }}#{{ customer.bedNo || '-' }}（{{ customer.roomNo }}房间）</div>
              <div class="elder-meta">护理级别：{{ customer.levelName || '未设置' }} ｜ 健康管家：{{ customer.userName || '未分配' }}</div>
              <div class="elder-meta">合同到期：{{ customer.expirationDate }} <span v-if="daysLeft !== null" class="days" :class="{ warn: daysLeft <= 30 }">（剩余 {{ daysLeft }} 天）</span></div>
            </div>
          </div>

          <!-- 首页 -->
          <div v-show="activeTab === 'home'">
            <el-alert v-if="daysLeft !== null && daysLeft <= 30" type="warning" :closable="false" show-icon class="mb12"
              :title="daysLeft < 0 ? '合同已到期，请尽快联系中心办理续签' : '合同即将到期，请提前联系中心办理续签'" />

            <div class="quick-grid">
              <div class="quick-card" @click="activeTab = 'records'">
                <div class="quick-num">{{ overview.items.length }}</div>
                <div class="quick-label">护理项目</div>
              </div>
              <div class="quick-card" @click="activeTab = 'bills'">
                <div class="quick-num">{{ unpaidBills.length }}</div>
                <div class="quick-label">未支付账单</div>
              </div>
              <div class="quick-card" @click="activeTab = 'service'">
                <div class="quick-num">{{ pendingRequests.length }}</div>
                <div class="quick-label">待处理申请</div>
              </div>
            </div>

            <div class="section-card" v-if="overview.notifications && overview.notifications.length">
              <div class="section-head">通知提醒</div>
              <div v-for="n in overview.notifications.slice(0, 5)" :key="n.id" class="record-row">
                <div class="record-top"><span class="record-item">{{ n.title }}</span><span class="record-time">{{ formatDateTime(n.createTime) }}</span></div>
                <div class="record-desc">{{ n.content }}</div>
              </div>
            </div>

            <div class="section-card">
              <div class="section-head">最近护理记录</div>
              <div v-if="overview.records.length === 0" class="empty-text">暂无护理记录</div>
              <div v-for="r in overview.records.slice(0, 3)" :key="r.id" class="record-row">
                <div class="record-top"><span class="record-item">{{ r.itemName }}</span><span class="record-time">{{ formatDateTime(r.nursingTime) }}</span></div>
                <div class="record-desc">{{ r.nursingContent || '常规护理' }} · 数量 {{ r.nursingCount }} · {{ r.userName }}</div>
              </div>
            </div>

            <div class="section-card">
              <div class="section-head">外出与退住动态</div>
              <div v-if="overview.outwards.length === 0 && overview.backdowns.length === 0" class="empty-text">暂无外出或退住记录</div>
              <div v-for="o in overview.outwards" :key="'o' + o.id" class="record-row">
                <div class="record-top"><span class="record-item">外出 · {{ o.outgoingReason }}</span><el-tag size="small" :type="auditTag(o.auditStatus)">{{ auditText(o.auditStatus) }}</el-tag></div>
                <div class="record-desc">{{ o.outgoingTime }} 外出，预计 {{ o.expectedReturnTime }} 回院<span v-if="o.actualReturnTime">，实际回院 {{ o.actualReturnTime }}</span></div>
              </div>
              <div v-for="b in overview.backdowns" :key="'b' + b.id" class="record-row">
                <div class="record-top"><span class="record-item">退住 · {{ retreatTypeText(b.retreatType) }}</span><el-tag size="small" :type="auditTag(b.auditStatus)">{{ auditText(b.auditStatus) }}</el-tag></div>
                <div class="record-desc">{{ b.retreatTime }}，原因：{{ b.retreatReason || '-' }}</div>
              </div>
            </div>
          </div>

          <!-- 护理记录与续费 -->
          <div v-show="activeTab === 'records'">
            <div class="section-card">
              <div class="section-head">已购护理项目</div>
              <div v-if="overview.items.length === 0" class="empty-text">暂无护理项目</div>
              <div v-for="item in overview.items" :key="item.id" class="item-card">
                <div class="item-top">
                  <div>
                    <div class="item-name">{{ item.itemName }}</div>
                    <div class="item-sub">{{ item.servicePrice }} · 到期 {{ item.maturityTime }}</div>
                  </div>
                  <div class="item-right">
                    <div class="item-num" :class="{ danger: item.nurseNumber <= 0 }">剩余 {{ item.nurseNumber }}</div>
                    <div class="status-tags">
                      <el-tag v-for="t in item.statusList" :key="t" size="small" :type="t === '到期' || t === '欠费' ? 'danger' : 'success'">{{ t }}</el-tag>
                    </div>
                  </div>
                </div>
                <div class="item-actions" v-if="!isElder">
                  <el-button type="primary" size="small" round @click="openRenew(item)">在线续费</el-button>
                </div>
              </div>
            </div>
            <div class="section-card">
              <div class="section-head">护理记录（共 {{ overview.records.length }} 条）</div>
              <div v-if="overview.records.length === 0" class="empty-text">暂无护理记录</div>
              <div v-for="r in overview.records" :key="r.id" class="record-row">
                <div class="record-top"><span class="record-item">{{ r.itemName }}</span><span class="record-time">{{ formatDateTime(r.nursingTime) }}</span></div>
                <div class="record-desc">{{ r.nursingContent || '常规护理' }} · 数量 {{ r.nursingCount }} · 护工 {{ r.userName }}</div>
              </div>
            </div>
          </div>

          <!-- 费用账单 -->
          <div v-show="activeTab === 'bills'">
            <div class="section-card">
              <div class="section-head">费用账单</div>
              <div v-if="overview.bills.length === 0" class="empty-text">暂无账单</div>
              <div v-for="b in overview.bills" :key="b.id" class="bill-card">
                <div class="bill-top">
                  <div>
                    <div class="item-name">{{ b.billType }} <span class="period">{{ b.period }}</span></div>
                    <div class="item-sub">应付 ¥{{ Number(b.amount).toFixed(2) }} ｜ 已付 ¥{{ Number(b.paidAmount).toFixed(2) }} ｜ 到期 {{ b.dueDate || '-' }}</div>
                    <div class="item-sub" v-if="b.remark">{{ b.remark }}</div>
                  </div>
                  <el-tag :type="b.status === '已支付' ? 'success' : b.status === '已退款' || b.status === '已取消' ? 'info' : 'danger'">{{ b.status }}</el-tag>
                </div>
                <div v-if="b.payments && b.payments.length" class="payment-list">
                  <div v-for="p in b.payments" :key="p.id" class="payment-row">
                    支付 ¥{{ Number(p.amount).toFixed(2) }} · {{ p.payMethod }} · {{ formatDateTime(p.payTime) }}
                  </div>
                </div>
                <div class="item-actions" v-if="b.status === '未支付' || b.status === '部分支付'">
                  <el-button type="primary" size="small" round @click="payBill(b)">在线支付 ¥{{ Number(b.amount - b.paidAmount).toFixed(2) }}</el-button>
                </div>
              </div>
            </div>
          </div>

          <!-- 服务 -->
          <div v-show="activeTab === 'service'">
            <div v-if="isElder" class="section-card">
              <div class="section-head">一键呼叫</div>
              <div class="empty-text" style="margin-bottom: 10px">如遇身体不适或需要帮助，请点击下方按钮，前台会第一时间收到提醒。</div>
              <el-button type="danger" size="large" round style="width: 100%" @click="callForHelp">一键呼叫护工</el-button>
            </div>

            <div class="section-card" v-if="!isElder">
              <div class="section-head">提交服务意向</div>
              <el-form label-position="top" size="small">
                <el-form-item label="意向类型">
                  <el-radio-group v-model="intentForm.requestType">
                    <el-radio-button value="VISIT">探视</el-radio-button>
                    <el-radio-button value="OUTWARD">外出</el-radio-button>
                    <el-radio-button value="BACKDOWN">退住</el-radio-button>
                  </el-radio-group>
                </el-form-item>
                <el-form-item label="期望时间">
                  <el-date-picker v-model="intentForm.expectTime" type="date" value-format="YYYY-MM-DD" placeholder="请选择日期" style="width: 100%" />
                </el-form-item>
                <el-form-item label="说明">
                  <el-input v-model.trim="intentForm.content" type="textarea" :rows="2" maxlength="300" placeholder="请描述您的需求，例如探视时间、外出事由等" />
                </el-form-item>
                <el-button type="primary" round :loading="saving" @click="submitIntent">提交申请</el-button>
              </el-form>
            </div>

            <div class="section-card">
              <div class="section-head">我的申请记录</div>
              <div v-if="overview.requests.length === 0" class="empty-text">暂无申请记录</div>
              <div v-for="r in overview.requests" :key="r.id" class="record-row">
                <div class="record-top"><span class="record-item">{{ requestTypeText(r.requestType) }}</span><el-tag size="small" :type="requestStatusTag(r.status)">{{ r.status }}</el-tag></div>
                <div class="record-desc">{{ r.content }} <span v-if="r.expectTime">· 期望 {{ r.expectTime }}</span></div>
                <div class="record-desc" v-if="r.handleRemark">处理反馈：{{ r.handleRemark }}（{{ r.handler }}）</div>
              </div>
            </div>

            <div class="section-card" v-if="!isElder">
              <div class="section-head">投诉 / 建议 / 评价</div>
              <el-form label-position="top" size="small">
                <el-form-item label="类型">
                  <el-radio-group v-model="feedbackForm.type">
                    <el-radio-button value="建议">建议</el-radio-button>
                    <el-radio-button value="投诉">投诉</el-radio-button>
                    <el-radio-button value="评价">评价</el-radio-button>
                  </el-radio-group>
                </el-form-item>
                <el-form-item label="标题">
                  <el-input v-model.trim="feedbackForm.title" maxlength="100" placeholder="请输入标题" />
                </el-form-item>
                <el-form-item label="内容">
                  <el-input v-model.trim="feedbackForm.content" type="textarea" :rows="3" maxlength="500" placeholder="请留下您的意见或建议" />
                </el-form-item>
                <el-button type="primary" round :loading="saving" @click="submitFeedback">提交</el-button>
              </el-form>
            </div>

            <div class="section-card">
              <div class="section-head">我的服务单</div>
              <div v-if="overview.tickets.length === 0" class="empty-text">暂无服务单</div>
              <div v-for="t in overview.tickets" :key="t.id" class="record-row">
                <div class="record-top"><span class="record-item">{{ t.type }} · {{ t.title }}</span><el-tag size="small" :type="t.status === '已完成' || t.status === '已关闭' ? 'success' : 'warning'">{{ t.status }}</el-tag></div>
                <div class="record-desc">{{ t.content }}</div>
                <div class="record-desc" v-if="t.handleResult">处理结果：{{ t.handleResult }}</div>
              </div>
            </div>
          </div>
        </template>
        <el-empty v-else-if="!loading" description="当前账号尚未绑定老人，请联系管理员" />
      </div>

      <nav class="bottom-nav">
        <div class="nav-item" :class="{ active: activeTab === 'home' }" @click="activeTab = 'home'">
          <el-icon :size="20"><HomeFilled /></el-icon><span>首页</span>
        </div>
        <div class="nav-item" :class="{ active: activeTab === 'records' }" @click="activeTab = 'records'">
          <el-icon :size="20"><FirstAidKit /></el-icon><span>护理</span>
        </div>
        <div class="nav-item" :class="{ active: activeTab === 'bills' }" @click="activeTab = 'bills'">
          <el-icon :size="20"><Wallet /></el-icon><span>账单</span>
        </div>
        <div class="nav-item" :class="{ active: activeTab === 'service' }" @click="activeTab = 'service'">
          <el-icon :size="20"><Service /></el-icon><span>服务</span>
        </div>
      </nav>
    </div>

    <el-dialog v-model="renewVisible" title="护理项目在线续费" width="92%" style="max-width: 430px" destroy-on-close>
      <el-form label-position="top" size="small">
        <el-form-item label="护理项目"><span>{{ renewItemRow.itemName }}（{{ renewItemRow.servicePrice }}）</span></el-form-item>
        <el-form-item label="当前剩余数量"><span>{{ renewItemRow.nurseNumber }}</span></el-form-item>
        <el-form-item label="续费数量">
          <el-input-number v-model="renewForm.addNumber" :min="1" :max="999" style="width: 100%" />
        </el-form-item>
        <el-form-item label="服务到期时间">
          <el-date-picker v-model="renewForm.maturityTime" type="date" value-format="YYYY-MM-DD" :disabled-date="(d) => dateToStr(d) < todayStr()" style="width: 100%" />
        </el-form-item>
        <div class="renew-tip">续费后剩余数量：{{ renewItemRow.nurseNumber + renewForm.addNumber }}；系统将生成在线支付账单。</div>
      </el-form>
      <template #footer>
        <div class="dialog-footer">
          <el-button @click="renewVisible = false">取消</el-button>
          <el-button type="primary" :loading="saving" @click="submitRenew">确认续费</el-button>
        </div>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { useStore } from 'vuex'
import { ElMessage, ElMessageBox } from 'element-plus'
import { HomeFilled, FirstAidKit, Wallet, Service } from '@element-plus/icons-vue'
import { get, post } from '../../api/request'
import { addMonthsStr, auditTag, auditText, dateToStr, formatDateTime, genderText, retreatTypeText, todayStr } from '../../utils/format'

const router = useRouter()
const store = useStore()
const user = computed(() => store.state.user || {})
const isElder = computed(() => store.getters.roleId === 13)

const loading = ref(false)
const saving = ref(false)
const activeTab = ref('home')
const overview = ref(null)
const customer = computed(() => (overview.value && overview.value.customer) || {})
const unpaidBills = computed(() => ((overview.value && overview.value.bills) || []).filter((b) => b.status === '未支付' || b.status === '部分支付'))
const pendingRequests = computed(() => ((overview.value && overview.value.requests) || []).filter((r) => r.status === '待处理'))
const daysLeft = computed(() => {
  if (!customer.value.expirationDate) return null
  const end = new Date(customer.value.expirationDate + 'T00:00:00')
  const now = new Date(todayStr() + 'T00:00:00')
  return Math.ceil((end - now) / 86400000)
})

const load = async () => {
  loading.value = true
  try {
    overview.value = await get('/family/overview')
  } catch (e) {
    overview.value = null
  } finally {
    loading.value = false
  }
}

const logout = () => {
  ElMessageBox.confirm('确定退出登录吗？', '提示', { confirmButtonText: '退出', cancelButtonText: '取消', type: 'warning' }).then(() => {
    store.dispatch('logout')
    router.replace('/login')
  }).catch(() => {})
}

const requestTypeText = (t) => ({ VISIT: '探视意向', OUTWARD: '外出意向', BACKDOWN: '退住意向', RENEW: '续费意向' }[t] || t)
const requestStatusTag = (s) => (s === '待处理' ? 'warning' : s === '已完成' ? 'success' : s === '已取消' ? 'info' : 'primary')

const payBill = (bill) => {
  const rest = Number(bill.amount - bill.paidAmount).toFixed(2)
  ElMessageBox.confirm(`确认在线支付账单【${bill.billType} ${bill.period || ''}】¥${rest} 吗？`, '在线支付', {
    confirmButtonText: '确认支付', cancelButtonText: '取消', type: 'info'
  }).then(async () => {
    try {
      await post(`/family/bills/${bill.id}/pay`, {})
      ElMessage.success('账单支付成功')
      await load()
    } catch (e) { /* ignore */ }
  }).catch(() => {})
}

// 在线续费
const renewVisible = ref(false)
const renewItemRow = ref({})
const renewForm = reactive({ addNumber: 1, maturityTime: '' })
const openRenew = (item) => {
  renewItemRow.value = item
  renewForm.addNumber = 1
  renewForm.maturityTime = addMonthsStr(todayStr(), 3)
  renewVisible.value = true
}
const submitRenew = async () => {
  if (!renewForm.maturityTime) {
    ElMessage.warning('请选择服务到期时间')
    return
  }
  saving.value = true
  try {
    const res = await post(`/family/customer-nurse-items/${renewItemRow.value.id}/renew`, {
      addNumber: renewForm.addNumber,
      maturityTime: renewForm.maturityTime
    })
    ElMessage.success(`续费成功，已生成账单 ¥${Number(res.amount).toFixed(2)} 并完成在线支付`)
    renewVisible.value = false
    await load()
  } catch (e) { /* ignore */ } finally {
    saving.value = false
  }
}

// 服务意向
const intentForm = reactive({ requestType: 'VISIT', content: '', expectTime: '' })
const submitIntent = async () => {
  if (!intentForm.content) {
    ElMessage.warning('请填写申请说明')
    return
  }
  saving.value = true
  try {
    await post('/family/requests', { customerId: customer.value.id, ...intentForm })
    ElMessage.success('申请已提交')
    intentForm.content = ''
    intentForm.expectTime = ''
    await load()
  } catch (e) { /* ignore */ } finally {
    saving.value = false
  }
}

// 投诉建议
const feedbackForm = reactive({ type: '建议', title: '', content: '' })
const submitFeedback = async () => {
  if (!feedbackForm.title || !feedbackForm.content) {
    ElMessage.warning('请填写标题和内容')
    return
  }
  saving.value = true
  try {
    await post('/family/tickets', { customerId: customer.value.id, ...feedbackForm })
    ElMessage.success('提交成功，感谢您的反馈')
    feedbackForm.title = ''
    feedbackForm.content = ''
    await load()
  } catch (e) { /* ignore */ } finally {
    saving.value = false
  }
}

const callForHelp = async () => {
  saving.value = true
  try {
    await post('/family/tickets', { customerId: customer.value.id, type: '呼叫', title: '一键呼叫护工', content: '长者通过自助端发起一键呼叫，请尽快前往查看', priority: '紧急' })
    ElMessage.success('呼叫已发送，工作人员会尽快赶到')
    await load()
  } catch (e) { /* ignore */ } finally {
    saving.value = false
  }
}

onMounted(load)
</script>

<style scoped>
.family-page {
  min-height: 100vh;
  background: linear-gradient(180deg, #dff3f1 0%, #f3f7f8 220px, #f3f7f8 100%);
  display: flex;
  justify-content: center;
}
.family-shell {
  width: 100%;
  max-width: 520px;
  min-height: 100vh;
  background: #f3f7f8;
  position: relative;
  padding-bottom: 66px;
  box-shadow: 0 0 24px rgba(0, 0, 0, 0.06);
}
.family-header {
  padding: 22px 18px 56px;
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  color: #fff;
  background: linear-gradient(135deg, #1b6b7a, #3aa6a9);
}
.brand {
  font-size: 20px;
  font-weight: 700;
  letter-spacing: 1px;
}
.sub {
  font-size: 12px;
  opacity: 0.85;
  margin-top: 4px;
  letter-spacing: 2px;
}
.header-right {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
}
.header-right :deep(.el-button) {
  color: #fff;
  border-color: rgba(255, 255, 255, 0.7);
  background: transparent;
}
.family-body {
  padding: 0 14px 14px;
  margin-top: -42px;
  min-height: 300px;
}
.elder-card {
  background: #fff;
  border-radius: 16px;
  padding: 16px;
  display: flex;
  gap: 14px;
  box-shadow: 0 6px 18px rgba(27, 107, 122, 0.12);
  margin-bottom: 12px;
}
.elder-avatar {
  width: 54px;
  height: 54px;
  flex-shrink: 0;
  border-radius: 50%;
  background: linear-gradient(135deg, #1b6b7a, #3aa6a9);
  color: #fff;
  font-size: 24px;
  font-weight: 700;
  display: flex;
  align-items: center;
  justify-content: center;
}
.elder-name {
  font-size: 18px;
  font-weight: 700;
  color: #1d2b3a;
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  margin-bottom: 5px;
}
.elder-meta {
  color: #5c6b7a;
  font-size: 12.5px;
  line-height: 21px;
}
.days {
  color: #67c23a;
}
.days.warn {
  color: #e6a23c;
  font-weight: 600;
}
.quick-grid {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 10px;
  margin-bottom: 12px;
}
.quick-card {
  background: #fff;
  border-radius: 12px;
  padding: 13px 8px;
  text-align: center;
  cursor: pointer;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.04);
}
.quick-num {
  font-size: 22px;
  font-weight: 700;
  color: #1b6b7a;
}
.quick-label {
  font-size: 12px;
  color: #7b8794;
  margin-top: 3px;
}
.section-card {
  background: #fff;
  border-radius: 14px;
  padding: 14px;
  margin-bottom: 12px;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.04);
}
.section-head {
  font-weight: 700;
  color: #1d2b3a;
  font-size: 15px;
  margin-bottom: 10px;
  padding-left: 8px;
  border-left: 3px solid #3aa6a9;
}
.empty-text {
  color: #a0acb8;
  font-size: 13px;
  text-align: center;
  padding: 10px 0;
}
.record-row {
  padding: 9px 0;
  border-bottom: 1px dashed #edf1f4;
}
.record-row:last-child {
  border-bottom: none;
}
.record-top {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 8px;
}
.record-item {
  font-weight: 600;
  color: #303133;
  font-size: 13.5px;
}
.record-time {
  color: #909399;
  font-size: 12px;
  flex-shrink: 0;
}
.record-desc {
  color: #7b8794;
  font-size: 12.5px;
  margin-top: 4px;
  line-height: 19px;
}
.item-card,
.bill-card {
  border: 1px solid #edf1f4;
  border-radius: 10px;
  padding: 11px;
  margin-bottom: 9px;
  background: #fbfdfd;
}
.item-top,
.bill-top {
  display: flex;
  justify-content: space-between;
  gap: 8px;
}
.item-name {
  font-weight: 700;
  color: #303133;
  font-size: 14px;
}
.period {
  color: #909399;
  font-size: 12px;
  font-weight: 400;
  margin-left: 4px;
}
.item-sub {
  color: #7b8794;
  font-size: 12px;
  margin-top: 4px;
  line-height: 18px;
}
.item-right {
  text-align: right;
  flex-shrink: 0;
}
.item-num {
  font-weight: 700;
  color: #1b6b7a;
  font-size: 13px;
  margin-bottom: 4px;
}
.item-num.danger {
  color: #f56c6c;
}
.status-tags :deep(.el-tag) {
  margin-left: 4px;
}
.item-actions {
  margin-top: 9px;
  text-align: right;
}
.payment-list {
  margin-top: 8px;
  padding-top: 7px;
  border-top: 1px dashed #e4e7ed;
}
.payment-row {
  color: #909399;
  font-size: 12px;
  line-height: 19px;
}
.renew-tip {
  background: #f4f9fb;
  border-radius: 8px;
  padding: 9px 10px;
  color: #606266;
  font-size: 12.5px;
  line-height: 19px;
}
.bottom-nav {
  position: fixed;
  bottom: 0;
  width: 100%;
  max-width: 520px;
  height: 58px;
  background: #fff;
  border-top: 1px solid #edf1f4;
  display: flex;
  z-index: 20;
  box-shadow: 0 -2px 10px rgba(0, 0, 0, 0.04);
}
.nav-item {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 3px;
  color: #8a97a5;
  font-size: 11px;
  cursor: pointer;
}
.nav-item.active {
  color: #1b6b7a;
  font-weight: 600;
}
.mb12 {
  margin-bottom: 12px;
}
</style>
