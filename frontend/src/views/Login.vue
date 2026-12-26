<template>
  <div class="login-page">
    <div class="login-decoration deco-one"></div>
    <div class="login-decoration deco-two"></div>
    <div class="login-box">
      <div class="brand">
        <div class="brand-icon">
          <el-icon :size="34"><OfficeBuilding /></el-icon>
        </div>
        <h1>东软颐养中心</h1>
        <p>后台管理系统</p>
      </div>
      <el-form ref="formRef" :model="form" :rules="rules" size="large" @keyup.enter="submit">
        <el-form-item prop="username">
          <el-input v-model.trim="form.username" placeholder="请输入登录编码" :prefix-icon="User" clearable />
        </el-form-item>
        <el-form-item prop="password">
          <el-input v-model="form.password" type="password" placeholder="请输入登录密码" :prefix-icon="Lock" show-password />
        </el-form-item>
        <el-button type="primary" class="login-btn" :loading="loading" @click="submit">登 录</el-button>
      </el-form>
      <div class="login-tip">
        <div>管理员：admin / admin（密码与账号相同）</div>
        <div>健康管家：wuwei / wuwei ｜ 家属：family_sun / 123456 ｜ 老人：elder_sun / 123456</div>
        <div>护士：nurse_li ｜ 运营主管：director ｜ 前台：reception（密码均为 123456）</div>
        <div>营养师：dietitian ｜ 财务：finance ｜ 评估师：assessor ｜ 药师：pharmacist</div>
        <div>审计：auditor ｜ 志愿者：volunteer ｜ 后勤维修：maintenance（密码均为 123456）</div>
        <div class="tip-sub">管理员/护士/院长/前台/财务/审计/维修登录后可在“运营中心”使用床位运维、应急与预警功能</div>
      </div>
    </div>
    <div class="copyright">东软睿道教育信息技术有限公司</div>
  </div>
</template>

<script setup>
import { reactive, ref } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { useStore } from 'vuex'
import { ElMessage } from 'element-plus'
import { User, Lock, OfficeBuilding } from '@element-plus/icons-vue'
import { defaultPath } from '../router'

const router = useRouter()
const route = useRoute()
const store = useStore()
const formRef = ref()
const loading = ref(false)
const form = reactive({ username: '', password: '' })
const rules = {
  username: [{ required: true, message: '请输入登录编码', trigger: 'blur' }],
  password: [{ required: true, message: '请输入登录密码', trigger: 'blur' }]
}

const submit = () => {
  formRef.value.validate(async (valid) => {
    if (!valid) return
    loading.value = true
    try {
      const data = await store.dispatch('login', { ...form })
      ElMessage.success('登录成功，欢迎 ' + (data.user.nickname || data.user.username))
      const redirect = route.query.redirect
      if (redirect && typeof redirect === 'string' && redirect !== '/login') {
        router.replace(redirect)
      } else {
        router.replace(defaultPath(data.user.roleId))
      }
    } catch (e) {
      // 错误提示已由请求拦截器统一处理
    } finally {
      loading.value = false
    }
  })
}
</script>

<style scoped>
.login-page {
  position: relative;
  height: 100vh;
  overflow: hidden;
  display: flex;
  align-items: center;
  justify-content: center;
  background: linear-gradient(135deg, #0f4c5c 0%, #1b6b7a 35%, #2c8c99 65%, #86c5c9 100%);
}
.login-decoration {
  position: absolute;
  border-radius: 50%;
  background: rgba(255, 255, 255, 0.08);
}
.deco-one {
  width: 520px;
  height: 520px;
  left: -180px;
  top: -180px;
}
.deco-two {
  width: 680px;
  height: 680px;
  right: -260px;
  bottom: -300px;
}
.login-box {
  position: relative;
  z-index: 2;
  width: 420px;
  padding: 38px 42px 30px;
  background: #fff;
  border-radius: 14px;
  box-shadow: 0 20px 55px rgba(0, 0, 0, 0.28);
}
.brand {
  text-align: center;
  margin-bottom: 28px;
}
.brand-icon {
  width: 66px;
  height: 66px;
  margin: 0 auto 12px;
  border-radius: 18px;
  color: #fff;
  display: flex;
  align-items: center;
  justify-content: center;
  background: linear-gradient(135deg, #1b6b7a, #3aa6a9);
  box-shadow: 0 8px 18px rgba(27, 107, 122, 0.35);
}
.brand h1 {
  margin: 0;
  font-size: 25px;
  letter-spacing: 3px;
  color: #1d2b3a;
}
.brand p {
  margin: 8px 0 0;
  color: #7b8794;
  font-size: 14px;
  letter-spacing: 6px;
}
.login-btn {
  width: 100%;
  margin-top: 6px;
  letter-spacing: 6px;
  font-size: 16px;
}
.login-tip .tip-sub {
  margin-top: 6px;
  color: #b0b7c3;
  font-size: 11px;
}
.login-tip {
  margin-top: 20px;
  padding-top: 14px;
  border-top: 1px dashed #dcdfe6;
  color: #909399;
  font-size: 12px;
  line-height: 20px;
  text-align: center;
}
.copyright {
  position: absolute;
  bottom: 22px;
  width: 100%;
  text-align: center;
  color: rgba(255, 255, 255, 0.7);
  font-size: 12px;
  z-index: 2;
}
</style>
