<template>
  <div class="login-container">
    <div class="login-wrapper">
      <!-- 左侧说明 -->
      <div class="login-left">
        <div class="title">
          <img src="@/assets/logo.svg" alt="logo" class="logo" />
          <h1>Sparrow Scheduler</h1>
        </div>
        <p class="desc">分布式任务调度平台</p>
        <div class="features">
          <div class="feature-item">
            <el-icon><CircleCheck /></el-icon>
            <span>高可用架构</span>
          </div>
          <div class="feature-item">
            <el-icon><CircleCheck /></el-icon>
            <span>可视化管理</span>
          </div>
          <div class="feature-item">
            <el-icon><CircleCheck /></el-icon>
            <span>弹性扩容</span>
          </div>
          <div class="feature-item">
            <el-icon><CircleCheck /></el-icon>
            <span>执行器管理</span>
          </div>
        </div>
      </div>

      <!-- 右侧登录表单 -->
      <div class="login-right">
        <div class="login-form-wrapper">
          <h2 class="form-title">用户登录</h2>

          <el-form
            ref="loginFormRef"
            :model="loginForm"
            :rules="loginRules"
            class="login-form"
            size="large"
          >
            <el-form-item prop="username">
              <el-input
                v-model="loginForm.username"
                placeholder="请输入用户名"
                prefix-icon="User"
                clearable
              />
            </el-form-item>

            <el-form-item prop="password">
              <el-input
                v-model="loginForm.password"
                type="password"
                placeholder="请输入密码"
                prefix-icon="Lock"
                show-password
                @keyup.enter="handleLogin"
              />
            </el-form-item>

            <el-form-item>
              <div class="login-options">
                <el-checkbox v-model="loginForm.rememberMe">记住密码</el-checkbox>
                <el-link type="primary" :underline="false">忘记密码？</el-link>
              </div>
            </el-form-item>

            <el-form-item>
              <el-button
                type="primary"
                class="login-btn"
                :loading="loading"
                @click="handleLogin"
              >
                {{ loading ? '登录中...' : '登录' }}
              </el-button>
            </el-form-item>
          </el-form>

          <div class="login-tip">
            <el-icon><InfoFilled /></el-icon>
            <span>默认账号：admin / 123456</span>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { ref, reactive, onMounted } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { useUserStore } from '@/stores/user'
import { ElMessage } from 'element-plus'
import { InfoFilled } from '@element-plus/icons-vue'

const router = useRouter()
const route = useRoute()
const userStore = useUserStore()

const loginFormRef = ref(null)
const loading = ref(false)

const loginForm = reactive({
  username: '',
  password: '',
  rememberMe: false
})

const loginRules = {
  username: [
    { required: true, message: '请输入用户名', trigger: 'blur' },
    { min: 3, max: 20, message: '用户名长度为3-20个字符', trigger: 'blur' }
  ],
  password: [
    { required: true, message: '请输入密码', trigger: 'blur' },
    { min: 6, max: 20, message: '密码长度为6-20个字符', trigger: 'blur' }
  ]
}

// 页面加载时恢复记住的账号密码
onMounted(() => {
  const saved = localStorage.getItem('savedCredentials')
  if (saved) {
    try {
      const credentials = JSON.parse(atob(saved))
      loginForm.username = credentials.username || ''
      loginForm.password = credentials.password || ''
      loginForm.rememberMe = true
    } catch (e) {
      localStorage.removeItem('savedCredentials')
    }
  }
})

// 登录
const handleLogin = async () => {
  if (!loginFormRef.value) return

  await loginFormRef.value.validate(async (valid) => {
    if (!valid) return

    loading.value = true
    try {
      await userStore.loginAction(loginForm)

      // 记住密码处理
      if (loginForm.rememberMe) {
        const credentials = btoa(JSON.stringify({
          username: loginForm.username,
          password: loginForm.password
        }))
        localStorage.setItem('savedCredentials', credentials)
      } else {
        localStorage.removeItem('savedCredentials')
      }

      ElMessage.success('登录成功')

      // 跳转到目标页面或首页
      const redirect = route.query.redirect || '/'
      router.push(redirect)
    } catch (error) {
      console.error('登录失败:', error)
    } finally {
      loading.value = false
    }
  })
}
</script>

<style lang="scss" scoped>
.login-container {
  width: 100%;
  height: 100%;
  background: linear-gradient(135deg, #667eea 0%, #764ba2 100%);
  display: flex;
  justify-content: center;
  align-items: center;
}

.login-wrapper {
  width: 900px;
  height: 500px;
  background-color: #fff;
  border-radius: 10px;
  overflow: hidden;
  display: flex;
  box-shadow: 0 20px 60px rgba(0, 0, 0, 0.3);
}

.login-left {
  flex: 1;
  background: linear-gradient(135deg, #667eea 0%, #764ba2 100%);
  padding: 50px;
  color: #fff;
  display: flex;
  flex-direction: column;
  justify-content: center;

  .title {
    display: flex;
    align-items: center;
    margin-bottom: 20px;

    .logo {
      width: 40px;
      height: 40px;
    }

    h1 {
      margin: 0;
      margin-left: 15px;
      font-size: 24px;
    }
  }

  .desc {
    font-size: 16px;
    opacity: 0.8;
    margin-bottom: 40px;
  }

  .features {
    .feature-item {
      display: flex;
      align-items: center;
      margin-bottom: 15px;
      font-size: 14px;

      .el-icon {
        margin-right: 10px;
        color: #67C23A;
      }
    }
  }
}

.login-right {
  flex: 1;
  padding: 50px;
  display: flex;
  align-items: center;
  justify-content: center;
}

.login-form-wrapper {
  width: 100%;
  max-width: 320px;

  .form-title {
    margin: 0 0 30px;
    font-size: 24px;
    text-align: center;
    color: #333;
  }
}

.login-form {
  .login-options {
    width: 100%;
    display: flex;
    justify-content: space-between;
    align-items: center;
  }

  .login-btn {
    width: 100%;
    height: 40px;
    font-size: 16px;
  }
}

.login-tip {
  margin-top: 20px;
  text-align: center;
  font-size: 12px;
  color: #999;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 4px;
}
</style>
